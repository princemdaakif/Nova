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
    val lastVoiceBadge: String = "",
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
    private val speakerEngine: SpeakerVerificationEngine,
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

    /**
     * Verifies the wake-word audio buffer when Voice Lock is enabled.
     * Returns true ONLY if allowed to proceed; silently ignores OTHER_VOICE.
     */
    suspend fun verifyWakeWordSpeaker(wakeAudio: FloatArray): Boolean {
        val settings = preferences.current()
        if (!settings.voiceLockEnabled) return true
        if (!speakerEngine.isProfileEnrolled() || settings.voiceProfileNeedsReenroll) {
            return true
        }
        val res = speakerEngine.verifyAudio(
            samples = wakeAudio,
            sampleRate = 16000,
            variant = settings.speakerModelVariant,
            threshold = settings.voiceLockStrictness
        )
        return when (res.decision) {
            VoiceMatchDecision.MATCH -> {
                _state.value = _state.value.copy(lastVoiceBadge = "Owner Verified (${(res.score * 100).toInt()}%)")
                true
            }
            VoiceMatchDecision.UNSURE -> {
                // Unsure: ask user to repeat and do nothing
                val msg = "I wasn't sure that was your voice. Please repeat."
                _state.value = _state.value.copy(
                    statusDetail = msg,
                    lastVoiceBadge = "Unsure (${(res.score * 100).toInt()}%)"
                )
                val lang = LanguageCatalog.byCode(settings.activeSpeechLanguage)
                ttsManager.speakOfflineOrFallback(msg, lang.localeTag, settings.speakResponses)
                false
            }
            VoiceMatchDecision.OTHER_VOICE -> {
                // Silently ignore unrecognized speakers
                false
            }
            VoiceMatchDecision.NOT_ENROLLED, VoiceMatchDecision.MODEL_MISSING -> true
        }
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
            val voiceLockActive = settings.voiceLockEnabled &&
                speakerEngine.isProfileEnrolled() &&
                !settings.voiceProfileNeedsReenroll

            updateStatus(
                VoiceEngineState.CAPTURING_COMMAND,
                if (fromWakeWord) "Listening (${lang.englishName})..." else "Speak your command (${lang.englishName})..."
            )

            // When Voice Lock is active, always capture audio PCM via Vosk or Sherpa so every command & "yes" is speaker-verified!
            val (captureResult, engineUsed) = if (lang.code == "en") {
                if (voiceLockActive && languagePackRepository.isVoskInstalled(settings.voskVariant)) {
                    val voskRes = voskEngine.transcribeCommandOnce(
                        variant = settings.voskVariant,
                        vadSensitivity = settings.vadSensitivity,
                        silenceTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) }
                    )
                    voskRes to "Vosk Offline + Voice Lock"
                } else if (voiceLockActive && languagePackRepository.getSherpaModelPaths("en") != null) {
                    val sherpaRes = sherpaEngine.captureAndTranscribe(
                        languageCode = "en",
                        vadSensitivity = settings.vadSensitivity,
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) },
                        onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) }
                    )
                    sherpaRes to "Sherpa-ONNX + Voice Lock"
                } else if (!voiceLockActive) {
                    val androidRes = androidSpeechBridge.recognizeEnglishOnce(
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) }
                    )
                    if (androidRes.isSuccess && androidRes.getOrNull()?.isNotBlank() == true) {
                        Result.success(CapturedSpeechResult(androidRes.getOrThrow())) to "Android On-Device"
                    } else if (languagePackRepository.isVoskInstalled(settings.voskVariant)) {
                        updateStatus(VoiceEngineState.CAPTURING_COMMAND, "Listening via Vosk English...")
                        val voskRes = voskEngine.transcribeCommandOnce(
                            variant = settings.voskVariant,
                            vadSensitivity = settings.vadSensitivity,
                            silenceTimeoutMs = settings.pauseTimeoutMs,
                            onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) }
                        )
                        voskRes to "Vosk Offline"
                    } else if (languagePackRepository.getSherpaModelPaths("en") != null) {
                        val sherpaRes = sherpaEngine.captureAndTranscribe(
                            languageCode = "en",
                            vadSensitivity = settings.vadSensitivity,
                            pauseTimeoutMs = settings.pauseTimeoutMs,
                            onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) },
                            onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) }
                        )
                        sherpaRes to "Sherpa-ONNX"
                    } else {
                        val reason = androidRes.exceptionOrNull()?.message
                            ?: "On-device SpeechRecognizer unavailable. Download Vosk English pack in Languages."
                        Result.failure<CapturedSpeechResult>(IllegalStateException(reason)) to "None"
                    }
                } else {
                    Result.failure<CapturedSpeechResult>(
                        IllegalStateException("Voice Lock requires Vosk or Sherpa English model downloaded so audio can be verified locally.")
                    ) to "None"
                }
            } else {
                val installed = languagePackRepository.getSherpaModelPaths(lang.code)
                if (installed == null) {
                    val msg = "${lang.englishName} pack is not downloaded yet. Open Languages to download it."
                    handleErrorResponse(msg, lang.localeTag, settings.speakResponses)
                    return@withLock
                }
                val res = sherpaEngine.captureAndTranscribe(
                    languageCode = lang.code,
                    vadSensitivity = settings.vadSensitivity,
                    pauseTimeoutMs = settings.pauseTimeoutMs,
                    onPartial = { partial -> _state.value = _state.value.copy(partialTranscript = partial) },
                    onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) }
                )
                res to if (voiceLockActive) "Sherpa IndicConformer + Voice Lock" else "Sherpa IndicConformer"
            }

            val captured = captureResult.getOrElse { err ->
                handleErrorResponse(err.message ?: "Speech capture failed.", lang.localeTag, settings.speakResponses)
                return@withLock
            }

            if (captured.text.isBlank()) {
                _state.value = _state.value.copy(
                    engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                    statusDetail = "No speech detected.",
                    partialTranscript = ""
                )
                return@withLock
            }

            // Speaker verification gate on EVERY command and confirmation ("yes", "no", choice)
            if (voiceLockActive) {
                val vr = speakerEngine.verifyAudio(
                    samples = captured.audioSamples,
                    sampleRate = captured.sampleRate,
                    variant = settings.speakerModelVariant,
                    threshold = settings.voiceLockStrictness
                )
                when (vr.decision) {
                    VoiceMatchDecision.OTHER_VOICE -> {
                        // Silently ignore other voices without executing or speaking
                        _state.value = _state.value.copy(
                            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                            partialTranscript = ""
                        )
                        return@withLock
                    }
                    VoiceMatchDecision.UNSURE -> {
                        val msg = "I wasn't sure that was your voice. Please repeat."
                        _state.value = _state.value.copy(
                            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                            statusDetail = msg,
                            partialTranscript = "",
                            lastVoiceBadge = "Unsure (${(vr.score * 100).toInt()}%)"
                        )
                        ttsManager.speakOfflineOrFallback(msg, lang.localeTag, settings.speakResponses)
                        return@withLock
                    }
                    VoiceMatchDecision.MATCH -> {
                        _state.value = _state.value.copy(
                            lastVoiceBadge = "Owner Verified (${(vr.score * 100).toInt()}%)"
                        )
                    }
                    VoiceMatchDecision.MODEL_MISSING -> {
                        handleErrorResponse(
                            "Voice Lock model is missing. Download it in Voice Lock settings.",
                            lang.localeTag,
                            settings.speakResponses
                        )
                        return@withLock
                    }
                    VoiceMatchDecision.NOT_ENROLLED -> Unit
                }
            }

            processUtterance(captured.text, lang.code, engineUsed)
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
