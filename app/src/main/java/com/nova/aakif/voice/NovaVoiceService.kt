package com.nova.aakif.voice

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NovaVoiceService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeWordJob: Job? = null
    private var singleCaptureJob: Job? = null

    private val app: NovaApplication
        get() = application as NovaApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        observeCoordinatorForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServiceCleanly()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                if (!promoteToForeground("Listening for command...")) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                triggerSingleCommandCapture()
                return START_STICKY
            }
            else -> {
                if (!promoteToForeground("Starting Nova voice listener...")) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startWakeWordLoop()
                return START_STICKY
            }
        }
    }

    private fun promoteToForeground(statusText: String): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            app.voiceCoordinator.setServiceRunning(false, "Microphone permission required.")
            return false
        }
        val notification = buildNotification(statusText)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse {
            app.voiceCoordinator.setServiceRunning(false, "Unable to start microphone service: ${it.message}")
            false
        }
    }

    private fun startWakeWordLoop() {
        if (wakeWordJob?.isActive == true) return
        wakeWordJob = serviceScope.launch {
            app.voiceCoordinator.setServiceRunning(true, "Preparing offline wake word...")
            while (isActive) {
                val settings = app.preferences.current()
                val voskInstalled = app.languagePackRepository.isVoskInstalled(settings.voskVariant)
                if (!voskInstalled) {
                    app.voiceCoordinator.setServiceRunning(
                        true,
                        "Service active (download Vosk English pack for wake word \"${settings.wakeWord}\")"
                    )
                    delay(4000L)
                    continue
                }

                app.voiceCoordinator.setServiceRunning(
                    true,
                    "Say \"${settings.wakeWord}\" (offline)"
                )
                app.voskEngine.listenForWakeWord(
                    wakePhrase = settings.wakeWord,
                    variant = settings.voskVariant,
                    vadSensitivity = settings.vadSensitivity
                ) { wakeAudio ->
                    val allowed = app.voiceCoordinator.verifyWakeWordSpeaker(wakeAudio)
                    if (allowed) {
                        playWakeChime()
                        app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = true)
                    }
                }
                delay(400L)
            }
        }
    }

    private fun triggerSingleCommandCapture() {
        if (singleCaptureJob?.isActive == true) return
        singleCaptureJob = serviceScope.launch {
            wakeWordJob?.cancel()
            playWakeChime()
            app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = false)
            startWakeWordLoop()
        }
    }

    private fun observeCoordinatorForNotification() {
        serviceScope.launch {
            app.voiceCoordinator.state.collectLatest { st ->
                if (st.isServiceRunning) {
                    val nm = getSystemService(android.app.NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID, buildNotification(st.statusDetail))
                }
            }
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, NovaVoiceService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenNowIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, NovaVoiceService::class.java).apply { action = ACTION_LISTEN_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NovaApplication.CHANNEL_LISTENING)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_btn_speak_now, "Listen", listenNowIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    private fun playWakeChime() {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
            serviceScope.launch {
                delay(200L)
                runCatching { tg.release() }
            }
        }
    }

    private fun stopServiceCleanly() {
        wakeWordJob?.cancel()
        singleCaptureJob?.cancel()
        app.voiceCoordinator.setServiceRunning(false, "Listening stopped")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        wakeWordJob?.cancel()
        singleCaptureJob?.cancel()
        app.voiceCoordinator.setServiceRunning(false)
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.nova.aakif.action.START"
        const val ACTION_STOP = "com.nova.aakif.action.STOP"
        const val ACTION_LISTEN_NOW = "com.nova.aakif.action.LISTEN_NOW"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            val intent = Intent(context, NovaVoiceService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun listenNow(context: Context) {
            val intent = Intent(context, NovaVoiceService::class.java).apply {
                action = ACTION_LISTEN_NOW
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, NovaVoiceService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
