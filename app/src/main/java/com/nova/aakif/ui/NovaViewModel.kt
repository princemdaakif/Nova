package com.nova.aakif.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nova.aakif.NovaApplication
import com.nova.aakif.accessibility.NovaAccessibilityService
import com.nova.aakif.data.local.CommandHistoryEntity
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.local.ThemeMode
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.voice.NovaVoiceService
import com.nova.aakif.voice.TtsStatus
import com.nova.aakif.voice.VoiceEngineState
import com.nova.aakif.voice.VoiceUiRuntimeState
import com.nova.aakif.voice.WakeWordVocabResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NovaViewModel(application: Application) : AndroidViewModel(application) {

    private val app: NovaApplication
        get() = getApplication()

    val settings: StateFlow<NovaSettings> = app.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, NovaSettings())

    val voiceState: StateFlow<VoiceUiRuntimeState> = app.voiceCoordinator.state

    val packStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.packStatuses

    val voskStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.voskStatuses

    val history: StateFlow<List<CommandHistoryEntity>> = app.historyRepository.recentHistory
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val ttsStatus: StateFlow<TtsStatus> = app.ttsManager.status

    val isAccessibilityConnected: StateFlow<Boolean> = NovaAccessibilityService.isConnected

    private val _permissions = MutableStateFlow(PermissionsHelper.collectStates(app))
    val permissions: StateFlow<List<PermissionItemState>> = _permissions.asStateFlow()

    private val _freeStorageBytes = MutableStateFlow(app.languagePackRepository.availableInternalBytes())
    val freeStorageBytes: StateFlow<Long> = _freeStorageBytes.asStateFlow()

    private val _wakeVocabResult = MutableStateFlow(
        WakeWordVocabResult(modelInstalled = false, allWordsInVocabulary = true, missingWords = emptyList())
    )
    val wakeVocabResult: StateFlow<WakeWordVocabResult> = _wakeVocabResult.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    init {
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            _permissions.value = PermissionsHelper.collectStates(app)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            withContext(Dispatchers.IO) {
                app.languagePackRepository.refreshAllStatuses()
            }
            val current = settings.value
            checkWakeWordVocabulary(current.wakeWord, current.voskVariant)
        }
    }

    fun checkWakeWordVocabulary(phrase: String, variant: VoskVariant = settings.value.voskVariant) {
        viewModelScope.launch(Dispatchers.IO) {
            _wakeVocabResult.value = app.voskEngine.checkWakeWordVocabulary(phrase, variant)
        }
    }

    fun onMicTapped() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            app.voiceCoordinator.updateStatus(
                VoiceEngineState.ERROR,
                "Microphone permission needed. Enable it in Setup."
            )
            _uiMessage.value = "Grant Microphone permission in Setup to listen."
            return
        }
        viewModelScope.launch {
            app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = false)
        }
    }

    fun toggleWakeService() {
        if (voiceState.value.isServiceRunning) {
            NovaVoiceService.stop(app)
        } else {
            if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                _uiMessage.value = "Grant Microphone permission in Setup before starting wake listening."
                return
            }
            runCatching { NovaVoiceService.start(app) }
                .onFailure { _uiMessage.value = "Could not start background listening: ${it.message}" }
        }
    }

    fun runTypedCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            app.voiceCoordinator.processUtterance(
                rawUtterance = trimmed,
                languageCode = settings.value.activeSpeechLanguage,
                engineUsed = "Typed Input"
            )
        }
    }

    fun confirmPending() {
        viewModelScope.launch { app.voiceCoordinator.confirmPending() }
    }

    fun cancelPending() {
        app.voiceCoordinator.cancelPending()
    }

    fun pickDisambiguation(oneBasedIndex: Int) {
        viewModelScope.launch { app.voiceCoordinator.pickDisambiguation(oneBasedIndex) }
    }

    fun downloadSherpaPack(code: String) {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadSherpaPack(code)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            res.onFailure { err ->
                _uiMessage.value = err.message ?: "Download failed"
            }
        }
    }

    fun verifySherpaPack(code: String) {
        viewModelScope.launch {
            val ok = app.languagePackRepository.verifySherpaPack(code)
            _uiMessage.value = if (ok) "Model verified successfully." else "Model verification failed."
        }
    }

    fun deleteSherpaPack(code: String) {
        viewModelScope.launch {
            app.languagePackRepository.deleteSherpaPack(code)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            if (settings.value.activeSpeechLanguage == code && code != "en") {
                app.preferences.setActiveSpeechLanguage("en")
            }
        }
    }

    fun downloadVoskPack(variant: VoskVariant) {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadVoskPack(variant)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            checkWakeWordVocabulary(settings.value.wakeWord, variant)
            res.onFailure { err ->
                _uiMessage.value = err.message ?: "Vosk download failed"
            }
        }
    }

    fun deleteVoskPack(variant: VoskVariant) {
        viewModelScope.launch {
            app.languagePackRepository.deleteVoskPack(variant)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            checkWakeWordVocabulary(settings.value.wakeWord, variant)
        }
    }

    fun cancelDownload(key: String) {
        app.languagePackRepository.cancelDownload(key)
    }

    fun setVoskVariant(variant: VoskVariant) {
        viewModelScope.launch {
            app.preferences.setVoskVariant(variant)
            checkWakeWordVocabulary(settings.value.wakeWord, variant)
        }
    }

    fun setActiveSpeechLanguage(code: String) {
        viewModelScope.launch { app.preferences.setActiveSpeechLanguage(code) }
    }

    fun setUiLanguage(code: String) {
        viewModelScope.launch { app.preferences.setUiLanguage(code) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { app.preferences.setThemeMode(mode) }
    }

    fun setSpeakResponses(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setSpeakResponses(enabled) }
    }

    fun setStartOnBoot(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setStartOnBoot(enabled) }
    }

    fun saveWakeWord(phrase: String) {
        viewModelScope.launch {
            app.preferences.setWakeWord(phrase)
            checkWakeWordVocabulary(phrase, settings.value.voskVariant)
            _uiMessage.value = "Wake phrase saved."
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { app.preferences.setOnboardingCompleted(true) }
    }

    fun openTtsInstaller() {
        runCatching { app.startActivity(app.ttsManager.openInstallTtsVoiceIntent()) }
            .onFailure { _uiMessage.value = "Open Android Settings -> Text-to-Speech to install voices." }
    }

    fun dismissMissingTts() {
        app.ttsManager.dismissMissingVoicePrompt()
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { app.historyRepository.delete(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { app.historyRepository.clearAll() }
    }

    suspend fun loadCommandJson(languageCode: String): String =
        app.commandConfigRepository.readRawJson(languageCode)

    fun getEditableJsonPath(languageCode: String): String =
        app.commandConfigRepository.getEditableFilePath(languageCode)

    suspend fun saveCommandJson(languageCode: String, rawJson: String): Result<CommandConfig> =
        app.commandConfigRepository.saveRawJson(languageCode, rawJson)

    suspend fun resetCommandJson(languageCode: String): Result<CommandConfig> =
        app.commandConfigRepository.resetToDefault(languageCode)

    fun clearMessage() {
        _uiMessage.value = null
    }
}
