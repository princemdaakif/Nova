package com.nova.aakif.voice

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.R
import com.nova.aakif.accessibility.NovaAccessibilityService
import com.nova.aakif.accessibility.NovaOverlayManager
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.quick.NovaControlSurfaceUpdater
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
    private var fallbackOverlay: NovaOverlayManager? = null
    private var audioManager: AudioManager? = null
    private var keyguardManager: KeyguardManager? = null
    private var powerManager: PowerManager? = null

    @Volatile
    private var callActive: Boolean = false

    @Volatile
    private var screenOffOrLocked: Boolean = false

    private var modeChangedListener: Any? = null
    private var lastNotifText: String = ""
    private var lastNotifSession: Boolean = false
    private var lastNotifMuted: Boolean = false
    private var lastControlRunning: Boolean = false
    private var lastControlSession: Boolean = false
    private var lastControlMuted: Boolean = false
    private var lastNotifMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffOrLocked = true
                    app.voiceCoordinator.endSession("Screen locked. Say \"Nova\" after unlocking.")
                    hideMicIndicatorEverywhere()
                }
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    screenOffOrLocked = isDeviceLockedOrOff()
                }
            }
        }
    }

    private val app: NovaApplication
        get() = application as NovaApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        fallbackOverlay = NovaOverlayManager(this, isAccessibilityOverlay = false)
        callActive = ContinuousSessionHelper.isCallAudioMode(audioManager?.mode ?: AudioManager.MODE_NORMAL)
        screenOffOrLocked = isDeviceLockedOrOff()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnModeChangedListener { mode ->
                val inCall = ContinuousSessionHelper.isCallAudioMode(mode)
                callActive = inCall
                app.voiceCoordinator.setPausedForCall(inCall)
                if (inCall) {
                    hideMicIndicatorEverywhere()
                }
            }
            modeChangedListener = listener
            runCatching { audioManager?.addOnModeChangedListener(mainExecutor, listener) }
        }

        observeCoordinatorForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServiceCleanly()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                val nowMuted = app.voiceCoordinator.toggleMicMuted()
                NovaControlSurfaceUpdater.refreshAll(this)
                if (!nowMuted && !app.voiceCoordinator.state.value.isServiceRunning) {
                    if (!promoteToForeground("Starting Nova voice listener...")) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    startWakeWordLoop()
                }
                return START_STICKY
            }
            ACTION_END_SESSION -> {
                app.voiceCoordinator.endSession("Session ended.")
                hideMicIndicatorEverywhere()
                NovaControlSurfaceUpdater.refreshAll(this)
                return START_STICKY
            }
            ACTION_LISTEN_NOW -> {
                app.voiceCoordinator.setMicMuted(false)
                if (!promoteToForeground("Listening for command...")) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                triggerSingleCommandCapture()
                return START_STICKY
            }
            else -> {
                app.voiceCoordinator.setMicMuted(false)
                if (!promoteToForeground("Starting Nova voice listener...")) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startWakeWordLoop()
                return START_STICKY
            }
        }
    }

    private fun isDeviceLockedOrOff(): Boolean {
        val interactive = powerManager?.isInteractive ?: true
        val locked = keyguardManager?.isDeviceLocked ?: false
        return !interactive || locked
    }

    private fun isCallInProgress(): Boolean {
        val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        val inCall = ContinuousSessionHelper.isCallAudioMode(mode)
        if (inCall != callActive) {
            callActive = inCall
            app.voiceCoordinator.setPausedForCall(inCall)
        }
        return inCall
    }

    private fun showMicIndicator(
        label: String,
        isActiveSession: Boolean,
        isPaused: Boolean = false,
        isMuted: Boolean = false,
        partialCaption: String = "",
        confirmPrompt: String? = null
    ) {
        // Inside Nova, the GPU-accelerated SiriWakeOverlay renders natively in Compose.
        if (app.voiceCoordinator.isAppInForeground) {
            hideMicIndicatorEverywhere()
            return
        }
        val onTapPill: () -> Unit = {
            app.voiceCoordinator.setMicMuted(false)
            app.voiceCoordinator.endSession("Session ended.")
            hideMicIndicatorEverywhere()
        }
        val onMuteTap: () -> Unit = {
            app.voiceCoordinator.toggleMicMuted()
            NovaControlSurfaceUpdater.refreshAll(this)
        }
        val onConfirm: () -> Unit = {
            serviceScope.launch { app.voiceCoordinator.confirmPending() }
        }
        val onCancel: () -> Unit = {
            app.voiceCoordinator.cancelPending()
        }
        val acc = NovaAccessibilityService.instance
        if (acc != null) {
            fallbackOverlay?.hideMicIndicator()
            acc.showMicIndicator(
                label = label,
                isActiveSession = isActiveSession,
                isPaused = isPaused,
                isMuted = isMuted,
                partialCaption = partialCaption,
                confirmPrompt = confirmPrompt,
                onPillTap = onTapPill,
                onMuteTap = onMuteTap,
                onConfirmTap = onConfirm,
                onCancelTap = onCancel
            )
        } else {
            fallbackOverlay?.showMicIndicator(
                label = label,
                isActiveSession = isActiveSession,
                isPaused = isPaused,
                isMuted = isMuted,
                partialCaption = partialCaption,
                confirmPrompt = confirmPrompt,
                onPillTap = onTapPill,
                onMuteTap = onMuteTap,
                onConfirmTap = onConfirm,
                onCancelTap = onCancel
            )
        }
    }

    private fun hideMicIndicatorEverywhere() {
        NovaAccessibilityService.instance?.hideMicIndicator()
        fallbackOverlay?.hideMicIndicator()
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
                // Pause listening completely during cellular or VoIP phone calls
                if (isCallInProgress()) {
                    app.voiceCoordinator.setPausedForCall(true)
                    hideMicIndicatorEverywhere()
                    delay(1000L)
                    continue
                }

                // Pause listening cleanly while in-app recorders (Voice Lock enrollment / test / compare) own the mic
                if (app.voiceCoordinator.isExternalMicBusy) {
                    hideMicIndicatorEverywhere()
                    delay(300L)
                    continue
                }

                // Pause AudioRecord cleanly when user mutes microphone via overlay, widget, tile, or notification
                if (app.voiceCoordinator.state.value.isMicMuted) {
                    app.voiceCoordinator.updateMicLevel(0f, force = true)
                    delay(250L)
                    continue
                }

                // Refresh screen lock state
                screenOffOrLocked = isDeviceLockedOrOff()

                val settings = app.preferences.current()
                val activeVoskVariant = when {
                    app.languagePackRepository.isVoskInstalled(settings.voskVariant) -> settings.voskVariant
                    else -> VoskVariant.entries.firstOrNull { app.languagePackRepository.isVoskInstalled(it) }
                }
                if (activeVoskVariant == null) {
                    app.voiceCoordinator.setServiceRunning(
                        true,
                        "Download wake pack below to enable \"${settings.wakeWord}\""
                    )
                    delay(1500L)
                    continue
                }

                app.voiceCoordinator.setServiceRunning(
                    true,
                    "Say \"${settings.wakeWord}\" (offline)"
                )
                hideMicIndicatorEverywhere()

                val ranOk = app.voskEngine.listenForWakeWord(
                    wakePhrase = settings.wakeWord,
                    variant = activeVoskVariant,
                    vadSensitivity = settings.vadSensitivity,
                    pauseTimeoutMs = settings.pauseTimeoutMs,
                    shouldPause = {
                        isCallInProgress() ||
                            app.voiceCoordinator.isExternalMicBusy ||
                            app.voiceCoordinator.state.value.isMicMuted
                    },
                    isForceOpenGate = { app.voiceCoordinator.isAppInForeground },
                    onAudioLevel = { app.voiceCoordinator.updateMicLevel(it) }
                ) { wakeAudio, tailOnlyAudio, inlineCommand ->
                    if (isCallInProgress() ||
                        app.voiceCoordinator.isExternalMicBusy ||
                        app.voiceCoordinator.state.value.isMicMuted
                    ) return@listenForWakeWord

                    val allowed = app.voiceCoordinator.verifyWakeWordSpeaker(wakeAudio)
                    if (!allowed) return@listenForWakeWord

                    if (inlineCommand.isNotBlank()) {
                        // Single-sentence trigger + command ("Nova, WhatsApp kholo"): NO beep delay!
                        // Re-transcribe trailing speech with active Whisper/Hinglish or IndicConformer for mixed-speech accuracy.
                        app.voiceCoordinator.updateStatus(VoiceEngineState.PROCESSING, "Processing \"$inlineCommand\"...")
                        showMicIndicator("Processing...", isActiveSession = true)
                        var finalInlineText = inlineCommand
                        var engineLabel = "Vosk Inline + Wake"
                        val activeLang = settings.activeSpeechLanguage
                        val hasMixedModel = app.languagePackRepository.pickBestInstalledMixedVariant(settings.mixedAsrVariant) != null
                        val promoteToMixed = activeLang == "en" && hasMixedModel &&
                            MultilingualScriptHelper.looksLikeIndicOrDakhniRoman(inlineCommand)
                        val reTranscribeLang = when {
                            promoteToMixed -> com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
                            activeLang != "en" -> activeLang
                            else -> null
                        }
                        if (reTranscribeLang != null && tailOnlyAudio.size >= 3200) {
                            app.sherpaEngine.setPreferredMixedVariant(settings.mixedAsrVariant)
                            val res = app.sherpaEngine.transcribeSamples(tailOnlyAudio, 16000, reTranscribeLang)
                            val better = res.getOrNull()?.trim().orEmpty()
                            if (better.isNotBlank() && !MultilingualScriptHelper.isLikelyBlankOrJunk(better)) {
                                val (_, stripped) = ContinuousSessionHelper.extractWakeAndCommand(better, settings.wakeWord)
                                finalInlineText = stripped.ifBlank { better }
                                engineLabel = if (reTranscribeLang == com.nova.aakif.data.model.MIXED_LANGUAGE_CODE) {
                                    "Whisper Inline + Wake"
                                } else {
                                    "IndicConformer Inline + Wake"
                                }
                            }
                        }
                        app.voiceCoordinator.processUtterance(
                            rawUtterance = finalInlineText,
                            languageCode = reTranscribeLang ?: activeLang,
                            engineUsed = engineLabel
                        )
                    } else {
                        // Bare wake phrase: pop overlay immediately, play soft chime, and capture the command
                        app.voiceCoordinator.updateStatus(VoiceEngineState.CAPTURING_COMMAND, "Listening...")
                        playWakeChime()
                        showMicIndicator("Listening", isActiveSession = true)
                        app.voiceCoordinator.captureAndHandleCommand(
                            fromWakeWord = true,
                            inContinuousSession = false
                        )
                    }

                    // Stay in continuous session if active (e.g. after opening an app or chat)
                    val curSettings = app.preferences.current()
                    if (curSettings.continuousSessionEnabled &&
                        !isCallInProgress() &&
                        !isDeviceLockedOrOff() &&
                        (app.voiceCoordinator.state.value.isSessionActive || inlineCommand.isBlank())
                    ) {
                        runContinuousSessionLoop()
                    }
                    hideMicIndicatorEverywhere()
                }
                if (ranOk) {
                    delay(350L)
                } else {
                    app.voiceCoordinator.setServiceRunning(
                        true,
                        "Microphone busy or wake model unavailable — retrying..."
                    )
                    delay(3000L)
                }
            }
        }
    }

    /**
     * Keeps listening inside other apps without requiring "Nova" until:
     * - User says "bas", "stop", or "band karo"
     * - Configured silence timeout elapses (default 30s) with no verified owner speech
     * - Screen locks / turns off
     * - A phone call starts
     *
     * Videos, songs, and other people are silently ignored by Voice Lock and do NOT reset the timer.
     */
    private suspend fun runContinuousSessionLoop() {
        val settings = app.preferences.current()
        val timeoutMs = settings.sessionTimeoutSeconds.coerceIn(10, 120) * 1000L
        val maxSessionDurationMs = 10 * 60_000L // Joyride-style 10-minute session safety limit
        val sessionStartMs = System.currentTimeMillis()
        var lastOwnerActivityMs = sessionStartMs
        app.voiceCoordinator.startSession(settings.sessionTimeoutSeconds)

        while (true) {
            if (isCallInProgress()) {
                app.voiceCoordinator.setPausedForCall(true)
                hideMicIndicatorEverywhere()
                return
            }
            if (isDeviceLockedOrOff()) {
                app.voiceCoordinator.endSession("Screen locked. Say \"${settings.wakeWord}\" after unlocking.")
                hideMicIndicatorEverywhere()
                return
            }
            if (!app.voiceCoordinator.state.value.isSessionActive) {
                hideMicIndicatorEverywhere()
                return
            }
            if (System.currentTimeMillis() - sessionStartMs >= maxSessionDurationMs) {
                app.voiceCoordinator.setMicMuted(false)
                app.voiceCoordinator.endSession("Reached 10-minute session limit. Say \"${settings.wakeWord}\" anytime.")
                hideMicIndicatorEverywhere()
                return
            }
            if (app.voiceCoordinator.state.value.isMicMuted) {
                // Keep session alive while manually muted without burning silence countdown
                lastOwnerActivityMs = System.currentTimeMillis()
                delay(250L)
                continue
            }

            val elapsed = System.currentTimeMillis() - lastOwnerActivityMs
            val remainingSec = ((timeoutMs - elapsed + 999L) / 1000L).toInt().coerceAtLeast(0)
            if (elapsed >= timeoutMs) {
                app.voiceCoordinator.endSession("Session timed out. Say \"${settings.wakeWord}\" anytime.")
                hideMicIndicatorEverywhere()
                return
            }

            app.voiceCoordinator.updateSessionCountdown(remainingSec)

            val ownerSpokeCommand = app.voiceCoordinator.captureAndHandleCommand(
                fromWakeWord = false,
                inContinuousSession = true
            )
            if (ownerSpokeCommand && app.voiceCoordinator.state.value.isSessionActive) {
                lastOwnerActivityMs = System.currentTimeMillis()
                val freshSettings = app.preferences.current()
                app.voiceCoordinator.updateSessionCountdown(freshSettings.sessionTimeoutSeconds)
            } else {
                delay(150L)
            }
        }
    }

    private fun triggerSingleCommandCapture() {
        if (singleCaptureJob?.isActive == true) return
        singleCaptureJob = serviceScope.launch {
            wakeWordJob?.cancel()
            if (isCallInProgress()) {
                app.voiceCoordinator.setPausedForCall(true)
                startWakeWordLoop()
                return@launch
            }
            playWakeChime()
            showMicIndicator("Listening", isActiveSession = true)
            app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = false)
            if (app.preferences.current().continuousSessionEnabled &&
                app.voiceCoordinator.state.value.isSessionActive &&
                !isCallInProgress() &&
                !isDeviceLockedOrOff()
            ) {
                runContinuousSessionLoop()
            }
            hideMicIndicatorEverywhere()
            startWakeWordLoop()
        }
    }

    private fun observeCoordinatorForNotification() {
        serviceScope.launch {
            app.voiceCoordinator.state.collectLatest { st ->
                if (st.isServiceRunning != lastControlRunning ||
                    st.isSessionActive != lastControlSession ||
                    st.isMicMuted != lastControlMuted
                ) {
                    lastControlRunning = st.isServiceRunning
                    lastControlSession = st.isSessionActive
                    lastControlMuted = st.isMicMuted
                    NovaControlSurfaceUpdater.refreshAll(this@NovaVoiceService)
                }

                if (st.isServiceRunning) {
                    val now = System.currentTimeMillis()
                    val stateChanged = st.isSessionActive != lastNotifSession || st.isMicMuted != lastNotifMuted
                    val textChanged = st.statusDetail != lastNotifText || stateChanged
                    if (textChanged && (now - lastNotifMs >= 350L || stateChanged)) {
                        lastNotifText = st.statusDetail
                        lastNotifSession = st.isSessionActive
                        lastNotifMuted = st.isMicMuted
                        lastNotifMs = now
                        val nm = getSystemService(android.app.NotificationManager::class.java)
                        runCatching {
                            nm?.notify(
                                NOTIFICATION_ID,
                                buildNotification(st.statusDetail, st.isSessionActive, st.isMicMuted)
                            )
                        }
                    }

                    // Keep the interactive floating pill synced with live captions, Mute, and Confirm/Cancel buttons
                    if (st.isSessionActive || st.isMicMuted || st.pendingConfirmation != null || st.partialTranscript.isNotBlank()) {
                        val label = when {
                            st.isPausedForCall -> "Paused"
                            st.isMicMuted -> "Muted"
                            st.isSessionActive && st.sessionSecondsRemaining > 0 -> "Listening • ${st.sessionSecondsRemaining}s"
                            else -> "Listening"
                        }
                        showMicIndicator(
                            label = label,
                            isActiveSession = st.isSessionActive,
                            isPaused = st.isPausedForCall,
                            isMuted = st.isMicMuted,
                            partialCaption = st.partialTranscript,
                            confirmPrompt = st.pendingConfirmation?.summary
                        )
                    } else {
                        hideMicIndicatorEverywhere()
                    }
                } else {
                    hideMicIndicatorEverywhere()
                }
            }
        }
    }

    private fun buildNotification(
        statusText: String,
        isSessionActive: Boolean = false,
        isMicMuted: Boolean = false
    ): Notification {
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

        val muteIntent = PendingIntent.getService(
            this,
            104,
            Intent(this, NovaVoiceService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            isMicMuted -> "Nova • Muted"
            isSessionActive -> "Nova • Active Session"
            else -> getString(R.string.app_name)
        }

        val builder = NotificationCompat.Builder(this, NovaApplication.CHANNEL_LISTENING)
            .setSmallIcon(R.drawable.ic_qs_nova)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_btn_speak_now, "Listen", listenNowIntent)
            .addAction(
                if (isMicMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                if (isMicMuted) "Unmute" else "Mute",
                muteIntent
            )

        if (isSessionActive) {
            val endSessionIntent = PendingIntent.getService(
                this,
                103,
                Intent(this, NovaVoiceService::class.java).apply { action = ACTION_END_SESSION },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "End", endSessionIntent)
        }
        builder.addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
        return builder.build()
    }

    private fun playWakeChime() {
        serviceScope.launch {
            val prefs = app.preferences.current()
            NovaHaptics.play(this@NovaVoiceService, NovaHapticCue.WAKE, prefs.hapticFeedbackEnabled)
            if (!prefs.audioChimesEnabled) return@launch
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 38)
                tg.startTone(ToneGenerator.TONE_PROP_BEEP, 70)
                delay(140L)
                runCatching { tg.release() }
            }
        }
    }

    private fun stopServiceCleanly() {
        wakeWordJob?.cancel()
        singleCaptureJob?.cancel()
        hideMicIndicatorEverywhere()
        app.voiceCoordinator.endSession("Listening stopped")
        app.voiceCoordinator.setServiceRunning(false, "Listening stopped")
        NovaControlSurfaceUpdater.refreshAll(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        wakeWordJob?.cancel()
        singleCaptureJob?.cancel()
        hideMicIndicatorEverywhere()
        fallbackOverlay?.destroy()
        fallbackOverlay = null
        runCatching { unregisterReceiver(screenReceiver) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (modeChangedListener as? AudioManager.OnModeChangedListener)?.let {
                runCatching { audioManager?.removeOnModeChangedListener(it) }
            }
        }
        app.voiceCoordinator.endSession("Listening stopped")
        app.voiceCoordinator.setServiceRunning(false)
        NovaControlSurfaceUpdater.refreshAll(this)
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.nova.aakif.action.START"
        const val ACTION_STOP = "com.nova.aakif.action.STOP"
        const val ACTION_LISTEN_NOW = "com.nova.aakif.action.LISTEN_NOW"
        const val ACTION_END_SESSION = "com.nova.aakif.action.END_SESSION"
        const val ACTION_TOGGLE_MUTE = "com.nova.aakif.action.TOGGLE_MUTE"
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

        fun toggleMute(context: Context) {
            val intent = Intent(context, NovaVoiceService::class.java).apply {
                action = ACTION_TOGGLE_MUTE
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NovaVoiceService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
