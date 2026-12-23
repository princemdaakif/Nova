package com.nova.aakif.voice

import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlin.math.sqrt

/**
 * Voice Activity Detection using sherpa-onnx Silero VAD when downloaded,
 * with a calibrated adaptive RMS fallback so silence/noise is always skipped.
 *
 * sensitivity: 0.15 (least sensitive / noisy rooms) .. 0.90 (most sensitive / quiet rooms)
 */
class SileroVadEngine(private val packRepository: LanguagePackRepository) {

    @Volatile
    private var vad: Vad? = null

    @Volatile
    private var configuredSensitivity: Float = -1f

    @Volatile
    private var configuredPauseSec: Float = -1f

    private var scratchWindow: FloatArray = FloatArray(512)

    @Synchronized
    fun prepare(sensitivity: Float, pauseTimeoutMs: Long): Boolean {
        val modelFile = packRepository.getValidSileroVadFile() ?: return false
        val threshold = sensitivityToSileroThreshold(sensitivity)
        val pauseSec = (pauseTimeoutMs / 1000f).coerceIn(0.8f, 3.5f)
        if (vad != null &&
            kotlin.math.abs(configuredSensitivity - sensitivity) < 0.03f &&
            kotlin.math.abs(configuredPauseSec - pauseSec) < 0.1f
        ) {
            vad?.reset()
            return true
        }
        vad?.release()
        vad = null

        val sileroCfg = SileroVadModelConfig(
            model = modelFile.absolutePath,
            threshold = threshold,
            minSilenceDuration = pauseSec,
            minSpeechDuration = 0.20f,
            windowSize = 512,
            maxSpeechDuration = 12.0f
        )
        val config = VadModelConfig(
            sileroVadModelConfig = sileroCfg,
            sampleRate = 16000,
            numThreads = 1,
            provider = "cpu",
            debug = false
        )
        return runCatching {
            Vad(assetManager = null, config = config).also {
                vad = it
                configuredSensitivity = sensitivity
                configuredPauseSec = pauseSec
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Feeds a 16kHz float chunk into Silero VAD (or adaptive RMS fallback) and returns true
     * if human speech is detected in the chunk.
     */
    @Synchronized
    fun isSpeechChunk(
        floatChunk: FloatArray,
        sensitivity: Float,
        ambientNoiseRms: Float
    ): Boolean {
        val activeVad = vad
        if (activeVad != null) {
            return runCatching {
                val windowSize = activeVad.config.sileroVadModelConfig.windowSize.coerceAtLeast(256)
                if (scratchWindow.size != windowSize) {
                    scratchWindow = FloatArray(windowSize)
                }
                var speechFound = false
                var offset = 0
                while (offset + windowSize <= floatChunk.size) {
                    System.arraycopy(floatChunk, offset, scratchWindow, 0, windowSize)
                    activeVad.acceptWaveform(scratchWindow)
                    if (activeVad.isSpeechDetected()) {
                        speechFound = true
                    }
                    offset += windowSize
                }
                speechFound
            }.getOrElse {
                isSpeechByEnergy(floatChunk, sensitivity, ambientNoiseRms)
            }
        }
        return isSpeechByEnergy(floatChunk, sensitivity, ambientNoiseRms)
    }

    fun isSpeechByEnergy(
        floatChunk: FloatArray,
        sensitivity: Float,
        ambientNoiseRms: Float
    ): Boolean {
        var sumSq = 0.0
        for (v in floatChunk) sumSq += v.toDouble() * v.toDouble()
        val rms = sqrt(sumSq / floatChunk.size.coerceAtLeast(1)).toFloat()
        val baseThreshold = sensitivityToEnergyThreshold(sensitivity)
        val dynamicThreshold = (ambientNoiseRms * 2.1f).coerceAtLeast(baseThreshold)
        return rms >= dynamicThreshold
    }

    @Synchronized
    fun reset() {
        runCatching { vad?.reset() }
    }

    @Synchronized
    fun release() {
        vad?.release()
        vad = null
        configuredSensitivity = -1f
        configuredPauseSec = -1f
    }

    companion object {
        // High user sensitivity (0.9) => lower Silero threshold (0.28)
        // Low user sensitivity (0.15) => higher Silero threshold (0.72)
        fun sensitivityToSileroThreshold(sensitivity: Float): Float {
            val s = sensitivity.coerceIn(0.15f, 0.90f)
            return (0.80f - (s * 0.58f)).coerceIn(0.25f, 0.78f)
        }

        // Normalized float RMS threshold fallback when Silero model is not yet downloaded
        fun sensitivityToEnergyThreshold(sensitivity: Float): Float {
            val s = sensitivity.coerceIn(0.15f, 0.90f)
            return (0.032f - (s * 0.025f)).coerceIn(0.008f, 0.032f)
        }
    }
}
