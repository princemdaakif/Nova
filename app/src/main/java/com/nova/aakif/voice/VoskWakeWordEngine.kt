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
import kotlinx.coroutines.delay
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
        if (vocabFile == null) {
            val installed = packRepository.isVoskInstalled(variant)
            return WakeWordVocabResult(
                modelInstalled = installed,
                allWordsInVocabulary = installed,
                missingWords = emptyList()
            )
        }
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
     * Listens continuously for the wake word (e.g. "Hey Nova" or "Nova"), gating heavy Vosk
     * decoding during prolonged silence (with a ~288ms PCM pre-roll so the first syllable is
     * never clipped) and keeping a rolling PCM buffer trimmed to real speech for Voice Lock.
     *
     * Supports single-sentence wake + command like "Nova, WhatsApp kholo" WITHOUT waiting for a beep:
     * once the wake phrase is heard, Vosk keeps collecting speech until silence and passes both
     * the trimmed wake audio and any trailing [inlineCommand] to [onWakeDetected].
     */
    @SuppressLint("MissingPermission")
    suspend fun listenForWakeWord(
        wakePhrase: String,
        variant: VoskVariant,
        vadSensitivity: Float = 0.50f,
        pauseTimeoutMs: Long = 1400L,
        shouldPause: () -> Boolean = { false },
        isForceOpenGate: () -> Boolean = { false },
        onAudioLevel: (Float) -> Unit = {},
        onWakeDetected: suspend (wakeAudioSamples: FloatArray, tailOnlyAudio: FloatArray, inlineCommand: String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant) ?: return@withContext false
        val normalizedWake = wakePhrase.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalizedWake.isEmpty()) return@withContext false
        val wakeRegexes = ContinuousSessionHelper.buildWakeRegexes(normalizedWake)

        vadEngine.prepare(vadSensitivity, pauseTimeoutMs)
        vadEngine.reset()

        // Full recognizer (no restrictive grammar) so trailing commands like "Nova, WhatsApp kholo" are captured in one breath.
        val recognizer = try {
            Recognizer(model, 16000.0f)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return@withContext false
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = openAudioRecorder(sampleRate, minBuf * 2) ?: run {
            runCatching { recognizer.close() }
            return@withContext false
        }

        val chunkCap = 1536 // 96ms @ 16kHz (exact 3x Silero 512-sample windows)
        val buffer = ShortArray(chunkCap)
        val floatChunk = FloatArray(chunkCap)

        // 3-chunk (~288ms) PCM pre-roll fed into Vosk when speech wakes the decoder from idle.
        val preRollSlots = 3
        val preRollPcm = Array(preRollSlots) { ShortArray(chunkCap) }
        val preRollLens = IntArray(preRollSlots)
        var preRollIdx = 0
        var preRollCount = 0

        val ringMax = sampleRate * 2 // 2s rolling pre-trigger float buffer for speaker verification
        val ring = FloatArray(ringMax)
        var ringWriteIdx = 0
        var ringFilled = false
        var ambientRms = 0.008f
        var lastTriggerMs = 0L

        var capturingTail = false
        var tailStartMs = 0L
        var lastSpeechMs = 0L
        var lastRmsActiveMs = 0L
        var voskActiveUntilMs = 0L
        var voskNeedsReset = false

        val fullAudioBuf = PrimitiveFloatBuffer(sampleRate * 5)
        val tailOnlyBuf = PrimitiveFloatBuffer(sampleRate * 4)
        var lastSeenText = ""
        var lastWordCount = 0
        var lastPartialParsed = ""
        var consecutiveReadErrors = 0
        var lastPartialCheckMs = 0L

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                if (shouldPause()) break

                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) {
                    consecutiveReadErrors++
                    if (consecutiveReadErrors >= 20) return@withContext false
                    delay(25L)
                    continue
                }
                consecutiveReadErrors = 0

                var sumSq = 0.0
                for (i in 0 until read) {
                    val f = buffer[i] / 32768.0f
                    floatChunk[i] = f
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
                // Cap ambient noise used by the idle gate so fans/AC never starve "Nova" or "Hey Nova"
                val cappedAmbient = ambientRms.coerceAtMost(0.012f)
                val rmsThreshold = maxOf(
                    cappedAmbient * 1.22f,
                    SileroVadEngine.sensitivityToEnergyThreshold(vadSensitivity) * 0.60f,
                    0.0040f
                )
                val rmsActive = rms >= rmsThreshold
                val now = System.currentTimeMillis()
                if (rmsActive) {
                    lastRmsActiveMs = now
                } else if (!capturingTail) {
                    ambientRms = (ambientRms * 0.94f) + (rms * 0.06f)
                }

                if (capturingTail || rmsActive) {
                    onAudioLevel((rms / 0.14f).coerceIn(0f, 1f))
                } else {
                    onAudioLevel(0f)
                }

                val forceOpen = isForceOpenGate()
                // Skip heavy Silero VAD + Vosk CPU decoding during prolonged background silence.
                // When the user is inside Nova (forceOpen), keep Vosk responsive for instant "Nova" wake-up.
                val shouldRunVad = capturingTail || rmsActive || (now < voskActiveUntilMs)
                val speech = if (shouldRunVad) {
                    val slice = if (read == chunkCap) floatChunk else floatChunk.copyOf(read)
                    vadEngine.isSpeechChunk(slice, vadSensitivity, cappedAmbient)
                } else {
                    false
                }
                if (speech) {
                    lastSpeechMs = now
                }

                val feedVosk = forceOpen || capturingTail || rmsActive || speech || (now < voskActiveUntilMs)
                if (!feedVosk) {
                    if (voskNeedsReset) {
                        runCatching { recognizer.reset() }
                        voskNeedsReset = false
                        lastPartialParsed = ""
                        lastSeenText = ""
                        lastWordCount = 0
                    }
                    // Stash chunk in pre-roll ring so the start of the next word is never clipped.
                    System.arraycopy(buffer, 0, preRollPcm[preRollIdx], 0, read)
                    preRollLens[preRollIdx] = read
                    preRollIdx = (preRollIdx + 1) % preRollSlots
                    if (preRollCount < preRollSlots) preRollCount++
                    continue
                }

                // Wake Vosk up with pre-rolled PCM frames when transitioning out of idle silence.
                if (preRollCount > 0) {
                    val startSlot = (preRollIdx - preRollCount + preRollSlots) % preRollSlots
                    for (k in 0 until preRollCount) {
                        val slot = (startSlot + k) % preRollSlots
                        val len = preRollLens[slot]
                        if (len > 0) recognizer.acceptWaveForm(preRollPcm[slot], len)
                    }
                    preRollCount = 0
                }
                voskNeedsReset = true
                if (rmsActive || speech) {
                    voskActiveUntilMs = now + 1400L
                }

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                val shouldCheckPartial = isFinal || capturingTail || (now - lastPartialCheckMs >= 160L)
                val spoken = if (shouldCheckPartial) {
                    lastPartialCheckMs = now
                    val jsonText = if (isFinal) recognizer.result else recognizer.partialResult
                    val key = if (isFinal) "text" else "partial"
                    extractJsonField(jsonText, key)
                } else {
                    ""
                }
                if (spoken.isNotBlank()) {
                    lastSeenText = spoken
                    lastWordCount = countWords(spoken)
                }

                if (!capturingTail) {
                    if (spoken.isNotBlank() && (isFinal || spoken != lastPartialParsed)) {
                        lastPartialParsed = spoken
                        val (matchedWake, inlineAfterWake) = ContinuousSessionHelper.findWakeInUtterance(
                            spoken,
                            normalizedWake,
                            wakeRegexes
                        )
                        if (matchedWake && (now - lastTriggerMs > 1200L)) {
                            capturingTail = true
                            tailStartMs = now
                            lastSpeechMs = now
                            lastRmsActiveMs = now
                            fullAudioBuf.clear()
                            tailOnlyBuf.clear()
                            val preClip = snapshotRing(ring, ringWriteIdx, ringFilled)
                            fullAudioBuf.addAll(preClip, preClip.size)
                            // Keep last ~250ms lead-in so first syllable after wake word isn't clipped during re-transcription
                            val leadIn = (sampleRate / 4).coerceAtMost(preClip.size)
                            tailOnlyBuf.addSlice(preClip, preClip.size - leadIn, leadIn)
                            if (isFinal) {
                                lastTriggerMs = now
                                capturingTail = false
                                val rawFull = fullAudioBuf.toFloatArray()
                                val tailAudio = tailOnlyBuf.toFloatArray()
                                fullAudioBuf.clear()
                                tailOnlyBuf.clear()
                                val trimmedWake = SpeakerMath.trimSilence(rawFull, sampleRate)
                                val wakeAudio = if (trimmedWake.size >= (sampleRate * 0.40f).toInt()) trimmedWake else rawFull
                                lastSeenText = ""
                                lastWordCount = 0
                                lastPartialParsed = ""
                                voskActiveUntilMs = 0L
                                runCatching { recorder.stop() }
                                onWakeDetected(wakeAudio, tailAudio, inlineAfterWake)
                                runCatching { recognizer.reset() }
                                voskNeedsReset = false
                                vadEngine.reset()
                                if (currentCoroutineContext().isActive && !shouldPause()) {
                                    val resumed = runCatching { recorder.startRecording() }.isSuccess
                                    if (!resumed) return@withContext false
                                }
                            }
                        }
                    }
                } else {
                    // Use RMS hang-time for snappy bare wake response (avoids waiting for Silero's 1.5s minSilenceDuration).
                    val rmsSilentFor = now - lastRmsActiveMs
                    val elapsedTail = now - tailStartMs
                    val isBareWake = lastWordCount <= 2
                    val waitMs = if (isBareWake) 520L else pauseTimeoutMs.coerceAtMost(1400L)
                    if (isFinal || rmsSilentFor >= waitMs || elapsedTail >= 7500L) {
                        val finalSpoken = if (isFinal && spoken.isNotBlank()) {
                            spoken
                        } else {
                            extractJsonField(recognizer.finalResult, "text").ifBlank { lastSeenText }
                        }
                        val (_, finalInline) = ContinuousSessionHelper.findWakeInUtterance(
                            finalSpoken,
                            normalizedWake,
                            wakeRegexes
                        )
                        lastTriggerMs = now
                        capturingTail = false
                        val rawFull = fullAudioBuf.toFloatArray()
                        val tailAudio = tailOnlyBuf.toFloatArray()
                        fullAudioBuf.clear()
                        tailOnlyBuf.clear()
                        val trimmedWake = SpeakerMath.trimSilence(rawFull, sampleRate)
                        val wakeAudio = if (trimmedWake.size >= (sampleRate * 0.40f).toInt()) trimmedWake else rawFull
                        lastSeenText = ""
                        lastWordCount = 0
                        lastPartialParsed = ""
                        voskActiveUntilMs = 0L
                        runCatching { recorder.stop() }
                        onWakeDetected(wakeAudio, tailAudio, finalInline)
                        runCatching { recognizer.reset() }
                        voskNeedsReset = false
                        vadEngine.reset()
                        if (currentCoroutineContext().isActive && !shouldPause()) {
                            val resumed = runCatching { recorder.startRecording() }.isSuccess
                            if (!resumed) return@withContext false
                        }
                    }
                }
            }
            true
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            false
        } finally {
            onAudioLevel(0f)
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecorder(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val rec = runCatching {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull() ?: continue
            if (rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec.release() }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    suspend fun transcribeCommandOnce(
        variant: VoskVariant,
        vadSensitivity: Float = 0.50f,
        maxDurationMs: Long = 10000L,
        silenceTimeoutMs: Long = 1500L,
        onPartial: (String) -> Unit = {},
        onAudioLevel: (Float) -> Unit = {}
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

        val recorder = openAudioRecorder(sampleRate, minBuf * 2) ?: run {
            runCatching { recognizer.close() }
            return@withContext Result.failure(IllegalStateException("Microphone unavailable"))
        }

        val chunkCap = 1536
        val buffer = ShortArray(chunkCap)
        val chunk = FloatArray(chunkCap)
        val collected = PrimitiveFloatBuffer(sampleRate * 5)
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var lastPartialEmitMs = 0L
        var lastPartialText = ""
        var heardSpeech = false
        var ambientRms = 0.008f
        var readErrors = 0

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - startMs > maxDurationMs) break

                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) {
                    readErrors++
                    if (readErrors >= 20) break
                    delay(25L)
                    continue
                }
                readErrors = 0

                var sumSq = 0.0
                for (i in 0 until read) {
                    val f = buffer[i] / 32768.0f
                    chunk[i] = f
                    sumSq += f.toDouble() * f.toDouble()
                    if (heardSpeech) collected.add(f)
                }
                val chunkRms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat()
                onAudioLevel((chunkRms / 0.14f).coerceIn(0f, 1f))
                val slice = if (read == chunkCap) chunk else chunk.copyOf(read)
                val speech = vadEngine.isSpeechChunk(slice, vadSensitivity, ambientRms)
                if (speech) {
                    if (!heardSpeech) {
                        collected.addAll(chunk, read)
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
                } else if (now - lastPartialEmitMs >= 100L) {
                    lastPartialEmitMs = now
                    val partial = extractJsonField(recognizer.partialResult, "partial")
                    if (partial.isNotBlank() && partial != lastPartialText) {
                        lastPartialText = partial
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
            onAudioLevel(0f)
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
        }
    }

    private fun countWords(text: String): Int {
        var count = 0
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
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

    /** Zero-boxing growable primitive FloatArray buffer for real-time audio capture. */
    private class PrimitiveFloatBuffer(initialCapacity: Int) {
        private var data = FloatArray(initialCapacity.coerceAtLeast(1024))
        private var size = 0

        fun clear() {
            size = 0
        }

        fun add(value: Float) {
            ensureCapacity(size + 1)
            data[size++] = value
        }

        fun addAll(src: FloatArray, length: Int) {
            if (length <= 0) return
            ensureCapacity(size + length)
            System.arraycopy(src, 0, data, size, length)
            size += length
        }

        fun addSlice(src: FloatArray, offset: Int, length: Int) {
            if (length <= 0) return
            ensureCapacity(size + length)
            System.arraycopy(src, offset, data, size, length)
            size += length
        }

        fun toFloatArray(): FloatArray = data.copyOf(size)

        private fun ensureCapacity(needed: Int) {
            if (needed <= data.size) return
            val grown = (data.size * 2).coerceAtLeast(needed)
            data = data.copyOf(grown)
        }
    }
}
