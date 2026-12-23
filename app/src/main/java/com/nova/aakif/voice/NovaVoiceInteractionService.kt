package com.nova.aakif.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.UserManager
import android.speech.RecognitionService
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * When Nova is set as the device's default digital assistant, Android invokes onReady()
 * early after unlock, allowing Nova to restore listening cleanly when allowed.
 */
class NovaVoiceInteractionService : VoiceInteractionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReady() {
        super.onReady()
        val um = getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) return

        val app = application as? NovaApplication ?: return
        scope.launch {
            val startOnBoot = app.preferences.current().startOnBoot
            if (!startOnBoot) return@launch
            if (app.voiceCoordinator.state.value.isServiceRunning) return@launch
            val started = runCatching {
                NovaVoiceService.start(this@NovaVoiceInteractionService)
                true
            }.getOrDefault(false)
            if (!started) {
                NovaBootReceiver.showHighPriorityTapToStartNotification(this@NovaVoiceInteractionService)
            }
        }
    }

    override fun onShutdown() {
        scope.cancel()
        super.onShutdown()
    }
}

class NovaVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return NovaVoiceSession(this)
    }
}

class NovaVoiceSession(private val ctx: Context) : VoiceInteractionSession(ctx) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = MainActivity.ACTION_START_LISTENING
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(intent) }
        hide()
    }
}

/**
 * Offline Android RecognitionService required by VoiceInteractionService metadata
 * when Nova is selected as the device's Default Digital Assistant.
 */
class NovaRecognitionService : RecognitionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: kotlinx.coroutines.Job? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        val cb = listener ?: return
        val app = application as? NovaApplication
        if (app == null) {
            runCatching { cb.error(android.speech.SpeechRecognizer.ERROR_SERVER) }
            return
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { cb.error(android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            runCatching { cb.readyForSpeech(Bundle()) }
            val settings = app.preferences.current()
            val result = if (settings.activeSpeechLanguage != "en") {
                app.sherpaEngine.captureAndTranscribe(
                    languageCode = settings.activeSpeechLanguage,
                    vadSensitivity = settings.vadSensitivity,
                    pauseTimeoutMs = settings.pauseTimeoutMs,
                    onPartial = { partial ->
                        val b = Bundle().apply {
                            putStringArrayList(
                                android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
                                arrayListOf(partial)
                            )
                        }
                        runCatching { cb.partialResults(b) }
                    }
                )
            } else {
                app.voskEngine.transcribeCommandOnce(
                    variant = settings.voskVariant,
                    vadSensitivity = settings.vadSensitivity,
                    silenceTimeoutMs = settings.pauseTimeoutMs,
                    onPartial = { partial ->
                        val b = Bundle().apply {
                            putStringArrayList(
                                android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
                                arrayListOf(partial)
                            )
                        }
                        runCatching { cb.partialResults(b) }
                    }
                )
            }
            result.onSuccess { captured ->
                val b = Bundle().apply {
                    putStringArrayList(
                        android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
                        arrayListOf(captured.text)
                    )
                }
                runCatching { cb.results(b) }
            }.onFailure {
                runCatching { cb.error(android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
            }
        }
    }

    override fun onCancel(listener: Callback?) {
        activeJob?.cancel()
        activeJob = null
    }

    override fun onStopListening(listener: Callback?) {
        activeJob?.cancel()
        activeJob = null
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
