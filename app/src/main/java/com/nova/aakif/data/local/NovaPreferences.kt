package com.nova.aakif.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nova.aakif.data.model.VoskVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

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
    val lastContactPhone: String = ""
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
    }

    val settingsFlow: Flow<NovaSettings> = context.novaDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val voskStr = prefs[Keys.VOSK_VARIANT] ?: VoskVariant.EN_IN.id
        val vosk = VoskVariant.entries.firstOrNull { it.id == voskStr } ?: VoskVariant.EN_IN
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
            lastContactPhone = prefs[Keys.LAST_CONTACT_PHONE] ?: ""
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
        context.novaDataStore.edit { it[Keys.WAKE_WORD] = cleaned }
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
}
