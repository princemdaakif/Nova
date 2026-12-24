package com.nova.aakif.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nova.aakif.data.model.MixedAsrModelVariant
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.model.VoskVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK, HIGH_CONTRAST_DARK, HIGH_CONTRAST_LIGHT }

data class NovaSettings(
    val activeSpeechLanguage: String = "en",
    val uiLanguage: String = "en",
    val wakeWord: String = "Hey Nova",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val startOnBoot: Boolean = true,
    val voskVariant: VoskVariant = VoskVariant.EN_IN,
    val onboardingCompleted: Boolean = false,
    val speakResponses: Boolean = true,
    val lastAppPackage: String = "",
    val lastAppName: String = "",
    val lastContactName: String = "",
    val lastContactPhone: String = "",
    // My Voice Only (Speaker Verification)
    val voiceLockEnabled: Boolean = false,
    val voiceLockStrictness: Float = 0.65f,
    val speakerModelVariant: SpeakerModelVariant = SpeakerModelVariant.WESPEAKER_RESNET34,
    val voiceProfileNeedsReenroll: Boolean = false,
    // Speech & Speed (VAD)
    val vadSensitivity: Float = 0.50f,
    val pauseTimeoutMs: Long = 1500L,
    // Mixed Language & Optional On-Device Gemma
    val mixedAsrVariant: MixedAsrModelVariant = MixedAsrModelVariant.HINGLISH_SWIFT,
    val gemmaEnabled: Boolean = false,
    val gemmaModelPath: String = "",
    // In-App GitHub Updates
    val autoUpdateEnabled: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val lastNotifiedVersion: String = "",
    // Continuous Listening Session
    val continuousSessionEnabled: Boolean = true,
    val sessionTimeoutSeconds: Int = 30,
    // Accessibility & Voice Feedback Controls
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val hapticFeedbackEnabled: Boolean = true,
    val audioChimesEnabled: Boolean = true,
    val verboseAnnouncements: Boolean = true,
    val largeTouchControls: Boolean = false,
    val screenReaderHelpersEnabled: Boolean = true
)

class NovaPreferences(private val context: Context) {
    private object Keys {
        val ACTIVE_SPEECH_LANG = stringPreferencesKey("active_speech_lang")
        val UI_LANG = stringPreferencesKey("ui_lang")
        val WAKE_WORD = stringPreferencesKey("wake_word")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val VOSK_VARIANT = stringPreferencesKey("vosk_variant")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val SPEAK_RESPONSES = booleanPreferencesKey("speak_responses")
        val LAST_APP_PKG = stringPreferencesKey("last_app_pkg")
        val LAST_APP_NAME = stringPreferencesKey("last_app_name")
        val LAST_CONTACT_NAME = stringPreferencesKey("last_contact_name")
        val LAST_CONTACT_PHONE = stringPreferencesKey("last_contact_phone")
        val VOICE_LOCK_ENABLED = booleanPreferencesKey("voice_lock_enabled")
        val VOICE_LOCK_STRICTNESS = floatPreferencesKey("voice_lock_strictness")
        val SPEAKER_MODEL_VARIANT = stringPreferencesKey("speaker_model_variant")
        val VOICE_PROFILE_NEEDS_REENROLL = booleanPreferencesKey("voice_profile_needs_reenroll")
        val VAD_SENSITIVITY = floatPreferencesKey("vad_sensitivity")
        val PAUSE_TIMEOUT_MS = longPreferencesKey("pause_timeout_ms")
        val MIXED_ASR_VARIANT = stringPreferencesKey("mixed_asr_variant")
        val GEMMA_ENABLED = booleanPreferencesKey("gemma_enabled")
        val GEMMA_MODEL_PATH = stringPreferencesKey("gemma_model_path")
        val AUTO_UPDATE_ENABLED = booleanPreferencesKey("auto_update_enabled")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val LAST_NOTIFIED_VERSION = stringPreferencesKey("last_notified_version")
        val CONTINUOUS_SESSION_ENABLED = booleanPreferencesKey("continuous_session_enabled")
        val SESSION_TIMEOUT_SECONDS = androidx.datastore.preferences.core.intPreferencesKey("session_timeout_seconds")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val AUDIO_CHIMES_ENABLED = booleanPreferencesKey("audio_chimes_enabled")
        val VERBOSE_ANNOUNCEMENTS = booleanPreferencesKey("verbose_announcements")
        val LARGE_TOUCH_CONTROLS = booleanPreferencesKey("large_touch_controls")
        val SCREEN_READER_HELPERS_ENABLED = booleanPreferencesKey("screen_reader_helpers_enabled")
    }

