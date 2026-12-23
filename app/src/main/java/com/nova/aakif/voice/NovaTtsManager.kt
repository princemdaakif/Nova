package com.nova.aakif.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsStatus(
    val initialized: Boolean = false,
    val missingVoiceForLanguage: String? = null,
    val lastSpokenText: String = ""
)

class NovaTtsManager(private val context: Context) {

    private var tts: TextToSpeech? = null

    private val _status = MutableStateFlow(TtsStatus())
    val status: StateFlow<TtsStatus> = _status.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { result ->
                if (result == TextToSpeech.SUCCESS) {
                    _status.value = _status.value.copy(initialized = true)
                }
            }
        }
    }

    fun hasOfflineVoice(localeTag: String): Boolean {
        val engine = tts ?: return false
        if (!_status.value.initialized) return false
        val targetLocale = Locale.forLanguageTag(localeTag)
        val voices = runCatching { engine.voices }.getOrNull() ?: return false
        return findOfflineVoice(voices, targetLocale) != null
    }

    fun speakOfflineOrFallback(text: String, localeTag: String, speakEnabled: Boolean): Boolean {
        if (text.isBlank()) return true
        val engine = tts
        val targetLocale = Locale.forLanguageTag(localeTag)
        if (!speakEnabled || engine == null || !_status.value.initialized) {
            _status.value = _status.value.copy(
                lastSpokenText = text,
                missingVoiceForLanguage = if (speakEnabled && engine == null) localeTag else null
            )
            return false
        }

        val voices = runCatching { engine.voices }.getOrNull()
        val offlineVoice = voices?.let { findOfflineVoice(it, targetLocale) }
        if (offlineVoice == null) {
            // Try English offline voice fallback ONLY if target was already English, otherwise inform missing voice
            _status.value = _status.value.copy(
                missingVoiceForLanguage = localeTag,
                lastSpokenText = text
            )
            return false
        }

        _status.value = _status.value.copy(
            missingVoiceForLanguage = null,
            lastSpokenText = text
        )

        runCatching {
            engine.voice = offlineVoice
            engine.language = offlineVoice.locale
            val params = Bundle()
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "nova_${System.currentTimeMillis()}")
        }
        return true
    }

    private fun findOfflineVoice(voices: Set<Voice>, target: Locale): Voice? {
        val offlineVoices = voices.filter { !it.isNetworkConnectionRequired }
        return offlineVoices.firstOrNull {
            it.locale.language.equals(target.language, ignoreCase = true) &&
                it.locale.country.equals(target.country, ignoreCase = true)
        } ?: offlineVoices.firstOrNull {
            it.locale.language.equals(target.language, ignoreCase = true)
        }
    }

    fun dismissMissingVoicePrompt() {
        _status.value = _status.value.copy(missingVoiceForLanguage = null)
    }

    fun openInstallTtsVoiceIntent(): Intent {
        val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canResolve = installIntent.resolveActivity(context.packageManager) != null
        return if (canResolve) {
            installIntent
        } else {
            Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun shutdown() {
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }
}
