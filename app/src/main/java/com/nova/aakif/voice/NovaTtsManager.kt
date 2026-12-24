package com.nova.aakif.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsStatus(
    val initialized: Boolean = false,
    val isSpeaking: Boolean = false,
    val missingVoiceForLanguage: String? = null,
    val lastSpokenText: String = "",
    val lastLocaleTag: String = "en-IN"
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
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = true)
                        }

                        override fun onDone(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _status.value = _status.value.copy(isSpeaking = false)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            _status.value = _status.value.copy(isSpeaking = false)
                        }
                    })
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

    fun speakOfflineOrFallback(
        text: String,
        localeTag: String,
        speakEnabled: Boolean,
        speechRate: Float = 1.0f,
        speechPitch: Float = 1.0f
    ): Boolean {
        if (text.isBlank()) return true
        val engine = tts
        val targetLocale = Locale.forLanguageTag(localeTag)
        if (!speakEnabled || engine == null || !_status.value.initialized) {
            _status.value = _status.value.copy(
                lastSpokenText = text,
                lastLocaleTag = localeTag,
                missingVoiceForLanguage = if (speakEnabled && engine == null) localeTag else null
            )
            return false
        }

        val voices = runCatching { engine.voices }.getOrNull()
        val offlineVoice = voices?.let { findOfflineVoice(it, targetLocale) }
        if (offlineVoice == null) {
            _status.value = _status.value.copy(
                missingVoiceForLanguage = localeTag,
                lastSpokenText = text,
                lastLocaleTag = localeTag
            )
            return false
        }

        _status.value = _status.value.copy(
            missingVoiceForLanguage = null,
            lastSpokenText = text,
            lastLocaleTag = localeTag
        )

        runCatching {
            engine.voice = offlineVoice
            engine.language = offlineVoice.locale
            engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.6f))
            engine.setPitch(speechPitch.coerceIn(0.7f, 1.4f))
            val params = Bundle()
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "nova_${System.currentTimeMillis()}")
        }
        return true
    }

    fun repeatLast(speechRate: Float = 1.0f, speechPitch: Float = 1.0f): Boolean {
        val last = _status.value.lastSpokenText
        if (last.isBlank()) return false
        return speakOfflineOrFallback(
            text = last,
            localeTag = _status.value.lastLocaleTag,
            speakEnabled = true,
            speechRate = speechRate,
            speechPitch = speechPitch
        )
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        _status.value = _status.value.copy(isSpeaking = false)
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
