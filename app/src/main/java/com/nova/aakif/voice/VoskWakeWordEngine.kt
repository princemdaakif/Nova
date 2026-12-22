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

class VoskWakeWordEngine(private val packRepository: LanguagePackRepository) {

    @Volatile
    private var loadedVariant: VoskVariant? = null

    @Volatile
    private var loadedModel: Model? = null

    @Volatile
    private var vocabCache: Set<String>? = null

    init {
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
    }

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

    @SuppressLint("MissingPermission")
    suspend fun listenForWakeWord(
        wakePhrase: String,
        variant: VoskVariant,
        onWakeDetected: suspend () -> Unit
    ) = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant) ?: return@withContext
        val normalizedWake = wakePhrase.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalizedWake.isEmpty()) return@withContext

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

        val buffer = ShortArray(2048)
        var lastTriggerMs = 0L
        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                val jsonText = if (isFinal) recognizer.result else recognizer.partialResult
                val key = if (isFinal) "text" else "partial"
                val spoken = extractJsonField(jsonText, key).lowercase()

                if (spoken.contains(normalizedWake)) {
                    val now = System.currentTimeMillis()
                    if (now - lastTriggerMs > 1800L) {
                        lastTriggerMs = now
                        recorder.stop()
                        onWakeDetected()
                        // Reset recognizer state before resuming
                        recognizer.finalResult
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
        maxDurationMs: Long = 7000L,
        silenceTimeoutMs: Long = 1300L,
        onPartial: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val model = ensureModelLoaded(variant)
            ?: return@withContext Result.failure(IllegalStateException("Vosk English model not downloaded"))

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

        val buffer = ShortArray(2048)
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var heardSpeech = false

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - startMs > maxDurationMs) break

                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val rms = computeRms(buffer, read)
                if (rms > 420.0) {
                    heardSpeech = true
                    lastSpeechMs = now
                }

                val isFinal = recognizer.acceptWaveForm(buffer, read)
                if (isFinal) {
                    val txt = extractJsonField(recognizer.result, "text")
                    if (txt.isNotBlank()) return@withContext Result.success(txt)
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
            }
            val finalTxt = extractJsonField(recognizer.finalResult, "text")
            Result.success(finalTxt)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { recognizer.close() }
        }
    }

    fun release() {
        loadedModel?.close()
        loadedModel = null
        loadedVariant = null
    }

    private fun extractJsonField(json: String, field: String): String {
        return runCatching { JSONObject(json).optString(field, "").trim() }.getOrDefault("")
    }

    private fun computeRms(samples: ShortArray, len: Int): Double {
        var sum = 0.0
        for (i in 0 until len) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sqrt(sum / len.coerceAtLeast(1))
    }
}
