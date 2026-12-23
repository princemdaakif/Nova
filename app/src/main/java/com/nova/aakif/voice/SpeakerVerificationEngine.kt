package com.nova.aakif.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

enum class VoiceMatchDecision {
    MATCH,
    UNSURE,
    OTHER_VOICE,
    NOT_ENROLLED,
    MODEL_MISSING
}

data class VoiceMatchResult(
    val decision: VoiceMatchDecision,
    val score: Float = 0f,
    val threshold: Float = 0.65f,
    val message: String = ""
)

data class EnrolledVoiceProfile(
    val triggerWord: String,
    val modelId: String,
    val enrolledLanguages: List<String>,
    val quietSampleCount: Int,
    val noisySampleCount: Int,
    val centroid: FloatArray,
    val samples: List<FloatArray>,
    val createdAtMs: Long
) {
    val totalSamples: Int get() = samples.size
}

data class VoiceProfileSummary(
    val enrolled: Boolean = false,
    val triggerWord: String = "",
    val modelId: String = "",
    val enrolledLanguages: List<String> = emptyList(),
    val quietSampleCount: Int = 0,
    val noisySampleCount: Int = 0,
    val totalSamples: Int = 0,
    val createdAtMs: Long = 0L
)

object SpeakerMath {
    fun l2Normalize(vec: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vec) sumSq += v.toDouble() * v.toDouble()
        val norm = sqrt(sumSq).toFloat()
        if (norm < 1e-8f) return vec.copyOf()
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom < 1e-8) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    fun averageEmbedding(vectors: List<FloatArray>): FloatArray {
        if (vectors.isEmpty()) return FloatArray(0)
        val dim = vectors.first().size
        val acc = DoubleArray(dim)
        var count = 0
        for (v in vectors) {
            if (v.size != dim) continue
            val norm = l2Normalize(v)
            for (i in 0 until dim) acc[i] += norm[i].toDouble()
            count++
        }
        if (count == 0) return FloatArray(0)
        val avg = FloatArray(dim) { i -> (acc[i] / count).toFloat() }
        return l2Normalize(avg)
    }

    /**
     * Combines centroid similarity (70%) and best enrolled sample similarity (30%)
     * so quiet, noisy, and multilingual samples all verify reliably.
     *
     * Uncertainty band: [threshold - 0.11, threshold) => UNSURE (ask user to repeat & do nothing)
     * Below (threshold - 0.11) => OTHER_VOICE (silently ignore)
     */
    fun evaluateScore(
        probe: FloatArray,
        centroid: FloatArray,
        samples: List<FloatArray>,
        threshold: Float
    ): Pair<VoiceMatchDecision, Float> {
        val normProbe = l2Normalize(probe)
        val centroidScore = cosineSimilarity(normProbe, centroid)
        val bestSampleScore = samples.maxOfOrNull { cosineSimilarity(normProbe, it) } ?: centroidScore
        val combined = (centroidScore * 0.70f) + (bestSampleScore * 0.30f)
        val unsureFloor = (threshold - 0.11f).coerceAtLeast(0.20f)
        val decision = when {
            combined >= threshold -> VoiceMatchDecision.MATCH
            combined >= unsureFloor -> VoiceMatchDecision.UNSURE
            else -> VoiceMatchDecision.OTHER_VOICE
        }
        return decision to combined
    }

    fun floatArrayToBase64(arr: FloatArray): String {
        val buf = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in arr) buf.putFloat(v)
        return Base64.encodeToString(buf.array(), Base64.NO_WRAP)
    }

    fun base64ToFloatArray(encoded: String): FloatArray {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(bytes.size / 4)
        for (i in out.indices) out[i] = buf.float
        return out
    }
}

