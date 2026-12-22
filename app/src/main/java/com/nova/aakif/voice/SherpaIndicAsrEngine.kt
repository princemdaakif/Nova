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

class SherpaIndicAsrEngine(private val packRepository: LanguagePackRepository) {

    @Volatile
    private var loadedLanguageCode: String? = null

    @Volatile
    private var recognizer: OfflineRecognizer? = null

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
        maxDurationMs: Long = 7500L,
        silenceTimeoutMs: Long = 1350L,
        onStatus: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val rec = getOrCreateRecognizer(languageCode)
            ?: return@withContext Result.failure(
                IllegalStateException("Offline model for '$languageCode' is not installed or failed verification.")
            )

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

        val collected = ArrayList<Float>(sampleRate * 5)
        val readBuf = ShortArray(1600) // 100ms chunks
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var heardSpeech = false

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - startMs > maxDurationMs) break

                val read = recorder.read(readBuf, 0, readBuf.size)
                if (read <= 0) continue

                var sumSq = 0.0
                for (i in 0 until read) {
                    val sample = readBuf[i] / 32768.0f
                    collected.add(sample)
                    sumSq += (readBuf[i].toDouble() * readBuf[i].toDouble())
                }
                val rms = sqrt(sumSq / read.coerceAtLeast(1))
                if (rms > 420.0) {
                    if (!heardSpeech) onStatus("Speech detected...")
                    heardSpeech = true
                    lastSpeechMs = now
                }
                if (heardSpeech && (now - lastSpeechMs > silenceTimeoutMs)) {
                    break
                }
                // If user never started speaking within 4.5s, stop early
                if (!heardSpeech && (now - startMs > 4500L)) {
                    break
                }
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        if (!heardSpeech || collected.size < sampleRate / 4) {
            return@withContext Result.success("")
        }

        onStatus("Transcribing offline...")
        return@withContext runCatching {
            val floatArray = FloatArray(collected.size)
            for (i in collected.indices) floatArray[i] = collected[i]
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(floatArray, sampleRate = sampleRate)
                rec.decode(stream)
                rec.getResult(stream).text.trim()
            } finally {
                stream.release()
            }
        }
    }

    @Synchronized
    fun release() {
        recognizer?.release()
        recognizer = null
        loadedLanguageCode = null
    }
}