    val settingsFlow: Flow<NovaSettings> = context.novaDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val voskStr = prefs[Keys.VOSK_VARIANT] ?: VoskVariant.EN_IN.id
        val vosk = VoskVariant.entries.firstOrNull { it.id == voskStr } ?: VoskVariant.EN_IN
        val spkStr = prefs[Keys.SPEAKER_MODEL_VARIANT] ?: SpeakerModelVariant.WESPEAKER_RESNET34.id
        val spk = SpeakerModelVariant.entries.firstOrNull { it.id == spkStr }
            ?: SpeakerModelVariant.WESPEAKER_RESNET34
        val mixedStr = prefs[Keys.MIXED_ASR_VARIANT] ?: MixedAsrModelVariant.HINGLISH_SWIFT.id
        val mixedVariant = MixedAsrModelVariant.entries.firstOrNull { it.id == mixedStr }
            ?: MixedAsrModelVariant.HINGLISH_SWIFT
        NovaSettings(
            activeSpeechLanguage = prefs[Keys.ACTIVE_SPEECH_LANG] ?: "en",
            uiLanguage = prefs[Keys.UI_LANG] ?: "en",
            wakeWord = prefs[Keys.WAKE_WORD] ?: "Hey Nova",
            themeMode = theme,
            startOnBoot = prefs[Keys.START_ON_BOOT] ?: true,
            voskVariant = vosk,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            speakResponses = prefs[Keys.SPEAK_RESPONSES] ?: true,
            lastAppPackage = prefs[Keys.LAST_APP_PKG] ?: "",
            lastAppName = prefs[Keys.LAST_APP_NAME] ?: "",
            lastContactName = prefs[Keys.LAST_CONTACT_NAME] ?: "",
            lastContactPhone = prefs[Keys.LAST_CONTACT_PHONE] ?: "",
            voiceLockEnabled = prefs[Keys.VOICE_LOCK_ENABLED] ?: false,
            voiceLockStrictness = (prefs[Keys.VOICE_LOCK_STRICTNESS] ?: 0.65f).coerceIn(0.35f, 0.90f),
            speakerModelVariant = spk,
            voiceProfileNeedsReenroll = prefs[Keys.VOICE_PROFILE_NEEDS_REENROLL] ?: false,
            vadSensitivity = (prefs[Keys.VAD_SENSITIVITY] ?: 0.50f).coerceIn(0.15f, 0.90f),
            pauseTimeoutMs = (prefs[Keys.PAUSE_TIMEOUT_MS] ?: 1500L).coerceIn(800L, 3500L),
            mixedAsrVariant = mixedVariant,
            gemmaEnabled = prefs[Keys.GEMMA_ENABLED] ?: false,
            gemmaModelPath = prefs[Keys.GEMMA_MODEL_PATH] ?: "",
            autoUpdateEnabled = prefs[Keys.AUTO_UPDATE_ENABLED] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            lastNotifiedVersion = prefs[Keys.LAST_NOTIFIED_VERSION] ?: "",
            continuousSessionEnabled = prefs[Keys.CONTINUOUS_SESSION_ENABLED] ?: true,
            sessionTimeoutSeconds = (prefs[Keys.SESSION_TIMEOUT_SECONDS] ?: 30).coerceIn(10, 120),
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.6f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.7f, 1.4f),
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK_ENABLED] ?: true,
            audioChimesEnabled = prefs[Keys.AUDIO_CHIMES_ENABLED] ?: true,
            verboseAnnouncements = prefs[Keys.VERBOSE_ANNOUNCEMENTS] ?: true,
            largeTouchControls = prefs[Keys.LARGE_TOUCH_CONTROLS] ?: false,
            screenReaderHelpersEnabled = prefs[Keys.SCREEN_READER_HELPERS_ENABLED] ?: true
        )
    }

    suspend fun current(): NovaSettings = settingsFlow.first()

    suspend fun setActiveSpeechLanguage(code: String) {
        context.novaDataStore.edit { it[Keys.ACTIVE_SPEECH_LANG] = code }
    }

    suspend fun setUiLanguage(code: String) {
        context.novaDataStore.edit { it[Keys.UI_LANG] = code }
    }

    suspend fun setWakeWord(phrase: String) {
        val cleaned = phrase.trim().ifEmpty { "Hey Nova" }
        context.novaDataStore.edit { prefs ->
            val old = prefs[Keys.WAKE_WORD] ?: "Hey Nova"
            prefs[Keys.WAKE_WORD] = cleaned
            if (!old.equals(cleaned, ignoreCase = true)) {
                prefs[Keys.VOICE_PROFILE_NEEDS_REENROLL] = true
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.novaDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setStartOnBoot(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.START_ON_BOOT] = enabled }
    }

    suspend fun setVoskVariant(variant: VoskVariant) {
        context.novaDataStore.edit { it[Keys.VOSK_VARIANT] = variant.id }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.novaDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setSpeakResponses(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.SPEAK_RESPONSES] = enabled }
    }

    suspend fun rememberLastApp(packageName: String, appName: String) {
        context.novaDataStore.edit {
            it[Keys.LAST_APP_PKG] = packageName
            it[Keys.LAST_APP_NAME] = appName
        }
    }

    suspend fun rememberLastContact(name: String, phone: String) {
        context.novaDataStore.edit {
            it[Keys.LAST_CONTACT_NAME] = name
            it[Keys.LAST_CONTACT_PHONE] = phone
        }
    }

    suspend fun setVoiceLockEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.VOICE_LOCK_ENABLED] = enabled }
    }

    suspend fun setVoiceLockStrictness(strictness: Float) {
        context.novaDataStore.edit { it[Keys.VOICE_LOCK_STRICTNESS] = strictness.coerceIn(0.35f, 0.90f) }
    }

    suspend fun setSpeakerModelVariant(variant: SpeakerModelVariant) {
        context.novaDataStore.edit { it[Keys.SPEAKER_MODEL_VARIANT] = variant.id }
    }

    suspend fun setVoiceProfileNeedsReenroll(needs: Boolean) {
        context.novaDataStore.edit { it[Keys.VOICE_PROFILE_NEEDS_REENROLL] = needs }
    }

    suspend fun setVadSensitivity(sensitivity: Float) {
        context.novaDataStore.edit { it[Keys.VAD_SENSITIVITY] = sensitivity.coerceIn(0.15f, 0.90f) }
    }

    suspend fun setPauseTimeoutMs(timeoutMs: Long) {
        context.novaDataStore.edit { it[Keys.PAUSE_TIMEOUT_MS] = timeoutMs.coerceIn(800L, 3500L) }
    }

    suspend fun setMixedAsrVariant(variant: MixedAsrModelVariant) {
        context.novaDataStore.edit { it[Keys.MIXED_ASR_VARIANT] = variant.id }
    }

    suspend fun setGemmaEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.GEMMA_ENABLED] = enabled }
    }

    suspend fun setGemmaModelPath(path: String) {
        context.novaDataStore.edit { it[Keys.GEMMA_MODEL_PATH] = path.trim() }
    }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.AUTO_UPDATE_ENABLED] = enabled }
    }

    suspend fun setLastUpdateCheckMs(ms: Long) {
        context.novaDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = ms }
    }

    suspend fun setLastNotifiedVersion(version: String) {
        context.novaDataStore.edit { it[Keys.LAST_NOTIFIED_VERSION] = version }
    }

    suspend fun setContinuousSessionEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.CONTINUOUS_SESSION_ENABLED] = enabled }
    }

    suspend fun setSessionTimeoutSeconds(seconds: Int) {
        context.novaDataStore.edit { it[Keys.SESSION_TIMEOUT_SECONDS] = seconds.coerceIn(10, 120) }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.novaDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.novaDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.7f, 1.4f) }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.HAPTIC_FEEDBACK_ENABLED] = enabled }
    }

    suspend fun setAudioChimesEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.AUDIO_CHIMES_ENABLED] = enabled }
    }

    suspend fun setVerboseAnnouncements(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.VERBOSE_ANNOUNCEMENTS] = enabled }
    }

    suspend fun setLargeTouchControls(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.LARGE_TOUCH_CONTROLS] = enabled }
    }

    suspend fun setScreenReaderHelpersEnabled(enabled: Boolean) {
        context.novaDataStore.edit { it[Keys.SCREEN_READER_HELPERS_ENABLED] = enabled }
    }
}
