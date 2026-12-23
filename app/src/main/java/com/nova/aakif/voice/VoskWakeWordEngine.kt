package com.nova.aakif.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.CancellationException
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
     * Listens continuously for the wake word (e.g. "Hey Nova" or "Nova"), skipping silence via VAD
     * and keeping a rolling PCM buffer so speaker verification can verify the owner's voice.
     *
     * Supports single-sentence wake + command like "Nova, WhatsApp kholo" WITHOUT waiting for a beep:
     * once the wake phrase is heard, Vosk keeps collecting speech until [pauseTimeoutMs] of silence
     * and passes both the full audio buffer and any trailing [inlineCommand] to [onWakeDetected].
     */
    @SuppressLint("MissingPermission")
    suspend fun listenForWakeWord(
        wakePhrase: String,
        variant: VoskVariant,
        vadSensitivity: Float = 0.50f,
        pauseTimeoutMs: Long = 1400L,
        shouldPause: () -> Boolean = { false },
        onWakeDetected: suspend (wakeAudioSamples: FloatArray, tailOnlyAudio: FloatArray, inlineCommand: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant) ?: return@withContext
        val normalizedWake = wakePhrase.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalizedWake.isEmpty()) return@withContext

        vadEngine.prepare(vadSensitivity, pauseTimeoutMs)
        vadEngine.reset()

        // Use full recognizer (no restrictive grammar) so trailing commands like "Nova, WhatsApp kholo" are captured in one breath.
        val recognizer = try {
            Recognizer(model, 16000.0f)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return@withContext
        }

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
            runCatching { recognizer.close() }
            if (t is CancellationException) throw t
            return@withContext
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
            return@withContext
        }

        val buffer = ShortArray(1536)
        val ringMax = sampleRate * 3 // 3s rolling pre-trigger buffer
        val ring = FloatArray(ringMax)
        var ringWriteIdx = 0
        var ringFilled = false
        var ambientRms = 0.008f
        var lastTriggerMs = 0L

        var capturingTail = false
        var tailStartMs = 0L
        var lastSpeechMs = 0L
        val fullAudioBuf = ArrayList<Float>(sampleRate * 6)
        val tailOnlyBuf = ArrayList<Float>(sampleRate * 5)
        var lastSeenText = ""

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                if (shouldPause()) break

                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val floats = FloatArray(read)
                var sumSq = 0.0
                for (i in 0 until read) {
                    val f = buffer[i] / 32768.0f
                    floats[i] = f
                    sumSq += f.toDouble() * f.toDouble()
                    if (capturingTail) {
                        fullAudioBuf.add(f)
                        tailOnlyBuf.add(f)
                    } else {
                        ring[ringWriteIdx] = f
                        ringWriteIdx++
                        if (ringWriteIdx >= ringMax) {
                            ringWriteIdx = 0
                            ringFilled = true
                        }
                    }
                }
                val rms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()
                val speech = vadEngine.isSpeechChunk(floats, vadSensitivity, ambientRms)
                val now = System.currentTimeMillis()
                if (speech) {
                    lastSpeechMs = now
                } else if (!capturingTail) {
                    ambientRms = (ambientRms * 0.90f) + (rms * 0.10f)
                }

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                val jsonText = if (isFinal) recognizer.result else recognizer.partialResult
                val key = if (isFinal) "text" else "partial"
                val spoken = extractJsonField(jsonText, key)
                if (spoken.isNotBlank()) lastSeenText = spoken

                if (!capturingTail) {
                    val (matchedWake, _) = ContinuousSessionHelper.extractWakeAndCommand(spoken, normalizedWake)
                    val containsWake = matchedWake || spoken.lowercase().contains(normalizedWake)
                    if (containsWake && (now - lastTriggerMs > 1800L)) {
                        capturingTail = true
                        tailStartMs = now
                        lastSpeechMs = now
                        fullAudioBuf.clear()
                        tailOnlyBuf.clear()
                        val preClip = snapshotRing(ring, ringWriteIdx, ringFilled)
                        preClip.forEach { fullAudioBuf.add(it) }
                        // Keep last ~250ms lead-in so first syllable after wake word isn't clipped during Whisper re-transcription
                        val leadIn = (sampleRate / 4).coerceAtMost(preClip.size)
                        for (j in (preClip.size - leadIn) until preClip.size) {
                            tailOnlyBuf.add(preClip[j])
                        }
                        if (isFinal) {
                            val (_, inlineCmd) = ContinuousSessionHelper.extractWakeAndCommand(spoken, normalizedWake)
                            val finalInline = if (matchedWake) inlineCmd else spoken.lowercase()
                                .substringAfter(normalizedWake, "").trim()
                            lastTriggerMs = now
                            capturingTail = false
                            val fullAudio = fullAudioBuf.toFloatArray()
                            val tailAudio = tailOnlyBuf.toFloatArray()
                            fullAudioBuf.clear()
                            tailOnlyBuf.clear()
                            runCatching { recorder.stop() }
                            onWakeDetected(fullAudio, tailAudio, finalInline)
                            runCatching { recognizer.finalResult }
                            lastSeenText = ""
                            vadEngine.reset()
                            if (currentCoroutineContext().isActive && !shouldPause()) {
                                val resumed = runCatching { recorder.startRecording() }.isSuccess
                                if (!resumed) break
                            }
                        }
                    }
                } else {
                    val silentFor = now - lastSpeechMs
                    val elapsedTail = now - tailStartMs
                    val waitMs = if (lastSeenText.split(Regex("\\s+")).size > 2) pauseTimeoutMs else 850L
                    if (isFinal || silentFor >= waitMs || elapsedTail >= 8500L) {
                        val finalSpoken = if (isFinal && spoken.isNotBlank()) {
                            spoken
                        } else {
                            extractJsonField(recognizer.finalResult, "text").ifBlank { lastSeenText }
                        }
                        val (matchedWake, inlineCmd) = ContinuousSessionHelper.extractWakeAndCommand(finalSpoken, normalizedWake)
                        val finalInline = if (matchedWake) inlineCmd else finalSpoken.lowercase()
                            .substringAfter(normalizedWake, "").trim()
                        lastTriggerMs = now
                        capturingTail = false
                        val fullAudio = fullAudioBuf.toFloatArray()
                        val tailAudio = tailOnlyBuf.toFloatArray()
                        fullAudioBuf.clear()
                        tailOnlyBuf.clear()
                        lastSeenText = ""
                        runCatching { recorder.stop() }
                        onWakeDetected(fullAudio, tailAudio, finalInline)
                        vadEngine.reset()
                        if (currentCoroutineContext().isActive && !shouldPause()) {
                            val resumed = runCatching { recorder.startRecording() }.isSuccess
                            if (!resumed) break
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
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

        val recognizer = try {
            Recognizer(model, 16000.0f)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return@withContext Result.failure(t)
        }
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
            runCatching { recognizer.close() }
            if (t is CancellationException) throw t
            return@withContext Result.failure(t)
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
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
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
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
