package com.nova.aakif.voice

/**
 * Pure JVM helper for continuous conversation sessions:
 * - Splits single-sentence wake+command ("Nova, WhatsApp kholo") without waiting for a beep.
 * - Detects session end phrases ("bas", "stop", "band karo").
 * - Determines which intents keep the active follow-up session open.
 * - Detects bare send requests ("bhej do", "send it") so Nova confirms before tapping Send.
 */
object ContinuousSessionHelper {

    private val sessionEndPhrases = setOf(
        "bas", "bus", "stop", "band karo", "band kar", "band", "ruko", "chup",
        "stop listening", "end session", "close session", "bye", "exit", "that's all",
        "thats all", "done", "shukriya bas", "bas karo",
        "बस", "बंद करो", "बंद", "रुको", "चुप",
        "بس", "بند کرو", "بند", "رکو"
    )

    private val bareSendPhrases = setOf(
        "bhej", "bhej do", "bhej dal", "bhaj dal", "bhaj do", "bhejo",
        "send", "send it", "send karo", "send kar", "send message",
        "भेज", "भेज दो", "भेजो", "भेज डाल",
        "بھیج", "بھیج دو"
    )

    private val muteMicPhrases = setOf(
        "mute", "mute mic", "mute microphone", "mic mute", "pause mic",
        "pause listening", "mic band karo", "mic band", "mute karo",
        "माइक म्यूट", "माइक बंद करो", "माइक बंद",
        "مائیک میوٹ", "مائیک بند کرو"
    )

    private val unmuteMicPhrases = setOf(
        "unmute", "unmute mic", "unmute microphone", "mic unmute", "resume mic",
        "resume listening", "mic chalu karo", "mic chalu", "unmute karo",
        "माइक अनम्यूट", "माइक चालू करो", "माइक चालू",
        "مائیک ان میوٹ", "مائیک چالو کرو"
    )

    /**
     * Checks if the utterance begins with the configured wake phrase (e.g. "Hey Nova")
     * or its core name ("Nova"). Returns Pair(matchedWake, remainderCommand).
     */
    fun extractWakeAndCommand(rawUtterance: String, configuredWakePhrase: String): Pair<Boolean, String> {
        val trimmed = rawUtterance.trim()
        if (trimmed.isEmpty()) return false to ""

        val wakeCandidates = buildWakeCandidates(configuredWakePhrase)
        for (wake in wakeCandidates) {
            val regex = Regex("^${Regex.escape(wake)}(?:[\\s,.:;!?\\-—]+|$)(.*)$", RegexOption.IGNORE_CASE)
            val m = regex.find(trimmed)
            if (m != null) {
                val remainder = m.groupValues[1]
                    .trim()
                    .trimStart(',', '.', ':', ';', '-', '—', '!')
                    .trim()
                return true to remainder
            }
        }
        return false to trimmed
    }

    /**
     * Flexible wake-word matcher for live Vosk partials/finals: matches the configured wake
     * phrase (or common phonetic Vosk variants for "Nova") even if preceded by noise words
     * like "uh hey nova" or "okay nova".
     */
    fun findWakeInUtterance(
        rawUtterance: String,
        configuredWakePhrase: String,
        precompiledRegexes: List<Regex>? = null
    ): Pair<Boolean, String> {
        val trimmed = rawUtterance.trim()
        if (trimmed.isEmpty()) return false to ""

        val regexes = precompiledRegexes ?: buildWakeRegexes(configuredWakePhrase)
        for (regex in regexes) {
            val match = regex.find(trimmed)
            if (match != null) {
                val remainder = trimmed.substring(match.range.last + 1)
                    .trim()
                    .trimStart(',', '.', ':', ';', '-', '—', '!')
                    .trim()
                return true to remainder
            }
        }
        return false to ""
    }

    /**
     * Precompiles word-boundary wake regexes once outside the audio loop to avoid per-frame allocations.
     */
    fun buildWakeRegexes(configuredWakePhrase: String): List<Regex> {
        return buildWakeCandidates(configuredWakePhrase).map { wake ->
            Regex("(?:^|[\\s,.:;!?\\-—]+)${Regex.escape(wake)}(?:[\\s,.:;!?\\-—]+|$)", RegexOption.IGNORE_CASE)
        }
    }

