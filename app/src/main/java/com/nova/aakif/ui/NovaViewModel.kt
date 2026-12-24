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
import com.nova.aakif.data.local.NovaLocalToolsData
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.local.ThemeMode
import com.nova.aakif.data.local.UserDictionaryData
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.model.MixedAsrModelVariant
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.repository.BundleDownloadState
import com.nova.aakif.data.repository.NetworkKind
import com.nova.aakif.update.UpdateCheckWorker
import com.nova.aakif.update.UpdateUiState
import com.nova.aakif.voice.MixedLanguagePlanner
import com.nova.aakif.voice.ModelComparisonResult
import com.nova.aakif.voice.MultilingualScriptHelper
import com.nova.aakif.voice.NovaVoiceService
import com.nova.aakif.voice.PlannerContext
import com.nova.aakif.voice.TtsStatus
import com.nova.aakif.voice.UtteranceCleaner
import com.nova.aakif.voice.VoiceEngineState
import com.nova.aakif.voice.VoiceMatchResult
import com.nova.aakif.voice.VoiceProfileSummary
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

data class CommandPreviewResult(
    val rawText: String,
    val cleanedText: String,
    val primaryScript: String,
    val isCodeSwitched: Boolean,
    val ttsLocaleTag: String,
    val plannedSteps: List<String>
)

class NovaViewModel(application: Application) : AndroidViewModel(application) {

    private val app: NovaApplication
        get() = getApplication()