class SpeakerVerificationEngine(
    private val context: Context,
    private val packRepository: LanguagePackRepository
) {
    @Volatile
    private var loadedVariant: SpeakerModelVariant? = null

    @Volatile
    private var extractor: SpeakerEmbeddingExtractor? = null

    @Volatile
    private var cachedProfile: EnrolledVoiceProfile? = null

    private val _profileSummary = MutableStateFlow(VoiceProfileSummary())
    val profileSummary: StateFlow<VoiceProfileSummary> = _profileSummary.asStateFlow()

    init {
        loadEncryptedProfile()
    }

    @Synchronized
    fun preload(variant: SpeakerModelVariant): Boolean {
        return getOrCreateExtractor(variant) != null
    }

    @Synchronized
    private fun getOrCreateExtractor(variant: SpeakerModelVariant): SpeakerEmbeddingExtractor? {
        if (extractor != null && loadedVariant == variant) return extractor
        val modelFile = packRepository.getValidSpeakerModelFile(variant) ?: return null
        extractor?.release()
        extractor = null
        loadedVariant = null

        val cfg = SpeakerEmbeddingExtractorConfig(
            model = modelFile.absolutePath,
            numThreads = 2,
            debug = false,
            provider = "cpu"
        )
        return runCatching {
            SpeakerEmbeddingExtractor(assetManager = null, config = cfg).also {
                extractor = it
                loadedVariant = variant
            }
        }.getOrNull()
    }

    fun isProfileEnrolled(): Boolean = cachedProfile != null

    fun loadEncryptedProfile(): EnrolledVoiceProfile? {
        val file = VoiceProfileCrypto.profileFile(context)
        val decrypted = VoiceProfileCrypto.decryptFromFile(file).getOrNull()
        if (decrypted == null) {
            cachedProfile = null
            _profileSummary.value = VoiceProfileSummary(enrolled = false)
            return null
        }
        val parsed = runCatching { decodeProfileJson(String(decrypted, Charsets.UTF_8)) }.getOrNull()
        cachedProfile = parsed
        _profileSummary.value = if (parsed != null) {
            VoiceProfileSummary(
                enrolled = true,
                triggerWord = parsed.triggerWord,
                modelId = parsed.modelId,
                enrolledLanguages = parsed.enrolledLanguages,
                quietSampleCount = parsed.quietSampleCount,
                noisySampleCount = parsed.noisySampleCount,
                totalSamples = parsed.totalSamples,
                createdAtMs = parsed.createdAtMs
            )
        } else {
            VoiceProfileSummary(enrolled = false)
        }
        return parsed
    }

    suspend fun extractEmbedding(
        samples: FloatArray,
        sampleRate: Int,
        variant: SpeakerModelVariant
    ): Result<FloatArray> = withContext(Dispatchers.IO) {
        if (samples.size < sampleRate / 2) {
            return@withContext Result.failure(IllegalArgumentException("Voice clip too short. Speak for at least 0.6s."))
        }
        val ext = getOrCreateExtractor(variant)
            ?: return@withContext Result.failure(
                IllegalStateException("Speaker verification model is not downloaded yet.")
            )
        runCatching {
            val stream = ext.createStream()
            try {
                stream.acceptWaveform(samples, sampleRate)
                stream.inputFinished()
                if (!ext.isReady(stream)) {
                    error("Audio clip does not contain enough speech.")
                }
                SpeakerMath.l2Normalize(ext.compute(stream))
            } finally {
                stream.release()
            }
        }
    }

    suspend fun saveEnrolledProfile(
        triggerWord: String,
        variant: SpeakerModelVariant,
        enrolledLanguages: List<String>,
        quietEmbeddings: List<FloatArray>,
        noisyEmbeddings: List<FloatArray>
    ): Result<VoiceProfileSummary> = withContext(Dispatchers.IO) {
        val all = (quietEmbeddings + noisyEmbeddings).map { SpeakerMath.l2Normalize(it) }
        if (all.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Record at least 2 voice samples to enroll."))
        }
        val centroid = SpeakerMath.averageEmbedding(all)
        val profile = EnrolledVoiceProfile(
            triggerWord = triggerWord.trim(),
            modelId = variant.id,
            enrolledLanguages = enrolledLanguages.distinct(),
            quietSampleCount = quietEmbeddings.size,
            noisySampleCount = noisyEmbeddings.size,
            centroid = centroid,
            samples = all,
            createdAtMs = System.currentTimeMillis()
        )
        val jsonBytes = encodeProfileJson(profile).toByteArray(Charsets.UTF_8)
        val file = VoiceProfileCrypto.profileFile(context)
        VoiceProfileCrypto.encryptToFile(file, jsonBytes).map {
            cachedProfile = profile
            val summary = VoiceProfileSummary(
                enrolled = true,
                triggerWord = profile.triggerWord,
                modelId = profile.modelId,
                enrolledLanguages = profile.enrolledLanguages,
                quietSampleCount = profile.quietSampleCount,
                noisySampleCount = profile.noisySampleCount,
                totalSamples = profile.totalSamples,
                createdAtMs = profile.createdAtMs
            )
            _profileSummary.value = summary
            summary
        }
    }

    suspend fun verifyAudio(
        samples: FloatArray,
        sampleRate: Int,
        variant: SpeakerModelVariant,
        threshold: Float
    ): VoiceMatchResult {
        val profile = cachedProfile ?: loadEncryptedProfile()
            ?: return VoiceMatchResult(VoiceMatchDecision.NOT_ENROLLED, message = "Voice profile not enrolled.")
        val enrolledVariant = SpeakerModelVariant.entries.firstOrNull { it.id == profile.modelId }
        val verifyVariant = when {
            enrolledVariant != null && packRepository.getValidSpeakerModelFile(enrolledVariant) != null -> enrolledVariant
            enrolledVariant != null && enrolledVariant != variant -> {
                return VoiceMatchResult(
                    decision = VoiceMatchDecision.UNSURE,
                    threshold = threshold,
                    message = "Voice profile was enrolled with ${enrolledVariant.displayName}. Re-enroll or re-download that model."
                )
            }
            else -> variant
        }
        if (getOrCreateExtractor(verifyVariant) == null) {
            return VoiceMatchResult(VoiceMatchDecision.MODEL_MISSING, message = "Speaker model not downloaded.")
        }

        val emb = extractEmbedding(samples, sampleRate, verifyVariant).getOrElse {
            return VoiceMatchResult(
                decision = VoiceMatchDecision.UNSURE,
                threshold = threshold,
                message = "Could not verify voice clearly. Please repeat."
            )
        }
        val (decision, score) = SpeakerMath.evaluateScore(emb, profile.centroid, profile.samples, threshold)
        val msg = when (decision) {
            VoiceMatchDecision.MATCH -> "Voice verified (${(score * 100).toInt()}% match)"
            VoiceMatchDecision.UNSURE -> "Voice unsure (${(score * 100).toInt()}%). Please repeat."
            VoiceMatchDecision.OTHER_VOICE -> "Ignored — unrecognized speaker."
            else -> ""
        }
        return VoiceMatchResult(decision, score, threshold, msg)
    }

    fun deleteProfile() {
        VoiceProfileCrypto.deleteProfileFile(VoiceProfileCrypto.profileFile(context))
        cachedProfile = null
        _profileSummary.value = VoiceProfileSummary(enrolled = false)
    }

    @SuppressLint("MissingPermission")
    suspend fun recordClip(
        maxDurationMs: Long = 4500L,
        onLevel: (Float) -> Unit = {}
    ): Result<FloatArray> = withContext(Dispatchers.IO) {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrElse {
            return@withContext Result.failure(IllegalStateException("Microphone permission or device unavailable."))
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext Result.failure(IllegalStateException("Microphone unavailable"))
        }
        val out = ArrayList<Float>(sampleRate * 4)
        val buf = ShortArray(1600)
        val start = System.currentTimeMillis()
        return@withContext try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive && (System.currentTimeMillis() - start < maxDurationMs)) {
                val read = recorder.read(buf, 0, buf.size)
                if (read <= 0) continue
                var sumSq = 0.0
                for (i in 0 until read) {
                    val s = buf[i] / 32768.0f
                    out.add(s)
                    sumSq += buf[i].toDouble() * buf[i].toDouble()
                }
                val rms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()
                onLevel((rms / 3500f).coerceIn(0f, 1f))
            }
            Result.success(FloatArray(out.size) { i -> out[i] })
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: "Recording failed."))
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            onLevel(0f)
        }
    }

    @Synchronized
    fun release() {
        extractor?.release()
        extractor = null
        loadedVariant = null
    }

    private fun encodeProfileJson(p: EnrolledVoiceProfile): String {
        val root = JSONObject()
        root.put("triggerWord", p.triggerWord)
        root.put("modelId", p.modelId)
        val langsArr = JSONArray()
        p.enrolledLanguages.forEach { langsArr.put(it) }
        root.put("enrolledLanguages", langsArr)
        root.put("quietSampleCount", p.quietSampleCount)
        root.put("noisySampleCount", p.noisySampleCount)
        root.put("createdAtMs", p.createdAtMs)
        root.put("centroid", SpeakerMath.floatArrayToBase64(p.centroid))
        val samplesArr = JSONArray()
        p.samples.forEach { samplesArr.put(SpeakerMath.floatArrayToBase64(it)) }
        root.put("samples", samplesArr)
        return root.toString()
    }

    private fun decodeProfileJson(raw: String): EnrolledVoiceProfile {
        val root = JSONObject(raw)
        val langs = buildList {
            val arr = root.optJSONArray("enrolledLanguages") ?: JSONArray()
            for (i in 0 until arr.length()) add(arr.optString(i))
        }
        val samples = buildList {
            val arr = root.getJSONArray("samples")
            for (i in 0 until arr.length()) {
                add(SpeakerMath.base64ToFloatArray(arr.getString(i)))
            }
        }
        return EnrolledVoiceProfile(
            triggerWord = root.optString("triggerWord"),
            modelId = root.optString("modelId", SpeakerModelVariant.WESPEAKER_RESNET34.id),
            enrolledLanguages = langs,
            quietSampleCount = root.optInt("quietSampleCount", 0),
            noisySampleCount = root.optInt("noisySampleCount", 0),
            centroid = SpeakerMath.base64ToFloatArray(root.getString("centroid")),
            samples = samples,
            createdAtMs = root.optLong("createdAtMs", 0L)
        )
    }
}
