package com.nova.aakif.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nova.aakif.accessibility.NovaAccessibilityService
import com.nova.aakif.actions.DeviceActionExecutor
import com.nova.aakif.actions.DisambiguationRequest
import com.nova.aakif.actions.PendingConfirmation
import com.nova.aakif.data.local.NovaLocalToolsProcessor
import com.nova.aakif.data.local.NovaLocalToolsStore
import com.nova.aakif.data.local.NovaPreferences
import com.nova.aakif.data.local.UserDictionaryStore
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.repository.CommandConfigRepository
import com.nova.aakif.data.repository.HistoryRepository
import com.nova.aakif.data.repository.LanguagePackRepository
import kotlinx.coroutines.delay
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
    val disambiguation: DisambiguationRequest? = null,
    val isSessionActive: Boolean = false,
    val sessionSecondsRemaining: Int = 0,
    val isPausedForCall: Boolean = false,
    val isMicMuted: Boolean = false,
    val lastDraftedText: String = ""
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
    private val actionExecutor: DeviceActionExecutor,
    private val userDictionaryStore: UserDictionaryStore? = null,
    private val gemmaEngine: OnDeviceGemmaEngine? = null,
    private val localToolsStore: NovaLocalToolsStore? = null
) {
    private val _state = MutableStateFlow(VoiceUiRuntimeState())
    val state: StateFlow<VoiceUiRuntimeState> = _state.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = false
        private set

    @Volatile
    var isExternalMicBusy: Boolean = false
        private set

    private val captureMutex = Mutex()
    private var lastFailedUtterance: String = ""
    private var lastFailedAtMs: Long = 0L
    private var lastMicLevelEmitMs: Long = 0L

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            NovaAccessibilityService.instance?.hideMicIndicator()
        }
    }

    private fun showOverlayBanner(msg: String) {
        if (!isAppInForeground) {
            NovaAccessibilityService.instance?.showToastBanner(msg)
        }
    }

    fun updateMicLevel(level: Float, force: Boolean = false) {
        val clamped = level.coerceIn(0f, 1f)
        val now = android.os.SystemClock.elapsedRealtime()
        if (force || (now - lastMicLevelEmitMs) >= 55L || (clamped == 0f && _micLevel.value != 0f)) {
            lastMicLevelEmitMs = now
            _micLevel.value = clamped
        }
    }

    /**
     * Suspends background wake-word AudioRecord cleanly while an in-app recorder
     * (voice enrollment, Test My Voice, or model comparison) owns the microphone.
     */
    suspend fun <T> withExternalMic(block: suspend () -> T): T {
        isExternalMicBusy = true
        // Give NovaVoiceService loop one short audio read cycle to release AudioRecord cleanly
        delay(180L)
        return try {
            block()
        } finally {
            updateMicLevel(0f, force = true)
            isExternalMicBusy = false
        }
    }

    fun setServiceRunning(running: Boolean, detail: String? = null) {
        val current = _state.value
        val muted = if (running) current.isMicMuted else false
        _state.value = current.copy(
            isServiceRunning = running,
            isMicMuted = muted,
            engineState = if (running) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = when {
                !running -> detail ?: "Tap Mic to speak"
                muted -> "Microphone muted"
                else -> detail ?: "Listening for wake word"
            }
        )
    }

    fun setMicMuted(muted: Boolean) {
        val current = _state.value
        if (current.isMicMuted == muted) return
        if (muted) {
            updateMicLevel(0f, force = true)
            _state.value = current.copy(
                isMicMuted = true,
                partialTranscript = "",
                engineState = if (current.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                statusDetail = "Microphone muted"
            )
        } else {
            val nextDetail = when {
                current.isSessionActive -> "Listening..."
                current.isServiceRunning -> "Listening for wake word"
                else -> "Tap Mic to speak"
            }
            _state.value = current.copy(
                isMicMuted = false,
                statusDetail = nextDetail
            )
        }
    }

    fun toggleMicMuted(): Boolean {
        val next = !_state.value.isMicMuted
        setMicMuted(next)
        return next
    }

    private suspend fun speakWithPrefs(text: String, localeTag: String, speakEnabled: Boolean) {
        val s = preferences.current()
        ttsManager.speakOfflineOrFallback(
            text = text,
            localeTag = localeTag,
            speakEnabled = speakEnabled,
            speechRate = s.speechRate,
            speechPitch = s.speechPitch
        )
    }

    suspend fun readActiveScreenAloud() {
        val s = preferences.current()
        val lang = LanguageCatalog.byCode(s.activeSpeechLanguage)
        val acc = NovaAccessibilityService.instance
        if (acc == null) {
            val msg = "Enable Nova Accessibility in Setup to read screens aloud."
            _state.value = _state.value.copy(statusDetail = msg, lastResponse = msg)
            speakWithPrefs(msg, lang.localeTag, s.speakResponses)
            NovaHaptics.play(context, NovaHapticCue.ERROR, s.hapticFeedbackEnabled)
            return
        }
        val res = acc.readScreenSummary()
        _state.value = _state.value.copy(statusDetail = res.message, lastResponse = res.message)
        speakWithPrefs(res.message, lang.localeTag, true)
        NovaHaptics.play(
            context,
            if (res.success) NovaHapticCue.CONFIRM else NovaHapticCue.ERROR,
            s.hapticFeedbackEnabled
        )
    }

    suspend fun repeatLastReply() {
        val s = preferences.current()
        val spoke = ttsManager.repeatLast(s.speechRate, s.speechPitch)
        if (!spoke) {
            val fallback = _state.value.lastResponse.ifBlank { "No recent response to repeat." }
            val lang = LanguageCatalog.byCode(s.activeSpeechLanguage)
            speakWithPrefs(fallback, lang.localeTag, true)
        }
    }

    fun stopSpeaking() {
        ttsManager.stopSpeaking()
    }

    fun updateStatus(engineState: VoiceEngineState, detail: String, partial: String = "") {
        _state.value = _state.value.copy(
            engineState = engineState,
            statusDetail = detail,
            partialTranscript = partial
        )
    }

    fun startSession(timeoutSeconds: Int) {
        _state.value = _state.value.copy(
            isSessionActive = true,
            sessionSecondsRemaining = timeoutSeconds
        )
    }

    fun updateSessionCountdown(secondsRemaining: Int) {
        if (_state.value.isSessionActive) {
            _state.value = _state.value.copy(sessionSecondsRemaining = secondsRemaining.coerceAtLeast(0))
        }
    }

    fun endSession(reason: String = "Say \"Nova\" to start again") {
        _state.value = _state.value.copy(
            isSessionActive = false,
            sessionSecondsRemaining = 0,
            partialTranscript = "",
            statusDetail = reason,
            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE
        )
    }

    fun setPausedForCall(paused: Boolean) {
        _state.value = _state.value.copy(
            isPausedForCall = paused,
            isSessionActive = if (paused) false else _state.value.isSessionActive,
            sessionSecondsRemaining = if (paused) 0 else _state.value.sessionSecondsRemaining,
            statusDetail = if (paused) "Paused during phone call" else if (_state.value.isServiceRunning) "Listening for wake word" else "Tap Mic to speak"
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
                ttsManager.speakOfflineOrFallback(
                    msg,
                    lang.localeTag,
                    settings.speakResponses,
                    settings.speechRate,
                    settings.speechPitch
                )
                false
            }
            VoiceMatchDecision.OTHER_VOICE -> {
                // Discreetly ignore unrecognized speakers (no TTS, no action), while updating badge so owner can diagnose false rejects
                val pct = (res.score * 100).toInt()
                _state.value = _state.value.copy(
                    statusDetail = "Voice Lock ignored speech ($pct% match). Say \"${settings.wakeWord}\" clearly.",
                    lastVoiceBadge = "Voice mismatch ($pct%)"
                )
                false
            }
            VoiceMatchDecision.NOT_ENROLLED, VoiceMatchDecision.MODEL_MISSING -> true
        }
    }

    private fun updatePartial(partial: String) {
        if (_state.value.partialTranscript != partial) {
            _state.value = _state.value.copy(partialTranscript = partial)
        }
    }

    /**
     * Captures one utterance, verifies the owner's voice when Voice Lock is active,
     * and processes the command. Returns true ONLY when verified owner speech produced
     * a handled command (used to reset the continuous session silence timer).
     */
    suspend fun captureAndHandleCommand(
        fromWakeWord: Boolean = false,
        inContinuousSession: Boolean = false
    ): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            updateStatus(VoiceEngineState.ERROR, "Microphone permission is required.")
            return false
        }

        return captureMutex.withLock {
            val settings = preferences.current()
            val isMixedMode = settings.activeSpeechLanguage == MIXED_LANGUAGE_CODE
            val lang = LanguageCatalog.byCode(if (isMixedMode) "en" else settings.activeSpeechLanguage)
            val langLabel = if (isMixedMode) "Mixed (EN/HI/UR/Dakhni)" else lang.englishName
            val voiceLockActive = settings.voiceLockEnabled &&
                speakerEngine.isProfileEnrolled() &&
                !settings.voiceProfileNeedsReenroll

            updateStatus(
                VoiceEngineState.CAPTURING_COMMAND,
                if (fromWakeWord) "Listening ($langLabel)..." else "Speak your command ($langLabel)..."
            )

            // When Voice Lock is active, always capture audio PCM via Vosk or Sherpa so every command & "yes" is speaker-verified!
            var (captureResult, engineUsed) = if (isMixedMode) {
                sherpaEngine.setPreferredMixedVariant(settings.mixedAsrVariant)
                val bestMixed = languagePackRepository.pickBestInstalledMixedVariant(settings.mixedAsrVariant)
                if (bestMixed != null) {
                    val res = sherpaEngine.captureAndTranscribe(
                        languageCode = MIXED_LANGUAGE_CODE,
                        vadSensitivity = settings.vadSensitivity,
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial,
                        onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                        onAudioLevel = ::updateMicLevel
                    )
                    res to "${bestMixed.displayName}${if (voiceLockActive) " + Voice Lock" else ""}"
                } else if (languagePackRepository.getSherpaModelPaths("hi") != null) {
                    val res = sherpaEngine.captureAndTranscribe(
                        languageCode = "hi",
                        vadSensitivity = settings.vadSensitivity,
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial,
                        onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                        onAudioLevel = ::updateMicLevel
                    )
                    res to "IndicConformer HI Fallback"
                } else if (languagePackRepository.getSherpaModelPaths("ur") != null) {
                    val res = sherpaEngine.captureAndTranscribe(
                        languageCode = "ur",
                        vadSensitivity = settings.vadSensitivity,
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial,
                        onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                        onAudioLevel = ::updateMicLevel
                    )
                    res to "IndicConformer UR Fallback"
                } else {
                    val msg = "Download a Mixed Language Whisper/Hinglish pack in Languages first."
                    handleErrorResponse(msg, lang.localeTag, settings.speakResponses)
                    return@withLock false
                }
            } else if (lang.code == "en") {
                if (voiceLockActive && languagePackRepository.isVoskInstalled(settings.voskVariant)) {
                    val voskRes = voskEngine.transcribeCommandOnce(
                        variant = settings.voskVariant,
                        vadSensitivity = settings.vadSensitivity,
                        silenceTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial,
                        onAudioLevel = ::updateMicLevel
                    )
                    voskRes to "Vosk Offline + Voice Lock"
                } else if (voiceLockActive && languagePackRepository.getSherpaModelPaths("en") != null) {
                    val sherpaRes = sherpaEngine.captureAndTranscribe(
                        languageCode = "en",
                        vadSensitivity = settings.vadSensitivity,
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial,
                        onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                        onAudioLevel = ::updateMicLevel
                    )
                    sherpaRes to "Sherpa-ONNX + Voice Lock"
                } else if (!voiceLockActive) {
                    val androidRes = androidSpeechBridge.recognizeEnglishOnce(
                        pauseTimeoutMs = settings.pauseTimeoutMs,
                        onPartial = ::updatePartial
                    )
                    if (androidRes.isSuccess && androidRes.getOrNull()?.isNotBlank() == true) {
                        Result.success(CapturedSpeechResult(androidRes.getOrThrow())) to "Android On-Device"
                    } else if (languagePackRepository.isVoskInstalled(settings.voskVariant)) {
                        updateStatus(VoiceEngineState.CAPTURING_COMMAND, "Listening via Vosk English...")
                        val voskRes = voskEngine.transcribeCommandOnce(
                            variant = settings.voskVariant,
                            vadSensitivity = settings.vadSensitivity,
                            silenceTimeoutMs = settings.pauseTimeoutMs,
                            onPartial = ::updatePartial,
                            onAudioLevel = ::updateMicLevel
                        )
                        voskRes to "Vosk Offline"
                    } else if (languagePackRepository.getSherpaModelPaths("en") != null) {
                        val sherpaRes = sherpaEngine.captureAndTranscribe(
                            languageCode = "en",
                            vadSensitivity = settings.vadSensitivity,
                            pauseTimeoutMs = settings.pauseTimeoutMs,
                            onPartial = ::updatePartial,
                            onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                            onAudioLevel = ::updateMicLevel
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
                    return@withLock false
                }
                val res = sherpaEngine.captureAndTranscribe(
                    languageCode = lang.code,
                    vadSensitivity = settings.vadSensitivity,
                    pauseTimeoutMs = settings.pauseTimeoutMs,
                    onPartial = ::updatePartial,
                    onStatus = { msg -> _state.value = _state.value.copy(statusDetail = msg) },
                    onAudioLevel = ::updateMicLevel
                )
                res to if (voiceLockActive) "Sherpa IndicConformer + Voice Lock" else "Sherpa IndicConformer"
            }
            updateMicLevel(0f, force = true)

            var captured = captureResult.getOrElse { err ->
                if (!inContinuousSession) {
                    handleErrorResponse(err.message ?: "Speech capture failed.", lang.localeTag, settings.speakResponses)
                }
                return@withLock false
            }

            // Automatic same-audio cross-engine fallback if primary model returned blank or Whisper junk artifacts
            if (isMixedMode &&
                MultilingualScriptHelper.isLikelyBlankOrJunk(captured.text) &&
                captured.audioSamples.size >= captured.sampleRate / 3
            ) {
                val fallbackKeys = buildList {
                    com.nova.aakif.data.model.MixedAsrModelVariant.entries.forEach { v ->
                        if (languagePackRepository.getValidWhisperPaths(v) != null) add(v.id to v.displayName)
                    }
                    if (languagePackRepository.getSherpaModelPaths("hi") != null) add("hi" to "IndicConformer HI")
                    if (languagePackRepository.getSherpaModelPaths("ur") != null) add("ur" to "IndicConformer UR")
                }.filterNot { (_, label) -> engineUsed.contains(label, ignoreCase = true) }

                for ((fbKey, fbLabel) in fallbackKeys) {
                    val fbRes = sherpaEngine.transcribeSamples(captured.audioSamples, captured.sampleRate, fbKey)
                    val fbText = fbRes.getOrNull()?.trim().orEmpty()
                    if (!MultilingualScriptHelper.isLikelyBlankOrJunk(fbText)) {
                        captured = captured.copy(text = fbText)
                        engineUsed = "$fbLabel (Auto-Fallback)${if (voiceLockActive) " + Voice Lock" else ""}"
                        break
                    }
                }
            }

            if (captured.text.isBlank() || MultilingualScriptHelper.isLikelyBlankOrJunk(captured.text)) {
                _state.value = _state.value.copy(
                    engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                    statusDetail = if (inContinuousSession) "Session listening..." else "No speech detected.",
                    partialTranscript = ""
                )
                return@withLock false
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
                        // Silently ignore videos, songs, TV, and other voices without resetting the session timer
                        _state.value = _state.value.copy(
                            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                            partialTranscript = ""
                        )
                        return@withLock false
                    }
                    VoiceMatchDecision.UNSURE -> {
                        val msg = "I wasn't sure that was your voice. Please repeat."
                        _state.value = _state.value.copy(
                            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                            statusDetail = msg,
                            partialTranscript = "",
                            lastVoiceBadge = "Unsure (${(vr.score * 100).toInt()}%)"
                        )
                        if (!inContinuousSession) {
                            ttsManager.speakOfflineOrFallback(
                                msg,
                                lang.localeTag,
                                settings.speakResponses,
                                settings.speechRate,
                                settings.speechPitch
                            )
                        }
                        return@withLock false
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
                        return@withLock false
                    }
                    VoiceMatchDecision.NOT_ENROLLED -> Unit
                }
            }

            processUtterance(captured.text, settings.activeSpeechLanguage, engineUsed)
            true
        }
    }

    suspend fun processUtterance(rawUtterance: String, languageCode: String, engineUsed: String) {
        val settings = preferences.current()
        val isMixed = languageCode == MIXED_LANGUAGE_CODE
        val scriptProfile = MultilingualScriptHelper.detectScript(rawUtterance)
        val ttsLocaleTag = if (isMixed) {
            scriptProfile.preferredTtsLocaleTag
        } else {
            LanguageCatalog.byCode(languageCode).localeTag
        }
        val englishConfig = commandConfigRepository.getConfig("en")
        // Merge EN + HI + UR configs seamlessly in mixed mode so Urdu-script, Devanagari, and English keywords all work!
        val activeConfig = if (isMixed) {
            val hiCfg = commandConfigRepository.getConfig("hi")
            val urCfg = commandConfigRepository.getConfig("ur")
            com.nova.aakif.data.model.CommandConfig.merge(
                languageCode = MIXED_LANGUAGE_CODE,
                languageName = "Mixed (EN/HI/UR/Dakhni)",
                nativeName = "Mixed",
                configs = listOf(englishConfig, hiCfg, urCfg)
            )
        } else {
            val primary = commandConfigRepository.getConfig(languageCode)
            // Also include Urdu/Hindi config opportunistically if utterance itself contains mixed scripts
            val extra = when {
                scriptProfile.persoArabicCount > 0 && languageCode != "ur" -> commandConfigRepository.getConfig("ur")
                scriptProfile.devanagariCount > 0 && languageCode != "hi" -> commandConfigRepository.getConfig("hi")
                else -> null
            }
            if (extra != null) {
                com.nova.aakif.data.model.CommandConfig.merge(languageCode, primary?.languageName ?: languageCode, primary?.nativeName ?: languageCode, listOf(primary, extra, englishConfig))
            } else {
                primary
            }
        }
        val dict = userDictionaryStore?.snapshot() ?: com.nova.aakif.data.local.UserDictionaryData()

        val cleaned = UtteranceCleaner.clean(rawUtterance, activeConfig)
        updateStatus(VoiceEngineState.PROCESSING, "Planning command...")

        val currentPending = _state.value.pendingConfirmation
        val currentDisambig = _state.value.disambiguation
        val currentDraft = _state.value.lastDraftedText

        // Mute / Unmute microphone phrases
        if (currentPending == null && ContinuousSessionHelper.isMuteMicPhrase(cleaned)) {
            setMicMuted(true)
            NovaHaptics.play(context, NovaHapticCue.MUTE_TOGGLE, settings.hapticFeedbackEnabled)
            showOverlayBanner("Microphone muted")
            return
        }
        if (currentPending == null && ContinuousSessionHelper.isUnmuteMicPhrase(cleaned)) {
            setMicMuted(false)
            NovaHaptics.play(context, NovaHapticCue.MUTE_TOGGLE, settings.hapticFeedbackEnabled)
            showOverlayBanner("Microphone unmuted")
            return
        }

        // Screen reader helper phrase ("read screen", "screen padho", "screen parho")
        val lowerCleaned = cleaned.lowercase().trim()
        if (currentPending == null && (
                lowerCleaned == "read screen" ||
                    lowerCleaned == "read this screen" ||
                    lowerCleaned == "what is on my screen" ||
                    lowerCleaned == "whats on my screen" ||
                    lowerCleaned == "screen padho" ||
                    lowerCleaned == "screen parho"
                )
        ) {
            readActiveScreenAloud()
            return
        }

        // Session end phrases ("bas", "stop", "band karo") end active listening immediately
        if (currentPending == null && _state.value.isSessionActive && ContinuousSessionHelper.isSessionEndPhrase(cleaned)) {
            endSession("Session ended. Say \"${settings.wakeWord}\" anytime.")
            ttsManager.speakOfflineOrFallback(
                "Okay, stopping.",
                ttsLocaleTag,
                settings.speakResponses,
                settings.speechRate,
                settings.speechPitch
            )
            showOverlayBanner("Session ended")
            return
        }

        // Bare "bhej do" / "send it" after typing text -> ALWAYS ask verified confirmation before tapping Send
        if (currentPending == null && currentDraft.isNotBlank() && ContinuousSessionHelper.isBareSendCommand(cleaned)) {
            val confirmReq = PendingConfirmation.SendDraftReply(
                messageText = currentDraft,
                contactHint = settings.lastContactName.ifBlank { null }
            )
            val prompt = "Confirm: ${confirmReq.summary} Say haan, yes, or bhej."
            _state.value = _state.value.copy(
                engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
                statusDetail = prompt,
                lastResponse = prompt,
                partialTranscript = "",
                pendingConfirmation = confirmReq
            )
            showOverlayBanner(prompt)
            ttsManager.speakOfflineOrFallback(
                prompt,
                ttsLocaleTag,
                settings.speakResponses,
                settings.speechRate,
                settings.speechPitch
            )
            return
        }

        // Check custom user-defined multi-step voice routines first!
        val matchedRoutine = if (currentPending == null && currentDisambig == null) {
            localToolsStore?.snapshot()?.routines?.let { NovaLocalToolsProcessor.matchRoutine(cleaned, it) }
        } else null

        val routineSteps = matchedRoutine?.let { routine ->
            MixedLanguagePlanner.plan(
                rawUtterance = routine.stepsRaw,
                dictionary = dict,
                context = PlannerContext(
                    lastAppName = settings.lastAppName,
                    lastContactName = settings.lastContactName,
                    lastDraftedText = currentDraft,
                    wakePhrase = settings.wakeWord
                ),
                activeConfig = activeConfig,
                englishConfig = englishConfig
            )
        }

        // Optional on-device Gemma planner with automatic rule-based fallback
        val gemmaSteps = if (routineSteps == null &&
            settings.gemmaEnabled &&
            gemmaEngine != null &&
            currentPending == null &&
            currentDisambig == null &&
            gemmaEngine.isModelFileReady(settings.gemmaModelPath)
        ) {
            gemmaEngine.planStepsOrNull(
                normalizedUtterance = cleaned,
                modelPath = settings.gemmaModelPath,
                lastApp = settings.lastAppName,
                lastContact = settings.lastContactName
            )
        } else null

        val steps = routineSteps ?: gemmaSteps ?: MixedLanguagePlanner.plan(
            rawUtterance = rawUtterance,
            dictionary = dict,
            context = PlannerContext(
                lastAppName = settings.lastAppName,
                lastContactName = settings.lastContactName,
                lastDraftedText = currentDraft,
                wakePhrase = settings.wakeWord
            ),
            activeConfig = activeConfig,
            englishConfig = englishConfig,
            awaitingConfirmation = currentPending != null,
            awaitingChoiceCount = currentDisambig?.optionLabels?.size ?: 0
        )

        if (steps.isEmpty()) {
            handleErrorResponse("Didn't catch anything. Please try again.", ttsLocaleTag, settings.speakResponses)
            return
        }

        val finalEngineLabel = if (gemmaSteps != null) "$engineUsed + Gemma Local" else engineUsed
        val stepResponses = mutableListOf<String>()
        var allSucceeded = true
        var nextPending: PendingConfirmation? = null
        var nextDisambig: DisambiguationRequest? = null

        for ((index, step) in steps.withIndex()) {
            if (index > 0) {
                // Allow newly launched apps/chats to render before the next Accessibility step
                delay(750L)
            }
            val outcome = actionExecutor.execute(
                intent = step.intent,
                pendingConfirmation = if (index == 0) currentPending else null,
                disambiguation = if (index == 0) currentDisambig else null
            )
            stepResponses.add(outcome.responseText)

            if (outcome.pendingConfirmation != null) {
                nextPending = outcome.pendingConfirmation
                break // Always wait for verified user confirmation before continuing
            }
            if (outcome.disambiguation != null) {
                nextDisambig = outcome.disambiguation
                allSucceeded = false
                break // Stop and ask user which match they meant
            }
            if (!outcome.succeeded) {
                allSucceeded = false
                if (steps.size > 1) {
                    stepResponses.add("Stopped at step ${index + 1} (${step.description}). Please try again or clarify.")
                }
                break // Stop immediately on failure; never blindly run later steps
            }
            // Speak intermediate read-aloud content (e.g. latest message) right away while continuing safe steps
            if (step.intent is NovaIntent.ReadLatestMessage && index < steps.lastIndex) {
                ttsManager.speakOfflineOrFallback(
                    outcome.responseText,
                    ttsLocaleTag,
                    settings.speakResponses,
                    settings.speechRate,
                    settings.speechPitch
                )
                delay(400L)
            }
        }

        val updatedDraft = when {
            steps.any { it.intent is NovaIntent.ConfirmYes || it.intent is NovaIntent.ConfirmNo } -> ""
            else -> {
                val typed = steps.lastOrNull { it.intent is NovaIntent.TypeText }?.intent as? NovaIntent.TypeText
                val drafted = steps.lastOrNull { it.intent is NovaIntent.DraftReply }?.intent as? NovaIntent.DraftReply
                typed?.text ?: drafted?.messageText ?: currentDraft
            }
        }
        val shouldStayInSession = settings.continuousSessionEnabled &&
            allSucceeded &&
            steps.any { ContinuousSessionHelper.shouldKeepSessionOpenAfter(it.intent) }

        val combinedResponse = stepResponses.joinToString(" • ").ifBlank { "Done." }

        // Automatic learning from retries: if a command failed recently (< 60s) and this retry succeeded,
        // remember the differing misheard phrase locally in UserDictionaryStore!
        val nowMs = System.currentTimeMillis()
        if (allSucceeded && lastFailedUtterance.isNotBlank() && (nowMs - lastFailedAtMs) in 1..60_000L) {
            val pair = NovaLocalToolsProcessor.extractCorrectionPair(lastFailedUtterance, rawUtterance)
            if (pair != null && userDictionaryStore != null) {
                userDictionaryStore.recordCorrection(pair.heard, pair.corrected)
            }
            lastFailedUtterance = ""
            lastFailedAtMs = 0L
        } else if (!allSucceeded && nextDisambig == null && nextPending == null) {
            lastFailedUtterance = rawUtterance
            lastFailedAtMs = nowMs
        }

        historyRepository.record(
            rawUtterance = rawUtterance,
            cleanedUtterance = cleaned,
            languageCode = languageCode,
            engineUsed = finalEngineLabel,
            actionSummary = combinedResponse,
            succeeded = allSucceeded
        )

        _state.value = _state.value.copy(
            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = combinedResponse,
            partialTranscript = "",
            lastRawTranscript = rawUtterance,
            lastCleanedTranscript = cleaned,
            lastResponse = combinedResponse,
            lastEngineUsed = finalEngineLabel,
            pendingConfirmation = nextPending,
            disambiguation = nextDisambig,
            lastDraftedText = updatedDraft,
            isSessionActive = shouldStayInSession || _state.value.isSessionActive,
            sessionSecondsRemaining = if (shouldStayInSession || _state.value.isSessionActive) {
                settings.sessionTimeoutSeconds
            } else 0
        )

        NovaHaptics.play(
            context,
            if (allSucceeded) NovaHapticCue.CONFIRM else NovaHapticCue.ERROR,
            settings.hapticFeedbackEnabled
        )
        showOverlayBanner(combinedResponse)
        val spokenText = if (settings.verboseAnnouncements) {
            combinedResponse
        } else {
            stepResponses.lastOrNull().orEmpty()
        }
        ttsManager.speakOfflineOrFallback(
            spokenText,
            ttsLocaleTag,
            settings.speakResponses,
            settings.speechRate,
            settings.speechPitch
        )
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
        NovaHaptics.play(
            context,
            if (outcome.succeeded) NovaHapticCue.CONFIRM else NovaHapticCue.ERROR,
            settings.hapticFeedbackEnabled
        )
        showOverlayBanner(outcome.responseText)
        ttsManager.speakOfflineOrFallback(
            outcome.responseText,
            lang.localeTag,
            settings.speakResponses,
            settings.speechRate,
            settings.speechPitch
        )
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
        showOverlayBanner(outcome.responseText)
        ttsManager.speakOfflineOrFallback(
            outcome.responseText,
            lang.localeTag,
            settings.speakResponses,
            settings.speechRate,
            settings.speechPitch
        )
    }

    suspend fun teachCorrectionFromHistory(originalHeard: String, correctedCommand: String) {
        val pair = NovaLocalToolsProcessor.extractCorrectionPair(originalHeard, correctedCommand)
        if (pair != null) {
            userDictionaryStore?.recordCorrection(pair.heard, pair.corrected)
        }
        val settings = preferences.current()
        processUtterance(correctedCommand, settings.activeSpeechLanguage, "Edited + Learned")
    }

    private suspend fun handleErrorResponse(msg: String, localeTag: String, speakEnabled: Boolean) {
        val settings = preferences.current()
        _state.value = _state.value.copy(
            engineState = if (_state.value.isServiceRunning) VoiceEngineState.WAKE_LISTENING else VoiceEngineState.IDLE,
            statusDetail = msg,
            lastResponse = msg,
            partialTranscript = ""
        )
        NovaHaptics.play(context, NovaHapticCue.ERROR, settings.hapticFeedbackEnabled)
        ttsManager.speakOfflineOrFallback(msg, localeTag, speakEnabled, settings.speechRate, settings.speechPitch)
    }
}
