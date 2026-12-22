package com.nova.aakif.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class AndroidSpeechRecognizerBridge(private val context: Context) {

    fun isOnDeviceAvailable(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    suspend fun recognizeEnglishOnce(
        timeoutMs: Long = 10000L,
        pauseTimeoutMs: Long = 1500L,
        onPartial: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.Main) {
        if (!isOnDeviceAvailable()) {
            return@withContext Result.failure(IllegalStateException("On-device SpeechRecognizer unavailable"))
        }

        val recognizer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrElse {
            return@withContext Result.failure(it)
        }

        val outcome = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Result<String>> { cont ->
                var settled = false
                fun finish(res: Result<String>) {
                    if (!settled && cont.isActive) {
                        settled = true
                        cont.resume(res)
                    }
                }

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onPartialResults(partialResults: Bundle?) {
                        val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = list?.firstOrNull().orEmpty()
                        if (partial.isNotBlank()) onPartial(partial)
                    }

                    override fun onResults(results: Bundle?) {
                        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = list?.firstOrNull().orEmpty().trim()
                        finish(Result.success(text))
                    }

                    override fun onError(error: Int) {
                        finish(Result.failure(IllegalStateException("SpeechRecognizer error code $error")))
                    }
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseTimeoutMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pauseTimeoutMs)
                }

                cont.invokeOnCancellation {
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                }

                runCatching {
                    recognizer.startListening(intent)
                }.onFailure {
                    finish(Result.failure(it))
                }
            }
        }

        runCatching { recognizer.destroy() }
        outcome ?: Result.failure(IllegalStateException("On-device SpeechRecognizer timed out"))
    }
}