    /**
     * Returns wake phrase variants sorted longest-first, e.g. for "Hey Nova":
     * ["hey nova", "ok nova", "hi nova", "he nova", "nova", "noah", "novah", "nowa", "ओके नोवा", "नोवा", "نووا"].
     */
    fun buildWakeCandidates(configuredWakePhrase: String): List<String> {
        val clean = configuredWakePhrase.trim().lowercase().replace(Regex("\\s+"), " ")
        val list = mutableListOf<String>()
        if (clean.isNotEmpty()) list.add(clean)
        val tokens = clean.split(" ").filter { it.isNotBlank() }
        if (tokens.size >= 2) {
            val last = tokens.last()
            if (last.length >= 3) list.add(last)
        }
        if (clean.contains("nova")) {
            list.add("hey nova")
            list.add("ok nova")
            list.add("okay nova")
            list.add("hi nova")
            list.add("he nova")
            list.add("hey noah")
            list.add("ok noah")
            list.add("hey nora")
            list.add("henova")
            list.add("inova")
            list.add("nova")
            list.add("novah")
            list.add("nowa")
            list.add("noah")
            list.add("nover")
            list.add("nora")
            list.add("no va")
            list.add("नोवा")
            list.add("نووا")
        }
        return list.distinct().sortedByDescending { it.length }
    }

    fun isSessionEndPhrase(utterance: String): Boolean {
        val norm = utterance.lowercase()
            .trim()
            .trim('.', ',', '!', '?', '।', '۔')
            .replace(Regex("\\s+"), " ")
        if (norm.isEmpty()) return false
        return norm in sessionEndPhrases ||
            norm.endsWith(" bas") ||
            norm.endsWith(" band karo")
    }

    fun isBareSendCommand(utterance: String): Boolean {
        val norm = utterance.lowercase()
            .trim()
            .trim('.', ',', '!', '?', '।', '۔')
            .replace(Regex("\\s+"), " ")
        return norm in bareSendPhrases
    }

    fun isMuteMicPhrase(utterance: String): Boolean {
        val norm = utterance.lowercase()
            .trim()
            .trim('.', ',', '!', '?', '।', '۔')
            .replace(Regex("\\s+"), " ")
        return norm in muteMicPhrases
    }

    fun isUnmuteMicPhrase(utterance: String): Boolean {
        val norm = utterance.lowercase()
            .trim()
            .trim('.', ',', '!', '?', '।', '۔')
            .replace(Regex("\\s+"), " ")
        return norm in unmuteMicPhrases
    }

    fun shouldKeepSessionOpenAfter(intent: NovaIntent): Boolean = when (intent) {
        is NovaIntent.OpenApp,
        is NovaIntent.ReopenLastApp,
        is NovaIntent.OpenLastContact,
        is NovaIntent.OpenChatByName,
        is NovaIntent.ReadLatestMessage,
        is NovaIntent.DraftReply,
        is NovaIntent.TypeText,
        is NovaIntent.SearchInApp,
        is NovaIntent.ShowNumbers,
        is NovaIntent.TapNumber,
        is NovaIntent.TapTarget,
        is NovaIntent.LongPressNumber,
        is NovaIntent.LongPressTarget,
        NovaIntent.ScrollDown,
        NovaIntent.ScrollUp,
        NovaIntent.SwipeLeft,
        NovaIntent.SwipeRight,
        is NovaIntent.SendWhatsApp,
        is NovaIntent.SendSms,
        is NovaIntent.CallContact,
        is NovaIntent.ShareLatestPhoto,
        NovaIntent.ConfirmYes,
        NovaIntent.ConfirmNo,
        is NovaIntent.PickCandidate -> true
        else -> false
    }

    fun isCallAudioMode(audioMode: Int): Boolean {
        // Android AudioManager constants: MODE_RINGTONE=1, MODE_IN_CALL=2, MODE_IN_COMMUNICATION=3, MODE_CALL_SCREENING=4
        return audioMode == 1 || audioMode == 2 || audioMode == 3 || audioMode == 4
    }
}
