package com.nova.aakif.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nova.aakif.accessibility.NovaAccessibilityService
import com.nova.aakif.actions.DeviceActionExecutor
import com.nova.aakif.actions.DisambiguationRequest
import com.nova.aakif.actions.PendingConfirmation
import com.nova.aakif.data.local.NovaPreferences
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.repository.CommandConfigRepository
import com.nova.aakif.data.repository.HistoryRepository
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class VoiceEngineState {
    IDLE,
    WAKE_LISTENING,
    CAPTURING_COMMAND,
    PROCESSING,
    ERROR
}

data class VoiceUiRuntimeState(
    val engineState: VoiceEngineState = VoiceEngineState.IDLE,
    val isServiceRunning: Boolean = false,
    val statusDetail: String = "Tap Mic to speak",
    val partialTranscript: String = "",
    val lastRawTranscript: String = "",
    val lastCleanedTranscript: String = "",
    val lastResponse: String = "",
    val lastEngineUsed: String = "",
    val pendingConfirmation: PendingConfirmation? = null,
    val disambiguation: DisambiguationRequest? = null
)

class NovaVoiceCoordinator(
    private val context: Context,
    private val preferences: NovaPreferences,
    private val commandConfigRepository: CommandConfigRepository,
    private val languagePackRepository: LanguagePackRepository,
    private val historyRepository: HistoryRepository,
    private val voskEngine: VoskWakeWordEngine,
    private val sherpaEngine: SherpaIndicAsrEngine,
    private val androidSpeechBridge: AndroidSpeechRecognizerBridge,
    private val ttsManager: NovaTtsManager,
    private val actionExecutor: DeviceActionExecutor
) {
    private val _state = MutableStateFlow(VoiceUiRuntimeState())
    val state: StateFlow<VoiceUiRuntimeState> = _state.asStateFlow()

    private val captureMutex = Mutex()

    fun setServiceRunning(running: Boolean, detail: String? = null) {
        _state.value = _state.value.copy(
            isServiceRunning = running,
            engineState = if (running) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = detail ?: if (running) "Listening for wake word" else "Tap Mic to speak"
        )
    }

    fun updateStatus(engineState: VoiceEngineState, detail: String, partial: String = "") {
        _state.value = _state.value.copy(
            engineState = engineState,
            statusDetail = detail,
            partialTranscript = partial
        )
    }

    suspend fun captureAndHandleCommand(fromWakeWord: Boolean = false) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            updateStatus(VoiceEngineState.ERROR, "Microphone permission is required.")
            return
        }

        captureMutex.withLock {
            val settings = preferences.current()
            val lang = LanguageCatalog.byCode(settings.activeSpeechLanguage)
            updateStatus(
                VoiceEngineState.CAPTURING_COMMAND,
                if (fromWakeWord) "Listening (${lang.englishName})..." else "Speak your command (${lang.englishName})..."
            )

            val (transcriptResult, engineUsed) = if (lang.code == "en") {
                // English: Android on-device SpeechRecognizer first, Vosk fallback (or Sherpa English if downloaded)
                val androidRes = androidSpeechBridge.recognizeEnglishOnce { partial ->
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
                if (androidRes.isSuccess && androidRes.getOrNull()?.isNotBlank() == true) {
                    androidRes to "Android On-Device"
                } else if (languagePackRepository.isVoskInstalled(settings.voskVariant)) {
                    updateStatus(VoiceEngineState.CAPTURING_COMMAND, "Listening via Vosk English...")
                    val voskRes = voskEngine.transcribeCommandOnce(settings.voskVariant) { partial ->
                        _state.value = _state.value.copy(partialTranscript = partial)
                    }
                    voskRes to "Vosk Offline"
                } else if (languagePackRepository.getSherpaModelPaths("en") != null) {
                    val sherpaRes = sherpaEngine.captureAndTranscribe("en") { msg ->
                        _state.value = _state.value.copy(statusDetail = msg)
                    }
                    sherpaRes to "Sherpa-ONNX"
                } else {
                    val reason = androidRes.exceptionOrNull()?.message
                        ?: "On-device SpeechRecognizer unavailable. Download Vosk English pack in Languages."
                    Result.failure<String>(IllegalStateException(reason)) to "None"
                }
            } else {
                // 22 Indian languages: Sherpa-ONNX with AI4Bharat IndicConformer int8
                val installed = languagePackRepository.getSherpaModelPaths(lang.code)
                if (installed == null) {
                    val msg = "${lang.englishName} pack is not downloaded yet. Open Languages to download it."
                    handleErrorResponse(msg, lang.localeTag, settings.speakResponses)
                    return@withLock
                }
                val res = sherpaEngine.captureAndTranscribe(lang.code) { msg ->
                    _state.value = _state.value.copy(statusDetail = msg)
                }
                res to "Sherpa IndicConformer"
            }

            val raw = transcriptResult.getOrElse { err ->
                handleErrorResponse(err.message ?: "Speech capture failed.", lang.localeTag, settings.speakResponses)
                return@withLock
            }

            if (raw.isBlank()) {
                val msg = "No speech detected."
                _state.value = _state.value.copy(
                    engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                    statusDetail = msg,
                    partialTranscript = ""
                )
                return@withLock
            }

            processUtterance(raw, lang.code, engineUsed)
        }
    }

    suspend fun processUtterance(rawUtterance: String, languageCode: String, engineUsed: String) {
        val settings = preferences.current()
        val lang = LanguageCatalog.byCode(languageCode)
        val activeConfig = commandConfigRepository.getConfig(languageCode)
        val englishConfig = commandConfigRepository.getConfig("en")

        val cleaned = UtteranceCleaner.clean(rawUtterance, activeConfig)
        updateStatus(VoiceEngineState.PROCESSING, "Running command...")

        val currentPending = _state.value.pendingConfirmation
        val currentDisambig = _state.value.disambiguation

        val intent = CommandParser.parse(
            cleanedText = cleaned,
            activeConfig = activeConfig,
            englishConfig = englishConfig,
            awaitingConfirmation = currentPending != null,
            awaitingChoiceCount = currentDisambig?.optionLabels?.size ?: 0
        )

        val outcome = actionExecutor.execute(intent, currentPending, currentDisambig)

        historyRepository.record(
            rawUtterance = rawUtterance,
            cleanedUtterance = cleaned,
            languageCode = languageCode,
            engineUsed = engineUsed,
            actionSummary = outcome.responseText,
            succeeded = outcome.succeeded
        )

        _state.value = _state.value.copy(
            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = outcome.responseText,
            partialTranscript = "",
            lastRawTranscript = rawUtterance,
            lastCleanedTranscript = cleaned,
            lastResponse = outcome.responseText,
            lastEngineUsed = engineUsed,
            pendingConfirmation = outcome.pendingConfirmation,
            disambiguation = outcome.disambiguation
        )

        NovaAccessibilityService.instance?.showToastBanner(outcome.responseText)
        ttsManager.speakOfflineOrFallback(outcome.responseText, lang.localeTag, settings.speakResponses)
    }

    suspend fun confirmPending() {
        val pending = _state.value.pendingConfirmation ?: return
        val settings = preferences.current()
        val lang = LanguageCatalog.byCode(settings.activeSpeechLanguage)
        val outcome = actionExecutor.execute(NovaIntent.ConfirmYes, pending, null)
        historyRepository.record(
            rawUtterance = "(Confirmed)",
            cleanedUtterance = pending.summary,
            languageCode = lang.code,
            engineUsed = "UI Confirm",
            actionSummary = outcome.responseText,
            succeeded = outcome.succeeded
        )
        _state.value = _state.value.copy(
            pendingConfirmation = null,
            lastResponse = outcome.responseText,
            statusDetail = outcome.responseText
        )
        NovaAccessibilityService.instance?.showToastBanner(outcome.responseText)
        ttsManager.speakOfflineOrFallback(outcome.responseText, lang.localeTag, settings.speakResponses)
    }

    fun cancelPending() {
        _state.value = _state.value.copy(
            pendingConfirmation = null,
            disambiguation = null,
            lastResponse = "Cancelled.",
            statusDetail = "Cancelled."
        )
    }

    suspend fun pickDisambiguation(oneBasedIndex: Int) {
        val disambig = _state.value.disambiguation ?: return
        val settings = preferences.current()
        val lang = LanguageCatalog.byCode(settings.activeSpeechLanguage)
        val outcome = actionExecutor.execute(NovaIntent.PickCandidate(oneBasedIndex), null, disambig)
        _state.value = _state.value.copy(
            disambiguation = outcome.disambiguation,
            pendingConfirmation = outcome.pendingConfirmation,
            lastResponse = outcome.responseText,
            statusDetail = outcome.responseText
        )
        NovaAccessibilityService.instance?.showToastBanner(outcome.responseText)
        ttsManager.speakOfflineOrFallback(outcome.responseText, lang.localeTag, settings.speakResponses)
    }

    private fun handleErrorResponse(msg: String, localeTag: String, speakEnabled: Boolean) {
        _state.value = _state.value.copy(
            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = msg,
            lastResponse = msg,
            partialTranscript = ""
        )
        ttsManager.speakOfflineOrFallback(msg, localeTag, speakEnabled)
    }
}
