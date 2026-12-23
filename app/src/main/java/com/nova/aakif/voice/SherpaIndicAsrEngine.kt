package com.nova.aakif.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.model.MixedAsrModelVariant
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.ArrayList
import kotlin.math.sqrt

data class CapturedSpeechResult(
    val text: String,
    val audioSamples: FloatArray = FloatArray(0),
    val sampleRate: Int = 16000
)

data class ModelComparisonResult(
    val modelKey: String,
    val label: String,
    val transcript: String,
    val elapsedMs: Long,
    val success: Boolean,
    val error: String = ""
)

class SherpaIndicAsrEngine(
    private val packRepository: LanguagePackRepository,
    private val vadEngine: SileroVadEngine
) {
    @Volatile
    private var loadedLanguageCode: String? = null

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    fun currentLoadedLanguage(): String? = loadedLanguageCode

    @Synchronized
    fun preload(languageCode: String): Boolean {
        return getOrCreateRecognizer(languageCode) != null
    }

    @Synchronized
    fun unloadIfNot(activeLanguageCode: String) {
        if (loadedLanguageCode != null && loadedLanguageCode != activeLanguageCode) {
            release()
        }
    }

    @Volatile
    private var activeMixedVariant: MixedAsrModelVariant = MixedAsrModelVariant.HINGLISH_SWIFT

    fun setPreferredMixedVariant(variant: MixedAsrModelVariant) {
        if (activeMixedVariant != variant) {
            activeMixedVariant = variant
            if (loadedLanguageCode == MIXED_LANGUAGE_CODE) {
                release()
            }
        }
    }

    @Synchronized
    private fun getOrCreateRecognizer(languageCode: String): OfflineRecognizer? {
        if (recognizer != null && loadedLanguageCode == languageCode) {
            return recognizer
        }
        recognizer?.release()
        recognizer = null
        loadedLanguageCode = null

        val modelConfig = if (languageCode == MIXED_LANGUAGE_CODE) {
            val picked = packRepository.pickBestInstalledMixedVariant(activeMixedVariant) ?: return null
            val paths = packRepository.getValidWhisperPaths(picked) ?: return null
            OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = paths.encoderFile.absolutePath,
                    decoder = paths.decoderFile.absolutePath,
                    language = picked.whisperLanguageHint,
                    task = "transcribe",
                    tailPaddings = -1
                ),
                tokens = paths.tokensFile.absolutePath,
                numThreads = 2,
                provider = "cpu",
                debug = false
            )
        } else if (languageCode.startsWith("mixed-")) {
            val variant = MixedAsrModelVariant.entries.firstOrNull { it.id == languageCode } ?: return null
            val paths = packRepository.getValidWhisperPaths(variant) ?: return null
            OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = paths.encoderFile.absolutePath,
                    decoder = paths.decoderFile.absolutePath,
                    language = variant.whisperLanguageHint,
                    task = "transcribe",
                    tailPaddings = -1
                ),
                tokens = paths.tokensFile.absolutePath,
                numThreads = 2,
                provider = "cpu",
                debug = false
            )
        } else {
            val paths = packRepository.getSherpaModelPaths(languageCode) ?: return null
            OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(
                    model = paths.modelFile.absolutePath
                ),
                tokens = paths.tokensFile.absolutePath,
                numThreads = 2,
                provider = "cpu",
                debug = false
            )
        }
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )
        return runCatching {
            OfflineRecognizer(assetManager = null, config = config).also {
                recognizer = it
                loadedLanguageCode = languageCode
            }
        }.getOrNull()
    }

    /**
     * Runs the SAME recorded utterance across every installed Hinglish/Whisper/Hindi/Urdu
     * model so the user can compare real accuracy and speed on their own voice.
     */
    suspend fun compareInstalledModels(
        samples: FloatArray,
        sampleRate: Int = 16000
    ): List<ModelComparisonResult> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<Pair<String, String>>()
        MixedAsrModelVariant.entries.forEach { v ->
            if (packRepository.getValidWhisperPaths(v) != null) {
                candidates.add(v.id to v.displayName)
            }
        }
        if (packRepository.getSherpaModelPaths("hi") != null) {
            candidates.add("hi" to "IndicConformer Hindi (hi)")
        }
        if (packRepository.getSherpaModelPaths("ur") != null) {
            candidates.add("ur" to "IndicConformer Urdu (ur)")
        }
        if (candidates.isEmpty()) return@withContext emptyList()

        val results = mutableListOf<ModelComparisonResult>()
        for ((key, label) in candidates) {
            val t0 = System.currentTimeMillis()
            val outcome = runCatching {
                val rec = getOrCreateRecognizer(key) ?: error("Could not load $label")
                decodeFloatArray(rec, samples, sampleRate)
            }
            val elapsed = System.currentTimeMillis() - t0
            results.add(
                outcome.fold(
                    onSuccess = { text -> ModelComparisonResult(key, label, text, elapsed, true) },
                    onFailure = { err ->
                        if (err is OutOfMemoryError) release()
                        ModelComparisonResult(key, label, "", elapsed, false, err.message ?: "Decode failed")
                    }
                )
            )
        }
        results
    }

    /**
     * Transcribes an already-captured PCM buffer using the requested Whisper/Hinglish
     * or IndicConformer model (used for accurate re-transcription of inline wake+command audio).
     */
    suspend fun transcribeSamples(
        samples: FloatArray,
        sampleRate: Int = 16000,
        languageCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (samples.size < sampleRate / 6) {
            return@withContext Result.failure(IllegalArgumentException("Audio clip too short."))
        }
        val rec = getOrCreateRecognizer(languageCode)
            ?: return@withContext Result.failure(
                IllegalStateException("Offline model for '$languageCode' is not installed.")
            )
        runCatching { decodeFloatArray(rec, samples, sampleRate) }
    }

    @SuppressLint("MissingPermission")
    suspend fun captureAndTranscribe(
        languageCode: String,
        vadSensitivity: Float = 0.50f,
        pauseTimeoutMs: Long = 1500L,
        maxDurationMs: Long = 10000L,
        onPartial: (String) -> Unit = {},
        onStatus: (String) -> Unit = {}
    ): Result<CapturedSpeechResult> = withContext(Dispatchers.IO) {
        val rec = getOrCreateRecognizer(languageCode)
            ?: return@withContext Result.failure(
                IllegalStateException("Offline model for '$languageCode' is not installed or failed verification.")
            )

        vadEngine.prepare(vadSensitivity, pauseTimeoutMs)
        vadEngine.reset()

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return@withContext Result.failure(t)
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            return@withContext Result.failure(IllegalStateException("Microphone unavailable"))
        }

        val maxBufferedSamples = sampleRate * 15
        val collected = ArrayList<Float>(sampleRate * 6)
        val preRoll = ArrayDeque<Float>(sampleRate / 2)
        val readBuf = ShortArray(1536) // ~96ms (multiple of 512 for Silero VAD)
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var lastPartialDecodeMs = startMs
        var heardSpeech = false
        var ambientNoiseRms = 0.008f

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - startMs > maxDurationMs) break

                val read = recorder.read(readBuf, 0, readBuf.size)
                if (read <= 0) continue

                val chunk = FloatArray(read)
                var sumSq = 0.0
                for (i in 0 until read) {
                    val sample = readBuf[i] / 32768.0f
                    chunk[i] = sample
                    sumSq += sample.toDouble() * sample.toDouble()
                }
                val chunkRms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()

                val isSpeech = vadEngine.isSpeechChunk(chunk, vadSensitivity, ambientNoiseRms)
                if (!heardSpeech) {
                    // Maintain 0.4s pre-roll so the first syllable isn't clipped
                    for (s in chunk) {
                        if (preRoll.size >= (sampleRate * 4) / 10) preRoll.removeFirst()
                        preRoll.addLast(s)
                    }
                    // Slowly adapt ambient noise floor during silence
                    if (!isSpeech) {
                        ambientNoiseRms = (ambientNoiseRms * 0.85f) + (chunkRms * 0.15f)
                    } else {
                        heardSpeech = true
                        lastSpeechMs = now
                        collected.addAll(preRoll)
                        preRoll.clear()
                        collected.addAll(chunk.toList())
                        onStatus("Listening...")
                    }
                    if (!heardSpeech && (now - startMs > 5000L)) {
                        break
                    }
                } else {
                    if (collected.size < maxBufferedSamples) {
                        val remaining = (maxBufferedSamples - collected.size).coerceAtMost(chunk.size)
                        for (i in 0 until remaining) {
                            collected.add(chunk[i])
                        }
                    }
                    if (isSpeech) {
                        lastSpeechMs = now
                    }
                    // Stream live preview text every ~950ms while user is speaking
                    if (now - lastPartialDecodeMs >= 950L && collected.size >= sampleRate / 2) {
                        lastPartialDecodeMs = now
                        val preview = runCatching {
                            decodeFloatArray(rec, collected.toFloatArray(), sampleRate)
                        }.getOrDefault("")
                        if (preview.isNotBlank()) onPartial(preview)
                    }
                    // Honor user pause-time slider (default 1.5s) so pauses/"umm" don't cut speech off
                    if (now - lastSpeechMs > pauseTimeoutMs || collected.size >= maxBufferedSamples) {
                        break
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (t is OutOfMemoryError) release()
            return@withContext Result.failure(t)
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        if (!heardSpeech || collected.size < sampleRate / 4) {
            return@withContext Result.success(CapturedSpeechResult(""))
        }

        onStatus("Processing speech...")
        val floatArray = collected.toFloatArray()
        return@withContext runCatching {
            val text = decodeFloatArray(rec, floatArray, sampleRate)
            CapturedSpeechResult(text = text, audioSamples = floatArray, sampleRate = sampleRate)
        }
    }

    private fun decodeFloatArray(rec: OfflineRecognizer, samples: FloatArray, sampleRate: Int): String {
        val stream = rec.createStream()
        return try {
            stream.acceptWaveform(samples, sampleRate = sampleRate)
            rec.decode(stream)
            rec.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    @Synchronized
    fun release() {
        recognizer?.release()
        recognizer = null
        loadedLanguageCode = null
    }
}
