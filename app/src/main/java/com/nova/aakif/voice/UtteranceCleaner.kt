package com.nova.aakif.voice

import com.nova.aakif.data.model.CommandConfig

object UtteranceCleaner {

    private val defaultFillers = setOf(
        "um", "uh", "umm", "uhh", "erm", "er", "ah", "ahh", "hmm", "hm",
        "like", "basically", "actually", "you know",
        "अं", "उम्", "उम्म", "मतलब", "अरे", "वो",
        "உம்", "ஹ்ம்ம்", "ஆ", "அதாவது",
        "উম", "আহ", "মানে",
        "उम", "म्हणजे",
        "ఉమ్", "అంటే"
    )

    private val defaultCorrectionTriggers = listOf(
        "no wait", "wait no", "sorry i mean", "i mean", "sorry",
        "scratch that", "actually no", "correction", "no instead",
        "नहीं रुको", "नहीं नहीं", "मेरा मतलब", "माफ करना", "सॉरी", "बल्कि",
        "இல்லை இரு", "இல்லை இல்லை", "சாரி", "என் அர்த்தம்",
        "না দাঁড়াও", "সরি", "माने হলো",
        "नाही थांबा", "माझं म्हणणं",
        "కాదు ఆగు", "సారీ", "నా ఉద్దేశ్యం",
        "नहीं रुकें", "نہیں رکو", "میرا مطلب"
    )

    fun clean(rawText: String, config: CommandConfig? = null): String {
        if (rawText.isBlank()) return ""
        var text = rawText.trim()
            .replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")

        // 1. Resolve self-corrections: keep the clause AFTER the last correction trigger
        val triggers = ((config?.correctionTriggers.orEmpty()) + defaultCorrectionTriggers)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedByDescending { it.length }

        val globalSingleKeywords = setOf(
            "back", "home", "recents", "yes", "no", "cancel", "confirm",
            "play", "pause", "stop", "next", "previous", "mute"
        ) + (config?.commands?.values?.flatten().orEmpty().map { it.lowercase() })

        var changed = true
        while (changed) {
            changed = false
            val lower = text.lowercase()
            for (trigger in triggers) {
                val pattern = Regex("(^|\\s)${Regex.escape(trigger)}(\\s|$|[,.!?])")
                val matches = pattern.findAll(lower).toList()
                if (matches.isNotEmpty()) {
                    val lastMatch = matches.last()
                    val before = text.substring(0, lastMatch.range.first).trim()
                    val after = text.substring(lastMatch.range.last + 1).trim()
                    if (after.isNotEmpty()) {
                        val beforeTokens = before.split(Regex("\\s+")).filter { it.isNotBlank() }
                        val afterTokens = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                        text = if (beforeTokens.size >= 2 &&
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

        // 2. Strip leading/standalone filler words
        val fillerSet = (defaultFillers + (config?.fillers.orEmpty()))
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val tokens = text.split(Regex("\\s+")).toMutableList()
        val filtered = mutableListOf<String>()
        for (token in tokens) {
            val stripped = token.trim(',', '.', '!', '?', '।', '۔', ';', ':')
            if (stripped.lowercase() in fillerSet) {
                continue
            }
            filtered.add(token)
        }

        return filtered.joinToString(" ")
            .replace(Regex("^[,.;:!?।۔\\s]+|[,.;:!?।۔\\s]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