    val settings: StateFlow<NovaSettings> = app.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, NovaSettings())

    val voiceState: StateFlow<VoiceUiRuntimeState> = app.voiceCoordinator.state

    val micLevel: StateFlow<Float> = app.voiceCoordinator.micLevel

    val packStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.packStatuses

    val voskStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.voskStatuses

    val speakerStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.speakerStatuses

    val mixedStatuses: StateFlow<Map<String, PackStatus>> = app.languagePackRepository.mixedStatuses

    val vadStatus: StateFlow<PackStatus> = app.languagePackRepository.vadStatus

    val bundleState: StateFlow<BundleDownloadState> = app.languagePackRepository.bundleState

    val voiceProfileSummary: StateFlow<VoiceProfileSummary> = app.speakerEngine.profileSummary

    val dictionary: StateFlow<UserDictionaryData> = app.userDictionaryStore.data

    val toolsData: StateFlow<NovaLocalToolsData> = app.localToolsStore.data

    val updateState: StateFlow<UpdateUiState> = app.updateManager.state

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

    private val _recordingLevel = MutableStateFlow(0f)
    val recordingLevel: StateFlow<Float> = _recordingLevel.asStateFlow()

    private val _isRecordingClip = MutableStateFlow(false)
    val isRecordingClip: StateFlow<Boolean> = _isRecordingClip.asStateFlow()

    private val _lastVoiceTestResult = MutableStateFlow<VoiceMatchResult?>(null)
    val lastVoiceTestResult: StateFlow<VoiceMatchResult?> = _lastVoiceTestResult.asStateFlow()

    private val _loadedRamSummary = MutableStateFlow("")
    val loadedRamSummary: StateFlow<String> = _loadedRamSummary.asStateFlow()

    private val _comparisonResults = MutableStateFlow<List<ModelComparisonResult>>(emptyList())
    val comparisonResults: StateFlow<List<ModelComparisonResult>> = _comparisonResults.asStateFlow()

    private val _isComparingModels = MutableStateFlow(false)
    val isComparingModels: StateFlow<Boolean> = _isComparingModels.asStateFlow()

    private val _commandPreview = MutableStateFlow<CommandPreviewResult?>(null)
    val commandPreview: StateFlow<CommandPreviewResult?> = _commandPreview.asStateFlow()

    private var lastDiskRefreshMs: Long = 0L
    private var userManuallyStoppedWake: Boolean = false

    init {
        refreshEnvironment(forceDiskScan = true)
    }

    fun refreshEnvironment(forceDiskScan: Boolean = false) {
        viewModelScope.launch {
            _permissions.value = PermissionsHelper.collectStates(app)
            val now = System.currentTimeMillis()
            if (forceDiskScan || (now - lastDiskRefreshMs) > 5_000L) {
                lastDiskRefreshMs = now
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
        if (voiceState.value.isServiceRunning) {
            // Route through the running foreground service so two AudioRecords never fight for the mic.
            runCatching { NovaVoiceService.listenNow(app) }
                .onFailure {
                    viewModelScope.launch {
                        app.voiceCoordinator.withExternalMic {
                            app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = false)
                        }
                    }
                }
        } else {
            viewModelScope.launch {
                app.voiceCoordinator.captureAndHandleCommand(fromWakeWord = false)
            }
        }
    }

    fun toggleWakeService() {
        if (voiceState.value.isServiceRunning) {
            userManuallyStoppedWake = true
            NovaVoiceService.stop(app)
        } else {
            userManuallyStoppedWake = false
            ensureWakeServiceStarted(showMissingMicError = true, ignoreManualStop = true)
        }
    }

    /**
     * Starts the offline wake-word foreground service if Microphone permission is granted
     * and it is not already running. Never toggles an active listener OFF.
     */
    fun ensureWakeServiceStarted(showMissingMicError: Boolean = false, ignoreManualStop: Boolean = false) {
        if (voiceState.value.isServiceRunning) return
        if (!ignoreManualStop && (userManuallyStoppedWake || !settings.value.startOnBoot)) return
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (showMissingMicError) {
                _uiMessage.value = "Grant Microphone permission in Setup before starting wake listening."
            }
            return
        }
        runCatching { NovaVoiceService.start(app) }
            .onFailure {
                if (showMissingMicError) {
                    _uiMessage.value = "Could not start background listening: ${it.message}"
                }
            }
    }

    fun runTypedCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isEmpty()) return
        _commandPreview.value = null
        viewModelScope.launch {
            app.voiceCoordinator.processUtterance(
                rawUtterance = trimmed,
                languageCode = settings.value.activeSpeechLanguage,
                engineUsed = "Typed Input"
            )
        }
    }

    /**
     * Dry-runs the real offline multilingual pipeline (script detection, cleanup,
     * user dictionary, and rule-based multi-step planner) without executing any device action.
     */
    fun previewCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isEmpty()) {
            _commandPreview.value = null
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val s = settings.value
            val scriptProfile = MultilingualScriptHelper.detectScript(trimmed)
            val enCfg = app.commandConfigRepository.getConfig("en")
            val hiCfg = app.commandConfigRepository.getConfig("hi")
            val urCfg = app.commandConfigRepository.getConfig("ur")
            val mergedCfg = CommandConfig.merge(
                languageCode = MIXED_LANGUAGE_CODE,
                languageName = "Mixed (EN/HI/UR/Dakhni)",
                nativeName = "Mixed",
                configs = listOf(enCfg, hiCfg, urCfg)
            )
            val cleaned = UtteranceCleaner.clean(trimmed, mergedCfg)
            val dict = app.userDictionaryStore.snapshot()
            val runtime = voiceState.value
            val steps = MixedLanguagePlanner.plan(
                rawUtterance = cleaned.ifBlank { trimmed },
                dictionary = dict,
                context = PlannerContext(
                    lastAppName = s.lastAppName,
                    lastContactName = s.lastContactName,
                    lastDraftedText = runtime.lastDraftedText,
                    wakePhrase = s.wakeWord
                ),
                activeConfig = mergedCfg,
                englishConfig = enCfg
            )
            val stepLabels = steps.mapIndexed { idx, step ->
                "${idx + 1}. ${step.description.replaceFirstChar { it.uppercase() }} → ${step.intent::class.simpleName}"
            }
            _commandPreview.value = CommandPreviewResult(
                rawText = trimmed,
                cleanedText = cleaned.ifBlank { trimmed },
                primaryScript = scriptProfile.primaryScript.name,
                isCodeSwitched = scriptProfile.isCodeSwitched,
                ttsLocaleTag = scriptProfile.preferredTtsLocaleTag,
                plannedSteps = stepLabels
            )
        }
    }

    fun clearCommandPreview() {
        _commandPreview.value = null
    }

    fun confirmPending() {
        viewModelScope.launch { app.voiceCoordinator.confirmPending() }
    }

    fun cancelPending() {
        app.voiceCoordinator.cancelPending()
    }

    fun endActiveSession() {
        app.voiceCoordinator.endSession("Say \"${settings.value.wakeWord}\" anytime.")
    }

    fun toggleMicMute() {
        app.voiceCoordinator.toggleMicMuted()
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
            res.onSuccess {
                app.preferences.setVoskVariant(variant)
                userManuallyStoppedWake = false
                ensureWakeServiceStarted(showMissingMicError = false, ignoreManualStop = true)
                _uiMessage.value = "Wake pack ready! Say \"${settings.value.wakeWord}\" anytime."
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _uiMessage.value = err.message ?: "Vosk download failed"
                }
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

    fun checkNetworkKind(): NetworkKind = app.languagePackRepository.checkNetworkKind()

    fun downloadRecommendedMixedBundle() {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadRecommendedMixedBundle()
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            checkWakeWordVocabulary(settings.value.wakeWord, VoskVariant.EN_IN)
            res.onSuccess {
                app.preferences.setVoskVariant(VoskVariant.EN_IN)
                app.preferences.setSpeakerModelVariant(SpeakerModelVariant.WESPEAKER_RESNET34)
                app.preferences.setMixedAsrVariant(MixedAsrModelVariant.HINGLISH_SWIFT)
                app.sherpaEngine.setPreferredMixedVariant(MixedAsrModelVariant.HINGLISH_SWIFT)
                app.preferences.setActiveSpeechLanguage(MIXED_LANGUAGE_CODE)
                _uiMessage.value = "Recommended Mixed bundle installed and activated!"
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _uiMessage.value = err.message ?: "Bundle download failed."
                }
            }
        }
    }

    fun cancelRecommendedBundle() {
        app.languagePackRepository.cancelRecommendedBundle()
    }

    fun setVoskVariant(variant: VoskVariant) {
        viewModelScope.launch {
            app.preferences.setVoskVariant(variant)
            checkWakeWordVocabulary(settings.value.wakeWord, variant)
        }
    }

    fun setActiveSpeechLanguage(code: String) {
        viewModelScope.launch {
            app.preferences.setActiveSpeechLanguage(code)
            app.sherpaEngine.unloadIfNot(code)
            if (code != "en") {
                app.sherpaEngine.preload(code)
            }
            refreshRamSummary()
        }
    }

    fun refreshRamSummary() {
        val parts = mutableListOf<String>()
        app.sherpaEngine.currentLoadedLanguage()?.let { parts.add("Sherpa: ${it.uppercase()}") }
        if (app.voskEngine.isModelLoaded()) parts.add("Vosk: Loaded")
        _loadedRamSummary.value = if (parts.isEmpty()) "No heavy models in RAM" else parts.joinToString(" • ")
    }

    fun preloadModelsNow() {
        viewModelScope.launch(Dispatchers.IO) {
            app.preloadActiveModels()
            refreshRamSummary()
            _uiMessage.value = "Active models preloaded."
        }
    }

    fun unloadUnusedModelsNow() {
        app.unloadUnusedModels()
        viewModelScope.launch {
            kotlinx.coroutines.delay(250L)
            refreshRamSummary()
            _uiMessage.value = "Unused language packs unloaded from RAM."
        }
    }

    fun downloadSpeakerModel(variant: SpeakerModelVariant) {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadSpeakerModel(variant)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            res.onFailure { _uiMessage.value = it.message ?: "Speaker model download failed." }
        }
    }

    fun deleteSpeakerModel(variant: SpeakerModelVariant) {
        viewModelScope.launch {
            app.languagePackRepository.deleteSpeakerModel(variant)
            app.speakerEngine.release()
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
        }
    }

    fun downloadSileroVad() {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadSileroVad()
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            res.onFailure { _uiMessage.value = it.message ?: "Silero VAD download failed." }
        }
    }

    fun deleteSileroVad() {
        viewModelScope.launch {
            app.languagePackRepository.deleteSileroVad()
            app.sileroVadEngine.release()
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
        }
    }

    fun setSpeakerModelVariant(variant: SpeakerModelVariant) {
        viewModelScope.launch { app.preferences.setSpeakerModelVariant(variant) }
    }

    fun setVoiceLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setVoiceLockEnabled(enabled)
            if (enabled) {
                withContext(Dispatchers.IO) {
                    app.speakerEngine.preload(settings.value.speakerModelVariant)
                }
                userManuallyStoppedWake = false
                ensureWakeServiceStarted(showMissingMicError = false, ignoreManualStop = true)
            }
            _uiMessage.value = if (enabled) "Voice Lock enabled." else "Voice Lock disabled."
        }
    }

    fun setVoiceLockStrictness(strictness: Float) {
        viewModelScope.launch { app.preferences.setVoiceLockStrictness(strictness) }
    }

    fun setVadSensitivity(sensitivity: Float) {
        viewModelScope.launch { app.preferences.setVadSensitivity(sensitivity) }
    }

    fun setPauseTimeoutMs(timeoutMs: Long) {
        viewModelScope.launch { app.preferences.setPauseTimeoutMs(timeoutMs) }
    }

    suspend fun recordEnrollmentEmbedding(): Result<FloatArray> {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.failure(IllegalStateException("Microphone permission required."))
        }
        _isRecordingClip.value = true
        return try {
            app.voiceCoordinator.withExternalMic {
                val clipRes = app.speakerEngine.recordClip(maxDurationMs = 4500L) { level ->
                    _recordingLevel.value = level
                }
                val samples = clipRes.getOrElse { return@withExternalMic Result.failure(it) }
                app.speakerEngine.extractEmbedding(samples, 16000, settings.value.speakerModelVariant)
            }
        } finally {
            _isRecordingClip.value = false
            _recordingLevel.value = 0f
        }
    }

    fun saveVoiceProfile(
        enrolledLanguages: List<String>,
        quietEmbeddings: List<FloatArray>,
        noisyEmbeddings: List<FloatArray>,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val s = settings.value
            val res = app.speakerEngine.saveEnrolledProfile(
                triggerWord = s.wakeWord,
                variant = s.speakerModelVariant,
                enrolledLanguages = enrolledLanguages,
                quietEmbeddings = quietEmbeddings,
                noisyEmbeddings = noisyEmbeddings
            )
            res.onSuccess {
                app.preferences.setVoiceProfileNeedsReenroll(false)
                app.preferences.setVoiceLockEnabled(true)
                userManuallyStoppedWake = false
                ensureWakeServiceStarted(showMissingMicError = false, ignoreManualStop = true)
                onDone(true, "Voice profile saved & wake listening started!")
            }.onFailure {
                onDone(false, it.message ?: "Could not save voice profile.")
            }
        }
    }

    fun testMyVoice() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            _uiMessage.value = "Grant Microphone permission first."
            return
        }
        viewModelScope.launch {
            _isRecordingClip.value = true
            try {
                app.voiceCoordinator.withExternalMic {
                    val clip = app.speakerEngine.recordClip(maxDurationMs = 3500L) { level ->
                        _recordingLevel.value = level
                    }
                    val samples = clip.getOrElse {
                        _uiMessage.value = it.message ?: "Recording failed."
                        return@withExternalMic
                    }
                    val s = settings.value
                    _lastVoiceTestResult.value = app.speakerEngine.verifyAudio(
                        samples = samples,
                        sampleRate = 16000,
                        variant = s.speakerModelVariant,
                        threshold = s.voiceLockStrictness
                    )
                }
            } finally {
                _isRecordingClip.value = false
                _recordingLevel.value = 0f
            }
        }
    }

    fun deleteVoiceProfile() {
        viewModelScope.launch {
            app.speakerEngine.deleteProfile()
            app.preferences.setVoiceLockEnabled(false)
            app.preferences.setVoiceProfileNeedsReenroll(false)
            _lastVoiceTestResult.value = null
            _uiMessage.value = "Voice profile deleted from this phone."
        }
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

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { app.preferences.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { app.preferences.setSpeechPitch(pitch) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setHapticFeedbackEnabled(enabled) }
    }

    fun setAudioChimesEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setAudioChimesEnabled(enabled) }
    }

    fun setVerboseAnnouncements(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setVerboseAnnouncements(enabled) }
    }

    fun setLargeTouchControls(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setLargeTouchControls(enabled) }
    }

    fun setScreenReaderHelpersEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setScreenReaderHelpersEnabled(enabled) }
    }

    fun readScreenAloud() {
        viewModelScope.launch { app.voiceCoordinator.readActiveScreenAloud() }
    }

    fun repeatLastReply() {
        viewModelScope.launch { app.voiceCoordinator.repeatLastReply() }
    }

    fun stopSpeaking() {
        app.voiceCoordinator.stopSpeaking()
    }

    fun testVoiceFeedback() {
        val s = settings.value
        val lang = com.nova.aakif.data.model.LanguageCatalog.byCode(s.activeSpeechLanguage)
        val spoke = app.ttsManager.speakOfflineOrFallback(
            text = "Hello, this is Nova speaking offline at ${(s.speechRate * 100).toInt()} percent speed.",
            localeTag = lang.localeTag,
            speakEnabled = true,
            speechRate = s.speechRate,
            speechPitch = s.speechPitch
        )
        com.nova.aakif.voice.NovaHaptics.play(app, com.nova.aakif.voice.NovaHapticCue.CONFIRM, s.hapticFeedbackEnabled)
        if (!spoke) {
            _uiMessage.value = "Offline TTS voice not installed for ${lang.englishName}. Install it in Android Text-to-Speech settings."
        }
    }

    fun showItemNumbersOnScreen() {
        val acc = NovaAccessibilityService.instance
        if (acc == null) {
            _uiMessage.value = "Enable Nova Accessibility in Setup first to show item numbers."
            return
        }
        val res = acc.showNumbers()
        _uiMessage.value = res.message
    }

    fun saveWakeWord(phrase: String) {
        viewModelScope.launch {
            val oldPhrase = settings.value.wakeWord
            app.preferences.setWakeWord(phrase)
            checkWakeWordVocabulary(phrase, settings.value.voskVariant)
            _uiMessage.value = if (!oldPhrase.equals(phrase.trim(), ignoreCase = true) &&
                app.speakerEngine.isProfileEnrolled()
            ) {
                "Wake phrase updated. Please re-enroll My Voice Only for the new trigger word."
            } else {
                "Wake phrase saved."
            }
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

    fun downloadMixedAsrPack(variant: MixedAsrModelVariant) {
        viewModelScope.launch {
            val res = app.languagePackRepository.downloadMixedAsrPack(variant)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
            res.onFailure { _uiMessage.value = it.message ?: "Mixed model download failed." }
        }
    }

    fun deleteMixedAsrPack(variant: MixedAsrModelVariant) {
        viewModelScope.launch {
            app.languagePackRepository.deleteMixedAsrPack(variant)
            _freeStorageBytes.value = withContext(Dispatchers.IO) {
                app.languagePackRepository.availableInternalBytes()
            }
        }
    }

    fun selectMixedAsrVariant(variant: MixedAsrModelVariant) {
        viewModelScope.launch {
            app.preferences.setMixedAsrVariant(variant)
            app.sherpaEngine.setPreferredMixedVariant(variant)
            app.preferences.setActiveSpeechLanguage(MIXED_LANGUAGE_CODE)
            _uiMessage.value = "Mixed Language mode active: ${variant.displayName}"
        }
    }

    fun activateMixedLanguageMode() {
        viewModelScope.launch {
            app.preferences.setActiveSpeechLanguage(MIXED_LANGUAGE_CODE)
            _uiMessage.value = "Mixed EN/HI/UR/Dakhni mode active."
        }
    }

    fun compareInstalledModelsOnVoice() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            _uiMessage.value = "Grant Microphone permission first to record a test clip."
            return
        }
        viewModelScope.launch {
            _isComparingModels.value = true
            _comparisonResults.value = emptyList()
            try {
                _uiMessage.value = "Speak a mixed sentence for 4 seconds..."
                app.voiceCoordinator.withExternalMic {
                    val clip = app.speakerEngine.recordClip(maxDurationMs = 4500L) { level ->
                        _recordingLevel.value = level
                    }
                    val samples = clip.getOrElse {
                        _uiMessage.value = it.message ?: "Recording failed."
                        return@withExternalMic
                    }
                    val results = app.sherpaEngine.compareInstalledModels(samples, 16000)
                    _comparisonResults.value = results
                    if (results.isEmpty()) {
                        _uiMessage.value = "Download at least one Whisper/Hinglish or Hindi/Urdu pack first."
                    }
                }
            } finally {
                _isComparingModels.value = false
                _recordingLevel.value = 0f
            }
        }
    }

    fun setGemmaEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setGemmaEnabled(enabled)
            if (!enabled) app.gemmaEngine.release()
        }
    }

    fun importGemmaModel(uri: android.net.Uri, displayName: String) {
        viewModelScope.launch {
            val res = app.gemmaEngine.importModelFromUri(uri, displayName)
            res.onSuccess { path ->
                app.preferences.setGemmaModelPath(path)
                app.preferences.setGemmaEnabled(true)
                _uiMessage.value = "On-device Gemma model ready."
            }.onFailure {
                _uiMessage.value = it.message ?: "Could not import Gemma model."
            }
        }
    }

    fun clearGemmaModel() {
        viewModelScope.launch {
            val path = settings.value.gemmaModelPath
            app.gemmaEngine.release()
            if (path.isNotBlank()) runCatching { java.io.File(path).delete() }
            app.preferences.setGemmaModelPath("")
            app.preferences.setGemmaEnabled(false)
            _uiMessage.value = "Removed local Gemma model."
        }
    }

    fun addNickname(nickname: String, contactName: String, phone: String) {
        viewModelScope.launch { app.userDictionaryStore.addOrUpdateNickname(nickname, contactName, phone) }
    }

    fun removeNickname(nickname: String) {
        viewModelScope.launch { app.userDictionaryStore.removeNickname(nickname) }
    }

    fun addCustomPhrase(phrase: String, meaning: String) {
        viewModelScope.launch { app.userDictionaryStore.addOrUpdatePhrase(phrase, meaning) }
    }

    fun removeCustomPhrase(phrase: String) {
        viewModelScope.launch { app.userDictionaryStore.removePhrase(phrase) }
    }

    fun resetDefaultPhrases() {
        viewModelScope.launch { app.userDictionaryStore.resetDefaultPhrases() }
    }

    fun addCorrection(heard: String, corrected: String) {
        viewModelScope.launch { app.userDictionaryStore.recordCorrection(heard, corrected) }
    }

    fun removeCorrection(heard: String) {
        viewModelScope.launch { app.userDictionaryStore.removeCorrection(heard) }
    }

    fun teachCorrectionFromHistory(originalHeard: String, correctedCommand: String) {
        val trimmed = correctedCommand.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            app.voiceCoordinator.teachCorrectionFromHistory(originalHeard, trimmed)
            _uiMessage.value = "Correction saved and command re-run."
        }
    }

    fun addRoutine(trigger: String, steps: String) {
        viewModelScope.launch { app.localToolsStore.addOrUpdateRoutine(trigger, steps) }
    }

    fun removeRoutine(id: String) {
        viewModelScope.launch { app.localToolsStore.removeRoutine(id) }
    }

    fun addAppAlias(alias: String, appName: String) {
        viewModelScope.launch { app.localToolsStore.addOrUpdateAppAlias(alias, appName) }
    }

    fun removeAppAlias(alias: String) {
        viewModelScope.launch { app.localToolsStore.removeAppAlias(alias) }
    }

    fun addNote(text: String) {
        viewModelScope.launch { app.localToolsStore.addNote(text) }
    }

    fun removeNote(id: String) {
        viewModelScope.launch { app.localToolsStore.removeNote(id) }
    }

    fun removeReminder(id: String) {
        viewModelScope.launch { app.localToolsStore.removeReminder(id) }
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setAutoUpdateEnabled(enabled)
            UpdateCheckWorker.scheduleDaily(app, enabled)
        }
    }

    fun setContinuousSessionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setContinuousSessionEnabled(enabled)
            if (!enabled) app.voiceCoordinator.endSession("Continuous session disabled.")
        }
    }

    fun setSessionTimeoutSeconds(seconds: Int) {
        viewModelScope.launch {
            app.preferences.setSessionTimeoutSeconds(seconds)
        }
    }

    fun checkForUpdatesNow() {
        viewModelScope.launch {
            app.updateManager.checkAndInstallIfNewer(manualCheck = true)
        }
    }

    fun clearMessage() {
        _uiMessage.value = null
    }
}
