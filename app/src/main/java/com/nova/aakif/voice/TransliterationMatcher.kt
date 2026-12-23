package com.nova.aakif.voice

import kotlin.math.max
import kotlin.math.min

/**
 * Cross-script phonetic transliterator and fuzzy matcher.
 * Maps Devanagari, Bengali/Assamese, Gurmukhi, Gujarati, Odia, Tamil, Telugu, Kannada,
 * Malayalam, Perso-Arabic (Urdu/Kashmiri), Meetei Mayek, and Ol Chiki scripts into
 * normalized Latin phonetic keys so native-script speech matches English contact/app names
 * and vice versa.
 */
object TransliterationMatcher {

    fun toPhoneticLatin(input: String): String {
        if (input.isBlank()) return ""
        val normalized = MultilingualScriptHelper.normalizeText(input).lowercase()
        val sb = StringBuilder(normalized.length * 2)
        for (ch in normalized) {
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch == ' ' || ch == '-' || ch == '_' -> sb.append(' ')
                else -> {
                    val mapped = mapIndicOrArabicChar(ch)
                    if (mapped.isNotEmpty()) sb.append(mapped)
                }
            }
        }
        return normalizePhonetic(sb.toString())
    }

    private fun normalizePhonetic(raw: String): String {
        return raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("dh", "d")
            .replace("th", "t")
            .replace("chh", "ch")
            .replace("jh", "j")
            .replace("sh", "s")
            .replace("ck", "k")
            .replace("ae", "e")
            .replace("ai", "e")
            .replace("au", "o")
            .replace("ei", "i")
            .replace("v", "w")
            .replace("q", "k")
            .replace("z", "j")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("aa", "a")
            .replace(Regex("(.)\\1+"), "$1")
    }

    fun scoreMatch(query: String, candidate: String): Double {
        if (query.isBlank() || candidate.isBlank()) return 0.0
        val qRaw = MultilingualScriptHelper.normalizeText(query).lowercase()
        val cRaw = MultilingualScriptHelper.normalizeText(candidate).lowercase()
        if (qRaw == cRaw) return 1.0
        val qAlias = MultilingualScriptHelper.resolveCrossScriptAppAlias(qRaw)?.lowercase()
        if (qAlias != null && (qAlias == cRaw || cRaw.contains(qAlias))) return 0.99
        if (cRaw.contains(qRaw) || qRaw.contains(cRaw)) {
            val ratio = min(qRaw.length, cRaw.length).toDouble() / max(qRaw.length, cRaw.length).toDouble()
            return 0.85 + 0.14 * ratio
        }

        val qPhon = toPhoneticLatin(qRaw)
        val cPhon = toPhoneticLatin(cRaw)
        if (qPhon.isEmpty() || cPhon.isEmpty()) return 0.0
        if (qPhon == cPhon) return 0.98
        if (cPhon.contains(qPhon) || qPhon.contains(cPhon)) {
            val ratio = min(qPhon.length, cPhon.length).toDouble() / max(qPhon.length, cPhon.length).toDouble()
            return 0.82 + 0.14 * ratio
        }

        // Token-level best similarity + full-string similarity
        val fullSim = levenshteinSimilarity(qPhon, cPhon)
        val qCompact = qPhon.replace(" ", "")
        val cCompact = cPhon.replace(" ", "")
        val compactSim = levenshteinSimilarity(qCompact, cCompact)

        val qTokens = qPhon.split(' ').filter { it.isNotEmpty() }
        val cTokens = cPhon.split(' ').filter { it.isNotEmpty() }
        var tokenSim = 0.0
        for (qt in qTokens) {
            for (ct in cTokens) {
                val s = levenshteinSimilarity(qt, ct)
                if (s > tokenSim) tokenSim = s
            }
        }
        return max(max(fullSim, compactSim), tokenSim * 0.92)
    }

    fun <T> findBestMatches(
        query: String,
        candidates: List<T>,
        nameSelector: (T) -> String,
        threshold: Double = 0.58
    ): List<Pair<T, Double>> {
        return candidates
            .map { item -> item to scoreMatch(query, nameSelector(item)) }
            .filter { it.second >= threshold }
            .sortedByDescending { it.second }
    }

    private fun levenshteinSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        val maxLen = max(a.length, b.length)
        return 1.0 - (dp[b.length].toDouble() / maxLen.toDouble())
    }

    private fun mapIndicOrArabicChar(ch: Char): String {
        val code = ch.code
        // Indic Unicode blocks share an almost identical 128-codepoint layout (offset from block base):
        // Devanagari 0x0900, Bengali/Assamese 0x0980, Gurmukhi 0x0A00, Gujarati 0x0A80,
        // Odia 0x0B00, Tamil 0x0B80, Telugu 0x0C00, Kannada 0x0C80, Malayalam 0x0D00
        val indicOffset = when (code) {
            in 0x0900..0x097F -> code - 0x0900
            in 0x0980..0x09FF -> code - 0x0980
            in 0x0A00..0x0A7F -> code - 0x0A00
            in 0x0A80..0x0AFF -> code - 0x0A80
            in 0x0B00..0x0B7F -> code - 0x0B00
            in 0x0B80..0x0BFF -> code - 0x0B80
            in 0x0C00..0x0C7F -> code - 0x0C00
            in 0x0C80..0x0CFF -> code - 0x0C80
            in 0x0D00..0x0D7F -> code - 0x0D00
            else -> -1
        }
        if (indicOffset >= 0) {
            return mapIndicBlockOffset(indicOffset, ch)
        }

        // Perso-Arabic (Urdu / Kashmiri)
        return when (ch) {
            'ا', 'أ', 'إ', 'آ', 'ع' -> "a"
            'ب' -> "b"
            'پ' -> "p"
            'ت', 'ط', 'ٹ' -> "t"
            'ث', 'س', 'ص' -> "s"
            'ج' -> "j"
            'چ' -> "ch"
            'ح', 'ہ', 'ھ', 'ح' -> "h"
            'خ' -> "kh"
            'د', 'ڈ' -> "d"
            'ذ', 'ز', 'ض', 'ظ' -> "z"
            'ر', 'ڑ' -> "r"
            'ژ' -> "zh"
            'ش' -> "sh"
            'غ' -> "gh"
            'ف' -> "f"
            'ق' -> "q"
            'ک', 'ك' -> "k"
            'گ' -> "g"
            'ل' -> "l"
            'م' -> "m"
            'ن', 'ں' -> "n"
            'و' -> "w"
            'ی', 'ي', 'ے', 'ئ' -> "y"
            '۰', '٠' -> "0"
            '۱', '١' -> "1"
            '۲', '٢' -> "2"
            '۳', '٣' -> "3"
            '۴', '٤' -> "4"
            '۵', '٥' -> "5"
            '۶', '٦' -> "6"
            '۷', '٧' -> "7"
            '۸', '٨' -> "8"
            '۹', '٩' -> "9"
            // Ol Chiki digits & letters (Santali)
            in '᱐'..'᱙' -> ('0'.code + (code - '᱐'.code)).toChar().toString()
            'ᱚ' -> "o"
            'ᱛ' -> "t"
            'ᱜ' -> "g"
            'ᱝ' -> "ng"
            'ᱞ' -> "l"
            'ᱟ' -> "a"
            'ᱠ' -> "k"
            'ᱡ' -> "j"
            'ᱢ' -> "m"
            'ᱣ' -> "w"
            'ᱤ' -> "i"
            'ᱥ' -> "s"
            'ᱦ' -> "h"
            'ᱧ' -> "n"
            'ᱨ' -> "r"
            'ᱩ' -> "u"
            'ᱪ' -> "ch"
            'ᱫ' -> "d"
            'ᱬ' -> "n"
            'ᱭ' -> "y"
            'ᱮ' -> "e"
            'ᱯ' -> "p"
            'ᱰ' -> "d"
            'ᱱ' -> "n"
            'ᱲ' -> "r"
            'ᱳ' -> "o"
            'ᱴ' -> "t"
            'ᱵ' -> "b"
            'ᱶ' -> "w"
            // Meetei Mayek (Manipuri) common consonants
            'ꯀ' -> "k"
            'ꯁ' -> "s"
            'ꯂ' -> "l"
            'ꯃ' -> "m"
            'ꯄ' -> "p"
            'ꯅ' -> "n"
            'ꯆ' -> "ch"
            'ꯇ' -> "t"
            'ꯈ' -> "kh"
            'ꯉ' -> "ng"
            'ꯊ' -> "th"
            'ꯋ' -> "w"
            'ꯌ' -> "y"
            'ꯍ' -> "h"
            'ꯎ' -> "u"
            'ꯏ' -> "i"
            'ꯐ' -> "ph"
            'ꯑ' -> "a"
            'ꯒ' -> "g"
            'ꯓ' -> "jh"
            'ꯔ' -> "r"
            'ꯕ' -> "b"
            'ꯖ' -> "j"
            'ꯗ' -> "d"
            'ꯘ' -> "gh"
            'ꯙ' -> "dh"
            'ꯚ' -> "bh"
            else -> ""
        }
    }

    private fun mapIndicBlockOffset(offset: Int, rawChar: Char): String {
        // Indic digits (0x66..0x6F)
        if (offset in 0x66..0x6F) {
            return ('0'.code + (offset - 0x66)).toChar().toString()
        }
        // Bengali/Assamese special ৰ (0x09F0 = ra), ৱ (0x09F1 = wa)
        if (rawChar == 'ৰ') return "r"
        if (rawChar == 'ৱ') return "w"
        if (rawChar == '\u09DF') return "y"

        return when (offset) {
            0x01, 0x02 -> "n" // chandrabindu / anusvara
            0x03 -> "h" // visarga
            0x05, 0x06 -> "a"
            0x07, 0x08 -> "i"
            0x09, 0x0A -> "u"
            0x0B -> "ri"
            0x0E, 0x0F, 0x10 -> "e"
            0x12, 0x13, 0x14 -> "o"
            0x15 -> "k"
            0x16 -> "kh"
            0x17 -> "g"
            0x18 -> "gh"
            0x19 -> "ng"
            0x1A -> "ch"
            0x1B -> "chh"
            0x1C -> "j"
            0x1D -> "jh"
            0x1E -> "ny"
            0x1F, 0x24 -> "t"
            0x20, 0x25 -> "th"
            0x21, 0x26 -> "d"
            0x22, 0x27 -> "dh"
            0x23, 0x28, 0x29 -> "n"
            0x2A -> "p"
            0x2B -> "ph"
            0x2C -> "b"
            0x2D -> "bh"
            0x2E -> "m"
            0x2F -> "y"
            0x30, 0x31 -> "r"
            0x32, 0x33, 0x34 -> "l"
            0x35 -> "v"
            0x36, 0x37 -> "sh"
            0x38 -> "s"
            0x39 -> "h"
            0x3E -> "a"
            0x3F, 0x40 -> "i"
            0x41, 0x42 -> "u"
            0x43 -> "ri"
            0x46, 0x47, 0x48 -> "e"
            0x4A, 0x4B, 0x4C -> "o"
            0x4D -> "" // virama / halant
            0x58 -> "q"
            0x59 -> "kh"
            0x5A -> "gh"
            0x5B -> "z"
            0x5C, 0x5D -> "r"
            0x5E -> "f"
            0x5F -> "y"
            else -> ""
        }
    }
}
