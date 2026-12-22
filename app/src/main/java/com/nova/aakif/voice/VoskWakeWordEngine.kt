package com.nova.aakif.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import kotlin.math.sqrt

data class WakeWordVocabResult(
    val modelInstalled: Boolean,
    val allWordsInVocabulary: Boolean,
    val missingWords: List<String>
)

class VoskWakeWordEngine(
    private val packRepository: LanguagePackRepository,
    private val vadEngine: SileroVadEngine
) {

    @Volatile
    private var loadedVariant: VoskVariant? = null

    @Volatile
    private var loadedModel: Model? = null

    @Volatile
    private var vocabCache: Set<String>? = null

    init {
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
    }

    fun isModelLoaded(): Boolean = loadedModel != null

    fun checkWakeWordVocabulary(wakePhrase: String, variant: VoskVariant): WakeWordVocabResult {
        val vocabFile = packRepository.getVoskVocabularyFile(variant)
            ?: return WakeWordVocabResult(
                modelInstalled = false,
                allWordsInVocabulary = false,
                missingWords = emptyList()
            )
        val vocab = loadVocabulary(vocabFile)
        val words = wakePhrase.trim().lowercase()
            .split(Regex("[^a-z0-9']+"))
            .filter { it.isNotBlank() }

        if (words.isEmpty()) {
            return WakeWordVocabResult(
                modelInstalled = true,
                allWordsInVocabulary = false,
                missingWords = listOf("(empty)")
            )
        }
        val missing = words.filter { it !in vocab }
        return WakeWordVocabResult(
            modelInstalled = true,
            allWordsInVocabulary = missing.isEmpty(),
            missingWords = missing
        )
    }

    private fun loadVocabulary(wordsFile: File): Set<String> {
        vocabCache?.let { if (it.isNotEmpty()) return it }
        val set = HashSet<String>(65_000)
        runCatching {
            wordsFile.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val spaceIdx = line.indexOf(' ')
                    val token = if (spaceIdx > 0) line.substring(0, spaceIdx) else line
                    if (token.isNotBlank() && !token.startsWith("<") && !token.startsWith("[")) {
                        set.add(token.lowercase())
                    }
                }
            }
        }
        vocabCache = set
        return set
    }

    @Synchronized
    fun preload(variant: VoskVariant): Boolean = ensureModelLoaded(variant) != null

    @Synchronized
    fun ensureModelLoaded(variant: VoskVariant): Model? {
        if (loadedModel != null && loadedVariant == variant) return loadedModel
        val dir = packRepository.getVoskModelDir(variant)
        if (!packRepository.isVoskInstalled(variant)) return null
        loadedModel?.close()
        loadedModel = null
        vocabCache = null
        return runCatching {
            Model(dir.absolutePath).also {
                loadedModel = it
                loadedVariant = variant
            }
        }.getOrNull()
    }

    /**
     * Listens continuously for the wake word, skipping silence via VAD and keeping
     * a rolling 2.2-second PCM buffer so speaker verification can verify the wake-word voice.
     */
    @SuppressLint("MissingPermission")
    suspend fun listenForWakeWord(
        wakePhrase: String,
        variant: VoskVariant,
        vadSensitivity: Float = 0.50f,
        onWakeDetected: suspend (wakeAudioSamples: FloatArray) -> Unit
    ) = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant) ?: return@withContext
        val normalizedWake = wakePhrase.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalizedWake.isEmpty()) return@withContext

        vadEngine.prepare(vadSensitivity, 1500L)
        vadEngine.reset()

        val vocabCheck = checkWakeWordVocabulary(normalizedWake, variant)
        val recognizer = if (vocabCheck.allWordsInVocabulary) {
            val grammar = "[\"$normalizedWake\", \"[unk]\"]"
            Recognizer(model, 16000.0f, grammar)
        } else {
            Recognizer(model, 16000.0f)
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            recognizer.close()
            return@withContext
        }

        val buffer = ShortArray(1536)
        val ringMax = sampleRate * 2 + (sampleRate / 5) // 2.2s rolling buffer
        val ring = FloatArray(ringMax)
        var ringWriteIdx = 0
        var ringFilled = false
        var ambientRms = 0.008f
        var lastTriggerMs = 0L

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val floats = FloatArray(read)
                var sumSq = 0.0
                for (i in 0 until read) {
                    val f = buffer[i] / 32768.0f
                    floats[i] = f
                    sumSq += f.toDouble() * f.toDouble()
                    ring[ringWriteIdx] = f
                    ringWriteIdx++
                    if (ringWriteIdx >= ringMax) {
                        ringWriteIdx = 0
                        ringFilled = true
                    }
                }
                val rms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()
                val speech = vadEngine.isSpeechChunk(floats, vadSensitivity, ambientRms)
                if (!speech) {
                    ambientRms = (ambientRms * 0.90f) + (rms * 0.10f)
                }

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                val jsonText = if (isFinal) recognizer.result else recognizer.partialResult
                val key = if (isFinal) "text" else "partial"
                val spoken = extractJsonField(jsonText, key).lowercase()

                if (spoken.contains(normalizedWake)) {
                    val now = System.currentTimeMillis()
                    if (now - lastTriggerMs > 1800L) {
                        lastTriggerMs = now
                        val wakeClip = snapshotRing(ring, ringWriteIdx, ringFilled)
                        recorder.stop()
                        onWakeDetected(wakeClip)
                        recognizer.finalResult
                        vadEngine.reset()
                        if (currentCoroutineContext().isActive) {
                            recorder.startRecording()
                        }
                    }
                }
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun transcribeCommandOnce(
        variant: VoskVariant,
        vadSensitivity: Float = 0.50f,
        maxDurationMs: Long = 10000L,
        silenceTimeoutMs: Long = 1500L,
        onPartial: (String) -> Unit = {}
    ): Result<CapturedSpeechResult> = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant)
            ?: return@withContext Result.failure(IllegalStateException("Vosk English model not downloaded"))

        vadEngine.prepare(vadSensitivity, silenceTimeoutMs)
        vadEngine.reset()

        val recognizer = Recognizer(model, 16000.0f)
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            recognizer.close()
            return@withContext Result.failure(IllegalStateException("Microphone unavailable"))
        }

        val buffer = ShortArray(1536)
        val collected = ArrayList<Float>(sampleRate * 5)
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var heardSpeech = false
        var ambientRms = 0.008f

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - startMs > maxDurationMs) break

                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val chunk = FloatArray(read)
                var sumSq = 0.0
                for (i in 0 until read) {
                    val f = buffer[i] / 32768.0f
                    chunk[i] = f
                    sumSq += f.toDouble() * f.toDouble()
                    if (heardSpeech) collected.add(f)
                }
                val chunkRms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()
                val speech = vadEngine.isSpeechChunk(chunk, vadSensitivity, ambientRms)
                if (speech) {
                    if (!heardSpeech) {
                        collected.addAll(chunk.toList())
                    }
                    heardSpeech = true
                    lastSpeechMs = now
                } else if (!heardSpeech) {
                    ambientRms = (ambientRms * 0.85f) + (chunkRms * 0.15f)
                }

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                if (isFinal) {
                    val txt = extractJsonField(recognizer.result, "text")
                    if (txt.isNotBlank() && (now - lastSpeechMs >= silenceTimeoutMs / 2)) {
                        return@withContext Result.success(
                            CapturedSpeechResult(txt, collected.toFloatArray(), sampleRate)
                        )
                    }
                } else {
                    val partial = extractJsonField(recognizer.partialResult, "partial")
                    if (partial.isNotBlank()) {
                        heardSpeech = true
                        onPartial(partial)
                    }
                }

                if (heardSpeech && (now - lastSpeechMs > silenceTimeoutMs)) {
                    break
                }
                if (!heardSpeech && (now - startMs > 5000L)) {
                    break
                }
            }
            val finalTxt = extractJsonField(recognizer.finalResult, "text")
            Result.success(CapturedSpeechResult(finalTxt, collected.toFloatArray(), sampleRate))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
        }
    }

    private fun snapshotRing(ring: FloatArray, writeIdx: Int, filled: Boolean): FloatArray {
        if (!filled) return ring.copyOfRange(0, writeIdx)
        val out = FloatArray(ring.size)
        val tailLen = ring.size - writeIdx
        System.arraycopy(ring, writeIdx, out, 0, tailLen)
        System.arraycopy(ring, 0, out, tailLen, writeIdx)
        return out
    }

    @Synchronized
    fun release() {
        loadedModel?.close()
        loadedModel = null
        loadedVariant = null
    }

    private fun extractJsonField(json: String, field: String): String {
        return runCatching { JSONObject(json).optString(field, "").trim() }.getOrDefault("")
    }
}
