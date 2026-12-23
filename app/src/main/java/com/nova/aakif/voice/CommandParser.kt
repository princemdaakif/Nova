package com.nova.aakif.voice

import com.nova.aakif.actions.RingerTarget
import com.nova.aakif.actions.SettingToggleTarget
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
    data class SetVolumePercent(val percent: Int) : NovaIntent
    data class SetBrightnessPercent(val percent: Int) : NovaIntent
    data class AdjustBrightness(val up: Boolean) : NovaIntent
    data class SetRingerMode(val target: RingerTarget) : NovaIntent
    data class SetScreenTimeout(val seconds: Int) : NovaIntent
    data class SetAutoRotate(val enable: Boolean) : NovaIntent
    data class ToggleSystemSetting(val target: SettingToggleTarget, val enable: Boolean) : NovaIntent
    data class OpenSettingPage(val query: String) : NovaIntent
    data class OpenChatByName(val contactQuery: String) : NovaIntent
    data class ReadLatestMessage(val contactQuery: String? = null) : NovaIntent
    data class DraftReply(val messageText: String, val contactQuery: String? = null) : NovaIntent
    data class ShareLatestPhoto(val contactQuery: String) : NovaIntent
    data class ReadNotifications(val appQuery: String? = null) : NovaIntent
    data class SaveNote(val text: String) : NovaIntent
    data object ReadNotes : NovaIntent
    data class CreateReminder(val text: String, val timeHint: String) : NovaIntent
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

        // 1. If awaiting confirmation, prioritize confirm_yes / confirm_no (including Hindi/Urdu/Dakhni)
        if (awaitingConfirmation) {
            if (isMultilingualConfirmYes(text) || matchesAnyExactOrPrefix(text, configs, "confirm_yes")) {
                return NovaIntent.ConfirmYes
            }
            if (isMultilingualConfirmNo(text) || matchesAnyExactOrPrefix(text, configs, "confirm_no")) {
                return NovaIntent.ConfirmNo
            }
        }

        // 2. If awaiting candidate selection ("1", "2", "option 1", etc.)
        if (awaitingChoiceCount > 0) {
            val number = extractNumber(text)
            if (number != null && number in 1..awaitingChoiceCount) {
                return NovaIntent.PickCandidate(number)
            }
            if (matchesAnyExactOrPrefix(text, configs, "confirm_no")) return NovaIntent.ConfirmNo
        }

        // 3. Exact or simple global commands + fast-path system settings
        parseSystemSettingIntent(text)?.let { return it }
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
        if (isMultilingualConfirmYes(text) || matchesAnyExactOrPrefix(text, configs, "confirm_yes")) return NovaIntent.ConfirmYes
        if (isMultilingualConfirmNo(text) || matchesAnyExactOrPrefix(text, configs, "confirm_no")) return NovaIntent.ConfirmNo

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

    fun isMultilingualConfirmYes(text: String): Boolean {
        val norm = text.lowercase().trim().trim('.', ',', '!', '?', '।', '۔')
        val yesWords = setOf(
            "yes", "yeah", "yep", "sure", "ok", "okay", "confirm", "send", "go ahead",
            "haan", "han", "ha", "haa", "ji", "ji haan", "bhej", "bhej do", "bhej dal",
            "bhaj dal", "kar do", "kardo", "bhejo", "हाँ", "हां", "जी", "भेज", "भेज दो",
            "ہاں", "جی", "بھیج", "بھیج دو", "ٹھیک ہے"
        )
        return norm in yesWords || yesWords.any { w -> w.length >= 4 && norm.startsWith("$w ") }
    }

    fun isMultilingualConfirmNo(text: String): Boolean {
        val norm = text.lowercase().trim().trim('.', ',', '!', '?', '।', '۔')
        val noWords = setOf(
            "no", "nope", "cancel", "stop", "don't", "dont", "abort", "never mind",
            "nahi", "na", "mat", "mat bhej", "ruko", "rehne do", "nahin", "chodo",
            "नहीं", "ना", "मत", "रुको", "कैंसल", "نہیں", "مت", "رکو"
        )
        return norm in noWords || noWords.any { w -> w.length >= 4 && norm.startsWith("$w ") }
    }

    private fun parseSystemSettingIntent(rawText: String): NovaIntent? {
        val lower = rawText.lowercase().trim()

        // "open <setting> settings"
        val openSettingRegex = Regex("^(?:open|show|go to)\\s+(.+?)\\s+settings?$")
        openSettingRegex.find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return NovaIntent.OpenSettingPage(target)
        }
        if (lower == "open settings" || lower == "settings" || lower == "सेटिंग्स खोलो") {
            return NovaIntent.OpenSettingPage("settings")
        }

        // Brightness
        if (lower.contains("brightness") || lower.contains("ब्राइटनेस") || lower.contains("रोशनी")) {
            val pct = extractNumber(lower)
            return when {
                pct != null -> NovaIntent.SetBrightnessPercent(pct)
                lower.contains("max") || lower.contains("full") || lower.contains("100") -> NovaIntent.SetBrightnessPercent(100)
                lower.contains("min") || lower.contains("low") -> NovaIntent.SetBrightnessPercent(15)
                lower.contains("up") || lower.contains("increase") || lower.contains("higher") || lower.contains("बढ़ाओ") ->
                    NovaIntent.AdjustBrightness(up = true)
                lower.contains("down") || lower.contains("decrease") || lower.contains("lower") || lower.contains("कम") ->
                    NovaIntent.AdjustBrightness(up = false)
                else -> NovaIntent.OpenSettingPage("display")
            }
        }

        // Volume percent
        if (lower.contains("volume") || lower.contains("वॉल्यूम")) {
            extractNumber(lower)?.let { pct ->
                return NovaIntent.SetVolumePercent(pct.coerceIn(0, 100))
            }
        }

        // Ringer / Silent / Vibrate / DND
        if (lower.contains("do not disturb") || lower.contains("dnd")) {
            val off = lower.contains("off") || lower.contains("disable") || lower.contains("बंद")
            return NovaIntent.SetRingerMode(if (off) RingerTarget.DND_OFF else RingerTarget.DND_ON)
        }
        if (lower.contains("vibrate mode") || lower == "vibrate" || lower.contains("ringer vibrate") || lower.contains("वाइब्रेट")) {
            return NovaIntent.SetRingerMode(RingerTarget.VIBRATE)
        }
        if (lower.contains("silent mode") || lower.contains("ringer silent") || lower.contains("साइलेंट")) {
            return NovaIntent.SetRingerMode(RingerTarget.SILENT)
        }
        if (lower.contains("ring mode") || lower.contains("normal mode") || lower.contains("unmute ringer") || lower.contains("sound on")) {
            return NovaIntent.SetRingerMode(RingerTarget.NORMAL)
        }

        // Screen timeout
        if (lower.contains("screen timeout") || lower.contains("sleep timeout") || lower.contains("स्क्रीन टाइमआउट")) {
            val n = extractNumber(lower)
            if (n != null) {
                val seconds = if (lower.contains("min") || lower.contains("मिनट")) n * 60 else n
                return NovaIntent.SetScreenTimeout(seconds)
            }
            return NovaIntent.OpenSettingPage("display")
        }

        // Auto-rotate
        if (lower.contains("auto rotate") || lower.contains("auto-rotate") || lower.contains("rotation")) {
            val enable = !(lower.contains("off") || lower.contains("disable") || lower.contains("lock") || lower.contains("बंद"))
            return NovaIntent.SetAutoRotate(enable)
        }

        // Connectivity / Panel toggles
        val enableWord = when {
            Regex("\\b(off|disable|disconnect|stop)\\b").containsMatchIn(lower) || lower.contains("बंद") -> false
            Regex("\\b(on|enable|connect|start)\\b").containsMatchIn(lower) ||
                lower.contains("चालू") || lower.contains("ऑन") -> true
            else -> null
        }
        if (enableWord != null) {
            when {
                lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("वाईफाई") || lower.contains("वाई-फाई") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.WIFI, enableWord)
                lower.contains("bluetooth") || lower.contains("ब्लूटूथ") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.BLUETOOTH, enableWord)
                lower.contains("mobile data") || lower.contains("cellular") || lower.contains("मोबाइल डेटा") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.MOBILE_DATA, enableWord)
                lower.contains("hotspot") || lower.contains("हॉटस्पॉट") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.HOTSPOT, enableWord)
                lower.contains("location") || lower.contains("gps") || lower.contains("लोकेशन") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.LOCATION, enableWord)
                lower.contains("airplane") || lower.contains("aeroplane") || lower.contains("flight mode") || lower.contains("एयरप्लेन") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.AIRPLANE_MODE, enableWord)
            }
        }
        return null
    }
}
