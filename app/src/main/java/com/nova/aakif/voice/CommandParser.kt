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
    data object OpenPowerMenu : NovaIntent
    data object LockScreen : NovaIntent
    data object TakeScreenshot : NovaIntent
    data object OpenNotificationShade : NovaIntent
    data object OpenQuickSettings : NovaIntent
    data object ToggleSplitScreen : NovaIntent
    data class OpenCamera(val front: Boolean = false) : NovaIntent
    data class SetTimer(val durationText: String) : NovaIntent
    data object ReadBatteryLevel : NovaIntent
    data class ReadTimeAndDate(val dateOnly: Boolean = false) : NovaIntent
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
        val norm = MultilingualScriptHelper.normalizeText(text)
        val digitMatch = Regex("\\d+").find(norm)
        if (digitMatch != null) return digitMatch.value.toIntOrNull()

        val wordNumbers = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
            "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
            "eleven" to 11, "twelve" to 12, "first" to 1, "second" to 2, "third" to 3,
            "ek" to 1, "teen" to 3, "tin" to 3, "char" to 4, "chaar" to 4,
            "paanch" to 5, "panch" to 5, "chhe" to 6, "che" to 6,
            "saat" to 7, "sat" to 7, "aath" to 8, "nau" to 9, "das" to 10,
            "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5,
            "छह" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10,
            "ایک" to 1, "دو" to 2, "تین" to 3, "چار" to 4, "پانچ" to 5,
            "چھ" to 6, "سات" to 7, "آٹھ" to 8, "نو" to 9, "دس" to 10,
            "ஒன்று" to 1, "இரண்டு" to 2, "மூன்று" to 3, "நான்கு" to 4, "ஐந்து" to 5,
            "এক" to 1, "দুই" to 2, "তিন" to 3, "চার" to 4, "পাঁচ" to 5
        )
        val tokens = norm.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        // Only treat "do" as 2 when standalone or explicitly paired with "number"/"option"/"tap"
        if (tokens.size == 1 && tokens.first() == "do") return 2
        if (tokens.size == 2 && tokens[0] in setOf("number", "option", "tap") && tokens[1] == "do") return 2
        for (tok in tokens) {
            wordNumbers[tok]?.let { return it }
        }
        return null
    }

    fun isMultilingualConfirmYes(text: String): Boolean {
        val norm = MultilingualScriptHelper.normalizeText(text)
            .lowercase().trim().trim('.', ',', '!', '?')
        val yesWords = setOf(
            "yes", "yeah", "yep", "sure", "ok", "okay", "confirm", "send", "go ahead",
            "haan", "han", "ha", "haa", "ji", "ji haan", "ji bilkul", "bilkul",
            "theek hai", "thik hai", "theek", "thik",
            "bhej", "bhej do", "bhejdo", "bhej de", "bhejde", "bhej dal", "bhejdaal",
            "bhaj dal", "bhaj do", "kar do", "kardo", "kar dal", "kardal", "bhejo",
            "haan bhej", "han bhej", "haan bhej do", "haan kar do",
            "हाँ", "हां", "जी", "जी हाँ", "ठीक है", "भेज", "भेज दो", "भेज डाल", "कर दो",
            "ہاں", "جی", "جی ہاں", "ٹھیک ہے", "بالکل", "بھیج", "بھیج دو", "بھیج ڈال", "کر دو"
        )
        return norm in yesWords || yesWords.any { w -> w.length >= 4 && norm.startsWith("$w ") }
    }

    fun isMultilingualConfirmNo(text: String): Boolean {
        val norm = MultilingualScriptHelper.normalizeText(text)
            .lowercase().trim().trim('.', ',', '!', '?')
        val noWords = setOf(
            "no", "nope", "cancel", "stop", "don't", "dont", "abort", "never mind",
            "nahi", "na", "mat", "mat bhej", "mat bhejo", "ruko", "rehne do", "nahin",
            "chodo", "chhod do", "chhodo", "nahi chahiye", "band karo",
            "नहीं", "ना", "मत", "मत भेजो", "रुको", "कैंसल", "छोड़ दो", "रहने दो",
            "نہیں", "نا", "مت", "مت بھیجو", "رکو", "کینسل", "چھوڑ دو", "رہنے دو"
        )
        return norm in noWords || noWords.any { w -> w.length >= 4 && norm.startsWith("$w ") }
    }

    private fun parseSystemSettingIntent(rawText: String): NovaIntent? {
        val lower = MultilingualScriptHelper.normalizeText(rawText).lowercase().trim()

        // "open <setting> settings" / "<setting> settings kholo" / Urdu "سیٹنگز کھولو"
        val openSettingRegex = Regex("^(?:open|show|go to)\\s+(.+?)\\s+settings?$")
        openSettingRegex.find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && target != "quick") return NovaIntent.OpenSettingPage(target)
        }
        val openSettingSov = Regex("^(.+?)\\s+(?:settings?|सेटिंग्स|سیٹنگز)\\s+(?:kholo|khol|kholko|open\\s+karo|open|खोलो|खोल|کھولو|کھول)$")
        openSettingSov.find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && target != "quick") return NovaIntent.OpenSettingPage(target)
        }
        if (lower == "open settings" || lower == "settings" || lower == "settings kholo" ||
            lower == "सेटिंग्स खोलो" || lower == "سیٹنگز کھولو" || lower == "سیٹنگز"
        ) {
            return NovaIntent.OpenSettingPage("settings")
        }

        // Power menu / Restart / Reboot / Shutdown (Android opens native Power Menu safely without root)
        if (Regex("\\b(reboot|restart|power\\s*off|shut\\s*down|shutdown|switch\\s*off|power\\s*menu|turn\\s+off\\s+(?:the\\s+)?(?:phone|mobile|device))\\b").containsMatchIn(lower) ||
            lower.contains("phone band") || lower.contains("mobile band") ||
            lower.contains("रीबूट") || lower.contains("रीस्टार्ट") || lower.contains("पावर ऑफ") ||
            lower.contains("شٹ ڈاؤن") || lower.contains("ریبوٹ") || lower.contains("ری سٹارٹ") || lower.contains("ریسٹارٹ") || lower.contains("پاور آف")
        ) {
            return NovaIntent.OpenPowerMenu
        }

        // Lock screen
        if (Regex("\\b(lock\\s+(?:the\\s+)?(?:screen|phone|mobile|device)|screen\\s+lock|lock\\s+screen)\\b").containsMatchIn(lower) ||
            lower.contains("स्क्रीन लॉक") || lower.contains("फोन लॉक") ||
            lower.contains("اسکرین لاک") || lower.contains("فون لاک")
        ) {
            return NovaIntent.LockScreen
        }

        // Screenshot
        if (lower.contains("screenshot") || lower.contains("screen shot") ||
            lower.contains("स्क्रीनशॉट") || lower.contains("سکرین شاٹ") || lower.contains("اسکرین شاٹ")
        ) {
            return NovaIntent.TakeScreenshot
        }

        // Quick Settings / Control Center
        if (lower.contains("quick settings") || lower.contains("control center") || lower.contains("control panel") ||
            lower.contains("क्विक सेटिंग") || lower.contains("کوئیک سیٹنگ")
        ) {
            return NovaIntent.OpenQuickSettings
        }

        // Split screen
        if (lower.contains("split screen") || lower.contains("split-screen") || lower.contains("स्प्लिट स्क्रीन") || lower.contains("اسپلٹ اسکرین")) {
            return NovaIntent.ToggleSplitScreen
        }

        // Notification shade pull-down (distinct from "read notifications")
        if (Regex("\\b(open|show|pull\\s+down|expand)\\s+notifications?\\b").containsMatchIn(lower) ||
            lower.contains("notification shade") || lower.contains("notification panel") || lower.contains("notification bar")
        ) {
            return NovaIntent.OpenNotificationShade
        }

        // Battery level readout
        if (Regex("\\b(battery|charge|charging)\\b").containsMatchIn(lower) &&
            !lower.contains("saver") && !lower.contains("setting") ||
            lower.contains("बैटरी") || lower.contains("بیٹری")
        ) {
            return NovaIntent.ReadBatteryLevel
        }

        // Time / Date readout
        if (Regex("\\b(what\\s+time|current\\s+time|time\\s+kya|kitne\\s+baje|time\\s+please|time\\s+now)\\b").containsMatchIn(lower) ||
            lower == "time" || lower.contains("समय क्या") || lower.contains("وقت کیا")
        ) {
            return NovaIntent.ReadTimeAndDate(dateOnly = false)
        }
        if (Regex("\\b(what\\s+date|today'?s?\\s+date|aaj\\s+(?:kya|ki|ka)?\\s*date|aaj\\s+ki\\s+tarikh|aaj\\s+kya\\s+din)\\b").containsMatchIn(lower) ||
            lower == "date" || lower.contains("तारीख") || lower.contains("تاریخ")
        ) {
            return NovaIntent.ReadTimeAndDate(dateOnly = true)
        }

        // Timer
        if (lower.contains("timer") || lower.contains("टाइमर") || lower.contains("ٹائمر")) {
            return NovaIntent.SetTimer(rawText)
        }

        // Camera / Selfie
        if (Regex("\\b(selfie|front\\s+camera)\\b").containsMatchIn(lower) || lower.contains("सेल्फी") || lower.contains("سیلفی")) {
            return NovaIntent.OpenCamera(front = true)
        }
        if (Regex("\\b(take\\s+(?:a\\s+)?photo|take\\s+(?:a\\s+)?picture|click\\s+(?:a\\s+)?photo|photo\\s+khincho|photo\\s+lo)\\b").containsMatchIn(lower)) {
            return NovaIntent.OpenCamera(front = false)
        }

        // Torch / Flashlight direct fallback
        val hasTorchWord = lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light") ||
            lower.contains("टॉर्च") || lower.contains("फ्लैशलाइट") || lower.contains("ٹارچ") || lower.contains("فلیش لائٹ")
        if (hasTorchWord) {
            val turnOff = Regex("\\b(off|disable|band|bujha|bujhao|stop)\\b").containsMatchIn(lower) ||
                lower.contains("बंद") || lower.contains("بند")
            val turnOn = Regex("\\b(on|enable|chalu|jala|jalao|start)\\b").containsMatchIn(lower) ||
                lower.contains("चालू") || lower.contains("ऑन") || lower.contains("چالو") || lower.contains("آن")
            if (turnOff || turnOn) return NovaIntent.ToggleTorch(enable = !turnOff)
        }

        val isOffWord = Regex("\\b(off|disable|disconnect|stop|band)\\b").containsMatchIn(lower) ||
            lower.contains("बंद") || lower.contains("بند")
        val isOnWord = Regex("\\b(on|enable|connect|start|chalu)\\b").containsMatchIn(lower) ||
            lower.contains("चालू") || lower.contains("ऑन") || lower.contains("چالو") || lower.contains("آن")
        val isDownWord = lower.contains("down") || lower.contains("decrease") || lower.contains("lower") ||
            lower.contains("dim") || lower.contains("kam") || lower.contains("कम") || lower.contains("کم")
        val isUpWord = lower.contains("up") || lower.contains("increase") || lower.contains("higher") ||
            lower.contains("zyada") || lower.contains("badhao") || lower.contains("बढ़ाओ") ||
            lower.contains("ज्यादा") || lower.contains("زیادہ") || lower.contains("بڑھاؤ")

        // Brightness (EN / Roman HI-UR-Dakhni / Devanagari / Urdu script)
        if (lower.contains("brightness") || lower.contains("roshni") ||
            lower.contains("ब्राइटनेस") || lower.contains("रोशनी") ||
            lower.contains("روشنی") || lower.contains("برائٹنس")
        ) {
            val pct = extractNumber(lower)
            return when {
                pct != null -> NovaIntent.SetBrightnessPercent(pct.coerceIn(1, 100))
                lower.contains("max") || lower.contains("full") || lower.contains("100") -> NovaIntent.SetBrightnessPercent(100)
                lower.contains("min") || lower.contains("low") -> NovaIntent.SetBrightnessPercent(15)
                isUpWord -> NovaIntent.AdjustBrightness(up = true)
                isDownWord -> NovaIntent.AdjustBrightness(up = false)
                else -> NovaIntent.OpenSettingPage("display")
            }
        }

        // Volume percent / relative (EN / Roman HI-UR-Dakhni / Devanagari / Urdu script)
        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz") ||
            lower.contains("वॉल्यूम") || lower.contains("आवाज़") || lower.contains("आवाज") ||
            lower.contains("والیوم") || lower.contains("آواز")
        ) {
            extractNumber(lower)?.let { pct ->
                return NovaIntent.SetVolumePercent(pct.coerceIn(0, 100))
            }
            if (lower.contains("mute") || lower.contains("band") || lower.contains("बंद") || lower.contains("بند")) {
                return NovaIntent.AdjustVolume(VolumeDirection.MUTE)
            }
            if (isUpWord) return NovaIntent.AdjustVolume(VolumeDirection.UP)
            if (isDownWord) return NovaIntent.AdjustVolume(VolumeDirection.DOWN)
        }

        // Ringer / Silent / Vibrate / DND
        if (lower.contains("do not disturb") || lower.contains("dnd") || lower.contains("ڈی این ڈی")) {
            return NovaIntent.SetRingerMode(if (isOffWord) RingerTarget.DND_OFF else RingerTarget.DND_ON)
        }
        if (lower.contains("vibrate mode") || lower == "vibrate" || lower.contains("ringer vibrate") ||
            lower.contains("vibrate kar") || lower.contains("वाइब्रेट") || lower.contains("وائبریٹ")
        ) {
            return NovaIntent.SetRingerMode(RingerTarget.VIBRATE)
        }
        if (lower.contains("silent mode") || lower.contains("ringer silent") || lower.contains("silent kar") ||
            lower.contains("khamosh") || lower.contains("साइलेंट") || lower.contains("سائلنٹ") || lower.contains("خاموش")
        ) {
            return NovaIntent.SetRingerMode(RingerTarget.SILENT)
        }
        if (lower.contains("ring mode") || lower.contains("normal mode") || lower.contains("unmute ringer") ||
            lower.contains("sound on") || lower.contains("नॉर्मल मोड") || lower.contains("نارمل موڈ")
        ) {
            return NovaIntent.SetRingerMode(RingerTarget.NORMAL)
        }

        // Screen timeout
        if (lower.contains("screen timeout") || lower.contains("sleep timeout") ||
            lower.contains("स्क्रीन टाइमआउट") || lower.contains("اسکرین ٹائم آؤٹ")
        ) {
            val n = extractNumber(lower)
            if (n != null) {
                val seconds = if (lower.contains("min") || lower.contains("मिनट") || lower.contains("منٹ")) n * 60 else n
                return NovaIntent.SetScreenTimeout(seconds)
            }
            return NovaIntent.OpenSettingPage("display")
        }

        // Auto-rotate
        if (lower.contains("auto rotate") || lower.contains("auto-rotate") || lower.contains("rotation") ||
            lower.contains("रोटेशन") || lower.contains("روٹیشن")
        ) {
            val enable = !(isOffWord || lower.contains("lock"))
            return NovaIntent.SetAutoRotate(enable)
        }

        // Connectivity / Panel toggles (EN / Roman HI-UR-Dakhni / Devanagari / Urdu script)
        val enableWord = when {
            isOffWord -> false
            isOnWord -> true
            else -> null
        }
        if (enableWord != null) {
            when {
                lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("वाईफाई") ||
                    lower.contains("वाई-फाई") || lower.contains("وائی فائی") || lower.contains("وائیفائی") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.WIFI, enableWord)
                lower.contains("bluetooth") || lower.contains("ब्लूटूथ") || lower.contains("بلیو ٹوتھ") ||
                    lower.contains("بلوٹوتھ") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.BLUETOOTH, enableWord)
                lower.contains("mobile data") || lower.contains("cellular") || lower.contains("data") ||
                    lower.contains("मोबाइल डेटा") || lower.contains("موبائل ڈیٹا") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.MOBILE_DATA, enableWord)
                lower.contains("hotspot") || lower.contains("हॉटस्पॉट") || lower.contains("ہاٹ سپاٹ") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.HOTSPOT, enableWord)
                lower.contains("location") || lower.contains("gps") || lower.contains("लोकेशन") ||
                    lower.contains("لوکیشن") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.LOCATION, enableWord)
                lower.contains("airplane") || lower.contains("aeroplane") || lower.contains("flight mode") ||
                    lower.contains("एयरप्लेन") || lower.contains("ایئر پلین") || lower.contains("فلائٹ موڈ") ->
                    return NovaIntent.ToggleSystemSetting(SettingToggleTarget.AIRPLANE_MODE, enableWord)
            }
        }
        return null
    }
}
