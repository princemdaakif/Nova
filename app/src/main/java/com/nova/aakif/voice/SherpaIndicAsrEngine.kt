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
import com.nova.aakif.data.repository.LanguagePackRepository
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

    @Synchronized
    private fun getOrCreateRecognizer(languageCode: String): OfflineRecognizer? {
        if (recognizer != null && loadedLanguageCode == languageCode) {
            return recognizer
        }
        val paths = packRepository.getSherpaModelPaths(languageCode) ?: return null
        recognizer?.release()
        recognizer = null
        loadedLanguageCode = null

        val modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(
                model = paths.modelFile.absolutePath
            ),
            tokens = paths.tokensFile.absolutePath,
            numThreads = 2,
            provider = "cpu",
            debug = false
        )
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

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext Result.failure(IllegalStateException("Microphone unavailable"))
        }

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
                    collected.addAll(chunk.toList())
                    if (isSpeech) {
                        lastSpeechMs = now
                    }
                    // Stream live preview text every ~950ms while user is speaking
                    if (now - lastPartialDecodeMs >= 950L && collected.size >= sampleRate / 2) {
                        lastPartialDecodeMs = now
                        val preview = decodeFloatArray(rec, collected.toFloatArray(), sampleRate)
                        if (preview.isNotBlank()) onPartial(preview)
                    }
                    // Honor user pause-time slider (default 1.5s) so pauses/"umm" don't cut speech off
                    if (now - lastSpeechMs > pauseTimeoutMs) {
                        break
                    }
                }
            }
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
