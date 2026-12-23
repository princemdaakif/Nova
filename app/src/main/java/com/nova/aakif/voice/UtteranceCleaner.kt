package com.nova.aakif.voice

import com.nova.aakif.data.model.CommandConfig

object UtteranceCleaner {

    // Pure non-lexical hesitation sounds safe to strip anywhere
    private val pureHesitations = setOf(
        "um", "uh", "umm", "uhh", "erm", "er", "ah", "ahh", "hmm", "hm",
        "अं", "उम्", "उम्म", "उम",
        "உம்", "ஹ்ம்ம்", "ஆ",
        "উম", "আহ", "ఉమ్",
        "ام", "ہمم", "ہم"
    )

    // Conversational fillers stripped ONLY outside dictated message/reply/note payloads
    private val defaultFillers = pureHesitations + setOf(
        "like", "basically", "actually", "you know",
        "acha", "achha", "arre", "are", "matlab",
        "मतलब", "अरे", "वो", "अच्छा",
        "அதாவது", "মানে", "म्हणजे", "అంటే",
        "مطلب", "یعنی", "اچھا", "ارے"
    )

    private val payloadIntroducers = listOf(
        "reply mein", "reply me", "reply mai", "reply with", "reply saying",
        "jawab mein", "jawab me", "جواب میں", "जवाब में", "रिप्लाई में",
        "likho", "likh do", "likh de", "type karo", "type kar", "type",
        "लिखो", "लिख दो", "लिख", "टाइप करो", "لکھو", "لکھ دو", "لکھ", "ٹائپ کرو",
        "saying", "message body", "note likho", "save note", "add note"
    )

    private val defaultCorrectionTriggers = listOf(
        "no wait", "wait no", "sorry i mean", "i mean", "sorry",
        "scratch that", "actually no", "correction", "no instead",
        "nahi nahi", "nahi ruko", "nai nai", "nhi ruko", "mera matlab",
        "sorry mera matlab", "galti se", "maaf karo", "balki",
        "नहीं रुको", "नहीं नहीं", "मेरा मतलब", "माफ करना", "माफ करो", "सॉरी", "बल्कि", "गलती से",
        "இல்லை இரு", "இல்லை இல்லை", "சாரி", "என் அர்த்தம்",
        "না দাঁড়াও", "সরি", "माने হলো",
        "नाही थांबा", "माझं म्हणणं",
        "కాదు ఆగు", "సారీ", "నా ఉద్దేశ్యం",
        "नहीं रुकें", "نہیں رکو", "نہیں نہیں", "سوری", "میرا مطلب", "غلطی سے", "معاف کرو"
    )

    fun clean(rawText: String, config: CommandConfig? = null): String {
        if (rawText.isBlank()) return ""
        var text = MultilingualScriptHelper.normalizeText(rawText)
        if (text.isEmpty()) return ""

        // 1. Resolve self-corrections: keep the clause AFTER the last correction trigger
        // (unless the trigger appears strictly inside an explicit dictated message body)
        val triggers = ((config?.correctionTriggers.orEmpty()) + defaultCorrectionTriggers)
            .map { MultilingualScriptHelper.normalizeText(it).lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedByDescending { it.length }

        val globalSingleKeywords = setOf(
            "back", "home", "recents", "yes", "no", "cancel", "confirm",
            "play", "pause", "stop", "next", "previous", "mute",
            "haan", "han", "nahi", "bhej", "bas", "ruko", "khol"
        ) + (config?.commands?.values?.flatten().orEmpty().map { it.lowercase() })

        val payloadStartIdx = findPayloadStartIndex(text)
        var prefix = if (payloadStartIdx >= 0) text.substring(0, payloadStartIdx).trim() else text
        val payloadSuffix = if (payloadStartIdx >= 0) text.substring(payloadStartIdx).trim() else ""

        var changed = true
        while (changed) {
            changed = false
            val lower = prefix.lowercase()
            for (trigger in triggers) {
                val pattern = Regex("(^|\\s)${Regex.escape(trigger)}(\\s|$|[,.!?])")
                val matches = pattern.findAll(lower).toList()
                if (matches.isNotEmpty()) {
                    val lastMatch = matches.last()
                    val before = prefix.substring(0, lastMatch.range.first).trim()
                    val after = prefix.substring(lastMatch.range.last + 1).trim()
                    if (after.isNotEmpty()) {
                        val beforeTokens = before.split(Regex("\\s+")).filter { it.isNotBlank() }
                        val afterTokens = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                        prefix = if (beforeTokens.size >= 2 &&
                            afterTokens.size == 1 &&
                            afterTokens.first().lowercase() !in globalSingleKeywords
                        ) {
                            (beforeTokens.dropLast(1) + afterTokens).joinToString(" ")
                        } else {
                            after
                        }
                        changed = true
                        break
                    }
                }
            }
        }

        // 2. Strip discourse + hesitation fillers in command prefix, and ONLY pure hesitations inside payload
        val fillerSet = (defaultFillers + (config?.fillers.orEmpty()))
            .map { MultilingualScriptHelper.normalizeText(it).lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val cleanedPrefix = stripFillers(prefix, fillerSet)
        val cleanedPayload = if (payloadSuffix.isNotEmpty()) {
            stripFillers(payloadSuffix, pureHesitations)
        } else ""

        val combined = listOf(cleanedPrefix, cleanedPayload).filter { it.isNotBlank() }.joinToString(" ")
        return combined
            .replace(Regex("^[,.;:!?\\s]+|[,.;:!?\\s]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun stripFillers(segment: String, fillers: Set<String>): String {
        if (segment.isBlank()) return ""
        val tokens = segment.split(Regex("\\s+"))
        val filtered = ArrayList<String>(tokens.size)
        for (token in tokens) {
            val stripped = token.trim(',', '.', '!', '?', ';', ':')
            if (stripped.lowercase() in fillers) continue
            filtered.add(token)
        }
        return filtered.joinToString(" ")
    }

    private fun findPayloadStartIndex(text: String): Int {
        val lower = text.lowercase()
        var best = -1
        for (intro in payloadIntroducers) {
            val idx = lower.indexOf(intro)
            if (idx >= 0) {
                // Confirm word boundary before introducer
                val validStart = idx == 0 || !lower[idx - 1].isLetterOrDigit()
                val afterIdx = idx + intro.length
                val validEnd = afterIdx < lower.length && !lower[afterIdx].isLetterOrDigit()
                if (validStart && validEnd) {
                    val candidate = afterIdx
                    if (best < 0 || candidate < best) {
                        best = candidate
                    }
                }
            }
        }
        return best
    }
}
