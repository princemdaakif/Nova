package com.nova.aakif.voice

import com.nova.aakif.data.model.CommandConfig

sealed interface NovaIntent {
    data class OpenApp(val query: String) : NovaIntent
    data object ReopenLastApp : NovaIntent
    data object OpenLastContact : NovaIntent
    data class TapNumber(val number: Int) : NovaIntent
    data class LongPressNumber(val number: Int) : NovaIntent
    data class TapTarget(val query: String) : NovaIntent
    data class LongPressTarget(val query: String) : NovaIntent
    data class TypeText(val text: String, val targetNumber: Int? = null) : NovaIntent
    data class SearchInApp(val query: String) : NovaIntent
    data object ScrollDown : NovaIntent
    data object ScrollUp : NovaIntent
    data object SwipeLeft : NovaIntent
    data object SwipeRight : NovaIntent
    data object Back : NovaIntent
    data object Home : NovaIntent
    data object Recents : NovaIntent
    data object ShowNumbers : NovaIntent
    data object HideNumbers : NovaIntent
    data class CallContact(val contactQuery: String) : NovaIntent
    data class SendWhatsApp(val contactQuery: String, val message: String) : NovaIntent
    data class SendSms(val contactQuery: String, val message: String) : NovaIntent
    data class SetAlarm(val timeText: String) : NovaIntent
    data class ToggleTorch(val enable: Boolean) : NovaIntent
    data class AdjustVolume(val direction: VolumeDirection) : NovaIntent
    data class MediaControl(val action: MediaAction) : NovaIntent
    data object ConfirmYes : NovaIntent
    data object ConfirmNo : NovaIntent
    data class PickCandidate(val index: Int) : NovaIntent
    data class Unknown(val text: String) : NovaIntent
}

enum class VolumeDirection { UP, DOWN, MUTE }
enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS }

object CommandParser {

    fun parse(
        cleanedText: String,
        activeConfig: CommandConfig?,
        englishConfig: CommandConfig?,
        awaitingConfirmation: Boolean = false,
        awaitingChoiceCount: Int = 0
    ): NovaIntent {
        val text = cleanedText.trim()
        if (text.isEmpty()) return NovaIntent.Unknown("")

        val configs = listOfNotNull(activeConfig, englishConfig).distinctBy { it.languageCode }

        // 1. If awaiting confirmation, prioritize confirm_yes / confirm_no
        if (awaitingConfirmation) {
            if (matchesAnyExactOrPrefix(text, configs, "confirm_yes")) return NovaIntent.ConfirmYes
            if (matchesAnyExactOrPrefix(text, configs, "confirm_no")) return NovaIntent.ConfirmNo
        }

        // 2. If awaiting candidate selection ("1", "2", "option 1", etc.)
        if (awaitingChoiceCount > 0) {
            val number = extractNumber(text)
            if (number != null && number in 1..awaitingChoiceCount) {
                return NovaIntent.PickCandidate(number)
            }
            if (matchesAnyExactOrPrefix(text, configs, "confirm_no")) return NovaIntent.ConfirmNo
        }

        // 3. Exact or simple global commands
        if (matchesAnyExactOrContains(text, configs, "show_numbers")) return NovaIntent.ShowNumbers
        if (matchesAnyExactOrContains(text, configs, "hide_numbers")) return NovaIntent.HideNumbers
        if (matchesAnyExactOrContains(text, configs, "open_last_contact")) return NovaIntent.OpenLastContact
        if (matchesAnyExactOrContains(text, configs, "reopen_last_app")) return NovaIntent.ReopenLastApp
        if (matchesAnyExactOrContains(text, configs, "torch_on")) return NovaIntent.ToggleTorch(true)
        if (matchesAnyExactOrContains(text, configs, "torch_off")) return NovaIntent.ToggleTorch(false)
        if (matchesAnyExactOrContains(text, configs, "volume_up")) return NovaIntent.AdjustVolume(VolumeDirection.UP)
        if (matchesAnyExactOrContains(text, configs, "volume_down")) return NovaIntent.AdjustVolume(VolumeDirection.DOWN)
        if (matchesAnyExactOrContains(text, configs, "volume_mute")) return NovaIntent.AdjustVolume(VolumeDirection.MUTE)
        if (matchesAnyExactOrContains(text, configs, "scroll_down")) return NovaIntent.ScrollDown
        if (matchesAnyExactOrContains(text, configs, "scroll_up")) return NovaIntent.ScrollUp
        if (matchesAnyExactOrContains(text, configs, "swipe_left")) return NovaIntent.SwipeLeft
        if (matchesAnyExactOrContains(text, configs, "swipe_right")) return NovaIntent.SwipeRight
        if (matchesAnyExactOrContains(text, configs, "media_pause")) return NovaIntent.MediaControl(MediaAction.PAUSE)
        if (matchesAnyExactOrContains(text, configs, "media_next")) return NovaIntent.MediaControl(MediaAction.NEXT)
        if (matchesAnyExactOrContains(text, configs, "media_previous")) return NovaIntent.MediaControl(MediaAction.PREVIOUS)
        if (matchesAnyExactOrPrefix(text, configs, "back")) return NovaIntent.Back
        if (matchesAnyExactOrPrefix(text, configs, "home")) return NovaIntent.Home
        if (matchesAnyExactOrPrefix(text, configs, "recents")) return NovaIntent.Recents
        if (matchesAnyExactOrPrefix(text, configs, "confirm_yes")) return NovaIntent.ConfirmYes
        if (matchesAnyExactOrPrefix(text, configs, "confirm_no")) return NovaIntent.ConfirmNo

        // 4. Parameterized commands
        extractArgument(text, configs, "long_press")?.let { arg ->
            val num = extractNumber(arg)
            return if (num != null && arg.split(" ").size <= 2) {
                NovaIntent.LongPressNumber(num)
            } else if (arg.isNotEmpty()) {
                NovaIntent.LongPressTarget(arg)
            } else {
                NovaIntent.Unknown(text)
            }
        }

        extractArgument(text, configs, "tap")?.let { arg ->
            val num = extractNumber(arg)
            return if (num != null && arg.split(" ").size <= 2) {
                NovaIntent.TapNumber(num)
            } else if (arg.isNotEmpty()) {
                NovaIntent.TapTarget(arg)
            } else {
                NovaIntent.Unknown(text)
            }
        }

        extractArgument(text, configs, "type_text")?.let { arg ->
            if (arg.isNotEmpty()) {
                val fieldMatch = Regex("^(.*)\\s+(?:in|into|on)\\s+(?:number\\s+)?(\\d+)$", RegexOption.IGNORE_CASE)
                    .find(arg)
                return if (fieldMatch != null) {
                    NovaIntent.TypeText(
                        text = fieldMatch.groupValues[1].trim(),
                        targetNumber = fieldMatch.groupValues[2].toIntOrNull()
                    )
                } else {
                    NovaIntent.TypeText(text = arg)
                }
            }
        }

        extractArgument(text, configs, "search")?.let { arg ->
            if (arg.isNotEmpty()) return NovaIntent.SearchInApp(arg)
        }

        extractArgument(text, configs, "whatsapp")?.let { arg ->
            val (contact, msg) = splitRecipientAndMessage(arg)
            return NovaIntent.SendWhatsApp(contact, msg)
        }

        extractArgument(text, configs, "sms")?.let { arg ->
            val (contact, msg) = splitRecipientAndMessage(arg)
            return NovaIntent.SendSms(contact, msg)
        }

        extractArgument(text, configs, "call")?.let { arg ->
            if (arg.isNotEmpty()) return NovaIntent.CallContact(arg)
        }

        extractArgument(text, configs, "set_alarm")?.let { arg ->
            return NovaIntent.SetAlarm(arg)
        }

        extractArgument(text, configs, "open_app")?.let { arg ->
            if (arg.isNotEmpty()) return NovaIntent.OpenApp(arg)
        }

        if (matchesAnyExactOrContains(text, configs, "media_play")) {
            return NovaIntent.MediaControl(MediaAction.PLAY)
        }

        // Bare number if user says "5" while numbers are shown
        extractNumber(text)?.let { num ->
            if (text.trim().length <= 4) return NovaIntent.TapNumber(num)
        }

        return NovaIntent.Unknown(text)
    }

