package com.nova.aakif

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.nova.aakif.actions.DeviceActionExecutor
import com.nova.aakif.data.local.NovaDatabase
import com.nova.aakif.data.local.NovaPreferences
import com.nova.aakif.data.repository.CommandConfigRepository
import com.nova.aakif.data.repository.HistoryRepository
import com.nova.aakif.data.repository.LanguagePackRepository
import com.nova.aakif.voice.AndroidSpeechRecognizerBridge
import com.nova.aakif.voice.NovaTtsManager
import com.nova.aakif.voice.NovaVoiceCoordinator
import com.nova.aakif.voice.SherpaIndicAsrEngine
import com.nova.aakif.voice.VoskWakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NovaApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val preferences by lazy { NovaPreferences(this) }
    val database by lazy { NovaDatabase.getInstance(this) }
    val historyRepository by lazy { HistoryRepository(database.commandHistoryDao()) }
    val commandConfigRepository by lazy { CommandConfigRepository(this) }
    val languagePackRepository by lazy { LanguagePackRepository(this) }
    val voskEngine by lazy { VoskWakeWordEngine(languagePackRepository) }
    val sherpaEngine by lazy { SherpaIndicAsrEngine(languagePackRepository) }
    val androidSpeechBridge by lazy { AndroidSpeechRecognizerBridge(this) }
    val ttsManager by lazy { NovaTtsManager(this) }
    val actionExecutor by lazy { DeviceActionExecutor(this, preferences) }
    val voiceCoordinator by lazy {
        NovaVoiceCoordinator(
            context = this,
            preferences = preferences,
            commandConfigRepository = commandConfigRepository,
            languagePackRepository = languagePackRepository,
            historyRepository = historyRepository,
            voskEngine = voskEngine,
            sherpaEngine = sherpaEngine,
            androidSpeechBridge = androidSpeechBridge,
            ttsManager = ttsManager,
            actionExecutor = actionExecutor
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        appScope.launch {
            commandConfigRepository.ensureSeededAndLoadAll()
            languagePackRepository.refreshAllStatuses()
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        voskEngine.release()
        sherpaEngine.release()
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
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notif_channel_boot_desc)
            }
            nm.createNotificationChannel(listeningChannel)
            nm.createNotificationChannel(bootChannel)
        }
    }

    companion object {
        const val CHANNEL_LISTENING = "nova_listening"
        const val CHANNEL_BOOT_PROMPT = "nova_boot_prompt"
    }
}
