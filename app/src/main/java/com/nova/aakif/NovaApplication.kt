package com.nova.aakif

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import android.os.Build
import com.nova.aakif.actions.DeviceActionExecutor
import com.nova.aakif.actions.SystemSettingsController
import com.nova.aakif.data.local.NovaDatabase
import com.nova.aakif.data.local.NovaPreferences
import com.nova.aakif.data.local.UserDictionaryStore
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.repository.CommandConfigRepository
import com.nova.aakif.data.repository.HistoryRepository
import com.nova.aakif.data.repository.LanguagePackRepository
import com.nova.aakif.update.UpdateCheckWorker
import com.nova.aakif.update.UpdateManager
import com.nova.aakif.voice.AndroidSpeechRecognizerBridge
import com.nova.aakif.voice.NovaTtsManager
import com.nova.aakif.voice.NovaVoiceCoordinator
import com.nova.aakif.voice.OnDeviceGemmaEngine
import com.nova.aakif.voice.SherpaIndicAsrEngine
import com.nova.aakif.voice.SileroVadEngine
import com.nova.aakif.voice.SpeakerVerificationEngine
import com.nova.aakif.voice.VoskWakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NovaApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferences by lazy { NovaPreferences(this) }
    val userDictionaryStore by lazy { UserDictionaryStore(this) }
    val localToolsStore by lazy { com.nova.aakif.data.local.NovaLocalToolsStore(this) }
    val database by lazy { NovaDatabase.getInstance(this) }
    val historyRepository by lazy { HistoryRepository(database.commandHistoryDao()) }
    val commandConfigRepository by lazy { CommandConfigRepository(this) }
    val languagePackRepository by lazy { LanguagePackRepository(this) }
    val sileroVadEngine by lazy { SileroVadEngine(languagePackRepository) }
    val voskEngine by lazy { VoskWakeWordEngine(languagePackRepository, sileroVadEngine) }
    val sherpaEngine by lazy { SherpaIndicAsrEngine(languagePackRepository, sileroVadEngine) }
    val speakerEngine by lazy { SpeakerVerificationEngine(this, languagePackRepository) }
    val gemmaEngine by lazy { OnDeviceGemmaEngine(this) }
    val updateManager by lazy { UpdateManager(this, preferences) }
    val androidSpeechBridge by lazy { AndroidSpeechRecognizerBridge(this) }
    val ttsManager by lazy { NovaTtsManager(this) }
    val systemSettingsController by lazy { SystemSettingsController(this) }
    val actionExecutor by lazy {
        DeviceActionExecutor(this, preferences, systemSettingsController, userDictionaryStore, localToolsStore)
    }
    val voiceCoordinator by lazy {
        NovaVoiceCoordinator(
            context = this,
            preferences = preferences,
            commandConfigRepository = commandConfigRepository,
            languagePackRepository = languagePackRepository,
            historyRepository = historyRepository,
            voskEngine = voskEngine,
            sherpaEngine = sherpaEngine,
            speakerEngine = speakerEngine,
            androidSpeechBridge = androidSpeechBridge,
            ttsManager = ttsManager,
            actionExecutor = actionExecutor,
            userDictionaryStore = userDictionaryStore,
            gemmaEngine = gemmaEngine,
            localToolsStore = localToolsStore
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        appScope.launch {
            commandConfigRepository.ensureSeededAndLoadAll()
            languagePackRepository.refreshAllStatuses()
            val s = preferences.current()
            UpdateCheckWorker.scheduleDaily(this@NovaApplication, s.autoUpdateEnabled)
            // Models load lazily on first wake-service start or voice capture to avoid startup lag & RAM spikes.
        }
    }

    suspend fun preloadActiveModels() {
        val s = preferences.current()
        runCatching { sileroVadEngine.prepare(s.vadSensitivity, s.pauseTimeoutMs) }
        if (s.voiceLockEnabled || speakerEngine.isProfileEnrolled()) {
            runCatching { speakerEngine.preload(s.speakerModelVariant) }
        }
        if (languagePackRepository.isVoskInstalled(s.voskVariant)) {
            runCatching { voskEngine.preload(s.voskVariant) }
        }
        sherpaEngine.setPreferredMixedVariant(s.mixedAsrVariant)
        if (s.activeSpeechLanguage == MIXED_LANGUAGE_CODE) {
            runCatching { sherpaEngine.preload(MIXED_LANGUAGE_CODE) }
        } else if (s.activeSpeechLanguage != "en" &&
            languagePackRepository.getSherpaModelPaths(s.activeSpeechLanguage) != null
        ) {
            runCatching { sherpaEngine.preload(s.activeSpeechLanguage) }
        } else {
            sherpaEngine.unloadIfNot(s.activeSpeechLanguage)
        }
    }

    fun unloadUnusedModels() {
        appScope.launch {
            val s = preferences.current()
            sherpaEngine.unloadIfNot(s.activeSpeechLanguage)
            if (!s.voiceLockEnabled) {
                speakerEngine.release()
            }
            if (!voiceCoordinator.state.value.isServiceRunning) {
                voskEngine.release()
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            gemmaEngine.release()
            unloadUnusedModels()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        gemmaEngine.release()
        unloadUnusedModels()
    }

    override fun onTerminate() {
        super.onTerminate()
        voskEngine.release()
        sherpaEngine.release()
        speakerEngine.release()
        sileroVadEngine.release()
        gemmaEngine.release()
        ttsManager.shutdown()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val listeningChannel = NotificationChannel(
                CHANNEL_LISTENING,
                getString(R.string.notif_channel_listening),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_listening_desc)
                setShowBadge(false)
            }
            val bootChannel = NotificationChannel(
                CHANNEL_BOOT_PROMPT,
                getString(R.string.notif_channel_boot),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_boot_desc)
                enableVibration(true)
            }
            nm.createNotificationChannel(listeningChannel)
            nm.createNotificationChannel(bootChannel)
        }
    }

    companion object {
        const val CHANNEL_LISTENING = "nova_listening"
        const val CHANNEL_BOOT_PROMPT = "nova_boot_prompt_high"
    }
}