    private fun allKeywords(configs: List<CommandConfig>, key: String): List<String> =
        configs.flatMap { it.keywordsFor(key) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedByDescending { it.length }

    private fun matchesAnyExactOrPrefix(text: String, configs: List<CommandConfig>, key: String): Boolean {
        val lower = text.lowercase().trim()
        return allKeywords(configs, key).any { kw ->
            val k = kw.lowercase()
            lower == k || lower.startsWith("$k ")
        }
    }

    private fun matchesAnyExactOrContains(text: String, configs: List<CommandConfig>, key: String): Boolean {
        val lower = text.lowercase().trim()
        return allKeywords(configs, key).any { kw ->
            val k = kw.lowercase()
            lower == k || lower.contains(" $k") || lower.contains("$k ")
        }
    }

    private fun extractArgument(text: String, configs: List<CommandConfig>, key: String): String? {
        val lower = text.lowercase().trim()
        for (kw in allKeywords(configs, key)) {
            val k = kw.lowercase()
            // Prefix form: "open WhatsApp"
            if (lower == k) return ""
            if (lower.startsWith("$k ")) {
                return text.substring(kw.length).trim()
            }
            // Suffix SOV form common in Indian languages: "व्हाट्सएप खोलो", "राहुल को कॉल करो"
            if (lower.endsWith(" $k")) {
                return text.substring(0, text.length - kw.length)
                    .trim()
                    .removeSuffix(" को")
                    .removeSuffix(" से")
                    .removeSuffix(" पर")
                    .removeSuffix(" ला")
                    .removeSuffix(" ਨੂੰ")
                    .removeSuffix(" के")
                    .trim()
            }
        }
        return null
    }

    private fun splitRecipientAndMessage(arg: String): Pair<String, String> {
        val cleaned = arg.trim()
        val separators = listOf(" saying ", " message ", " text ", " that ", " को ", " से ", " की ", ":")
        for (sep in separators) {
            val idx = cleaned.indexOf(sep, ignoreCase = true)
            if (idx > 0) {
                val recipient = cleaned.substring(0, idx).trim()
                val msg = cleaned.substring(idx + sep.length).trim()
                return recipient to msg
            }
        }
        return cleaned to ""
    }

    fun extractNumber(text: String): Int? {
        val digitMatch = Regex("\\d+").find(text)
        if (digitMatch != null) return digitMatch.value.toIntOrNull()

        val wordNumbers = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
            "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
            "eleven" to 11, "twelve" to 12, "first" to 1, "second" to 2, "third" to 3,
            "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5,
            "छह" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10,
            "ஒன்று" to 1, "இரண்டு" to 2, "மூன்று" to 3, "நான்கு" to 4, "ஐந்து" to 5,
            "এক" to 1, "দুই" to 2, "তিন" to 3, "চার" to 4, "পাঁচ" to 5
        )
        val lower = text.lowercase()
        for ((word, value) in wordNumbers) {
            if (lower.split(Regex("\\s+")).contains(word)) return value
        }
        return null
    }
}
