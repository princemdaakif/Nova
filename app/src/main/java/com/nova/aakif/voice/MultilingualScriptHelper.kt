package com.nova.aakif.voice

/**
 * Pure JVM helpers for Nova's offline multilingual (English + Hindi + Urdu + Dakhni) pipeline:
 * - Script composition detection (Latin, Devanagari, Perso-Arabic, Mixed).
 * - Text/digit/punctuation/diacritic normalization across all scripts.
 * - Whisper blank/hallucination artifact detection for automatic offline fallback re-decoding.
 * - Cross-script app alias resolution (e.g. "واٹس ایپ" / "व्हाट्सएप" -> "WhatsApp").
 * - Detection of Romanized Hindi/Urdu/Dakhni words to auto-promote inline speech to Whisper/Hinglish.
 */
object MultilingualScriptHelper {

    enum class ScriptKind {
        LATIN,
        DEVANAGARI,
        PERSO_ARABIC,
        MIXED,
        OTHER
    }

    data class ScriptProfile(
        val latinCount: Int,
        val devanagariCount: Int,
        val persoArabicCount: Int,
        val primaryScript: ScriptKind,
        val isCodeSwitched: Boolean
    ) {
        val preferredTtsLocaleTag: String
            get() = when (primaryScript) {
                ScriptKind.PERSO_ARABIC -> "ur-IN"
                ScriptKind.DEVANAGARI -> "hi-IN"
                else -> "en-IN"
            }
    }

    private val junkTokens = setOf(
        "[blank_audio]", "(blank audio)", "[silence]", "(silence)",
        "[music]", "(music)", "[applause]", "(applause)",
        "[laughter]", "(laughter)", "[inaudible]", "(inaudible)",
        "thank you for watching", "thanks for watching", "subtitles by"
    )

    private val romanIndicOrDakhniMarkers = setOf(
        "khol", "kholo", "kholko", "kholke", "kholkar", "kholdo", "kholde",
        "bhej", "bhejo", "bhejdo", "bhejde", "bhejdaal", "bhaj", "dal", "daal",
        "karo", "kardo", "kar", "kro", "kr",
        "uska", "usko", "usku", "uski", "unka", "unko", "unku", "unse", "usse",
        "ka", "ki", "ke", "ko", "ku", "mein", "mai", "par", "pe", "se", "aur", "phir", "fir",
        "kya", "aaya", "aya", "aakhri", "pichli", "naya", "padho", "padh", "sunao", "dekho",
        "likho", "likh", "likhdo", "jawab", "paigham", "paighaam",
        "lagao", "chala", "chalao", "bajao", "dhundho", "dhoondo",
        "neeche", "niche", "upar", "thoda", "kam", "zyada", "badhao", "roshni", "awaaz", "awaz",
        "band", "chalu", "ruko", "bas", "haan", "han", "nahi", "nahin", "mat", "yaad", "dilao",
        "abba", "abbu", "ammi", "ami", "bhai", "baji", "aapa", "chacha", "mama", "dada", "dadi",
        "walaikum", "assalam", "salam", "salaam", "shukriya", "inshallah", "mashallah", "bismillah"
    )

    private val crossScriptAppAliases: Map<String, String> = mapOf(
        // WhatsApp
        "واٹس ایپ" to "WhatsApp", "واٹساپ" to "WhatsApp", "واٹسپ" to "WhatsApp",
        "व्हाट्सएप" to "WhatsApp", "व्हाट्सऐप" to "WhatsApp", "वॉट्सऐप" to "WhatsApp",
        "watts app" to "WhatsApp", "whats app" to "WhatsApp", "watsap" to "WhatsApp",
        "wats up" to "WhatsApp", "whatsup" to "WhatsApp", "whatsapp" to "WhatsApp",
        // YouTube
        "یوٹیوب" to "YouTube", "یو ٹیوب" to "YouTube",
        "यूट्यूब" to "YouTube", "यू ट्यूब" to "YouTube",
        "you tube" to "YouTube", "youtube" to "YouTube",
        // Instagram
        "انسٹاگرام" to "Instagram", "انستاگرام" to "Instagram", "انسٹا" to "Instagram",
        "इंस्टाग्राम" to "Instagram", "इंस्टा" to "Instagram",
        "insta" to "Instagram", "instagram" to "Instagram",
        // Chrome
        "کروم" to "Chrome", "क्रोम" to "Chrome", "chrome" to "Chrome", "browser" to "Chrome",
        // Settings
        "سیٹنگز" to "Settings", "سیٹنگ" to "Settings",
        "सेटिंग्स" to "Settings", "सेटिंग" to "Settings",
        "settings" to "Settings",
        // Camera
        "کیمرہ" to "Camera", "کیمرا" to "Camera",
        "कैमरा" to "Camera", "camera" to "Camera",
        // Gallery / Photos
        "گیلری" to "Gallery", "فوٹوز" to "Photos",
        "गैलरी" to "Gallery", "फोटो" to "Photos", "फोटोज" to "Photos",
        // Maps
        "میپس" to "Maps", "میپ" to "Maps", "نقشہ" to "Maps",
        "मैप्स" to "Maps", "मैप" to "Maps",
        // Phone / Dialer
        "فون" to "Phone", "ڈائلر" to "Phone",
        "फोन" to "Phone", "डायलर" to "Phone",
        // Messages / SMS
        "میسجز" to "Messages", "میسج" to "Messages", "ایس ایم ایس" to "Messages",
        "मैसेज" to "Messages", "मैसेजेस" to "Messages",
        // Telegram
        "ٹیلی گرام" to "Telegram", "टेलीग्राम" to "Telegram",
        // Clock / Alarm
        "کلاک" to "Clock", "الارم" to "Clock",
        "क्लॉक" to "Clock", "अलार्म" to "Clock", "घड़ी" to "Clock",
        // Calculator
        "کیلکولیٹر" to "Calculator", "कैलकुलेटर" to "Calculator",
        // Gmail
        "جی میل" to "Gmail", "जीमेल" to "Gmail",
        // Spotify
        "سپاٹیفائی" to "Spotify", "स्पॉटिफाई" to "Spotify"
    )

    fun detectScript(text: String): ScriptProfile {
        var latin = 0
        var dev = 0
        var arabic = 0
        for (ch in text) {
            val code = ch.code
            when {
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
                code in 0x0900..0x097F -> dev++
                code in 0x0600..0x06FF || code in 0x0750..0x077F -> arabic++
            }
        }
        val activeScripts = (if (latin > 0) 1 else 0) +
            (if (dev > 0) 1 else 0) +
            (if (arabic > 0) 1 else 0)
        val primary = when {
            activeScripts >= 2 -> {
                val maxCount = maxOf(latin, dev, arabic)
                when {
                    arabic == maxCount && arabic >= latin -> ScriptKind.PERSO_ARABIC
                    dev == maxCount && dev >= latin -> ScriptKind.DEVANAGARI
                    else -> ScriptKind.MIXED
                }
            }
            arabic > 0 -> ScriptKind.PERSO_ARABIC
            dev > 0 -> ScriptKind.DEVANAGARI
            latin > 0 -> ScriptKind.LATIN
            else -> ScriptKind.OTHER
        }
        return ScriptProfile(
            latinCount = latin,
            devanagariCount = dev,
            persoArabicCount = arabic,
            primaryScript = primary,
            isCodeSwitched = activeScripts >= 2
        )
    }

    /**
     * Normalizes Unicode presentation quirks across English, Hindi (Devanagari), and Urdu (Perso-Arabic):
     * - Strips zero-width joiners/non-joiners, tatweel, and Arabic/Urdu harakat diacritics.
     * - Unifies Arabic/Persian letter variants (`ك`->`ک`, `ي`->`ی`, `ۀ`/`ە`->`ہ`, `أ`/`إ`->`ا`).
     * - Converts Urdu/Arabic (`۰-۹`, `٠-٩`) and Devanagari (`०-९`) digits to ASCII `0-9`.
     * - Normalizes Urdu/Hindi punctuation (`۔`->`.`, `،`->`,`, `؟`->`?`, `।`->`.`, `؛`->`;`).
     */
    fun normalizeText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            when {
                // Zero-width marks, BOM, tatweel, Arabic harakat/diacritics
                code == 0x200B || code == 0x200C || code == 0x200D || code == 0xFEFF || code == 0x0640 -> Unit
                code in 0x064B..0x065F || code == 0x0670 || code in 0x06D6..0x06DC || code in 0x06DF..0x06E4 -> Unit
                // Arabic/Persian letter unification to standard Urdu forms
                ch == 'ك' -> sb.append('ک')
                ch == 'ي' || ch == 'ى' -> sb.append('ی')
                ch == 'ۀ' || ch == 'ە' || ch == 'ة' -> sb.append('ہ')
                ch == 'أ' || ch == 'إ' -> sb.append('ا')
                // Eastern Arabic / Extended Arabic-Indic digits -> ASCII
                ch in '۰'..'۹' -> sb.append(('0'.code + (code - '۰'.code)).toChar())
                ch in '٠'..'٩' -> sb.append(('0'.code + (code - '٠'.code)).toChar())
                // Devanagari digits -> ASCII
                ch in '०'..'९' -> sb.append(('0'.code + (code - '०'.code)).toChar())
                // Indic & Urdu punctuation -> ASCII equivalents
                ch == '۔' || ch == '।' || ch == '॥' -> sb.append('.')
                ch == '،' -> sb.append(',')
                ch == '؟' -> sb.append('?')
                ch == '؛' -> sb.append(';')
                ch == '\u2018' || ch == '\u2019' -> sb.append('\'')
                ch == '\u201C' || ch == '\u201D' -> sb.append('"')
                ch == '\u2013' || ch == '\u2014' -> sb.append(' ')
                ch == '\r' || ch == '\n' || ch == '\t' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Detects blank, punctuation-only, or known Whisper silence/music hallucination strings
     * so Nova can automatically re-decode the same PCM audio with another offline model.
     */
    fun isLikelyBlankOrJunk(raw: String): Boolean {
        val norm = normalizeText(raw).lowercase().trim()
        if (norm.isEmpty()) return true
        if (norm in junkTokens) return true
        if (junkTokens.any { norm.startsWith(it) && norm.length <= it.length + 4 }) return true
        val lettersOrDigits = norm.filter { it.isLetterOrDigit() }
        if (lettersOrDigits.length < 2) return true
        // Repeated single character like "aaaa" or "...."
        if (lettersOrDigits.length >= 4 && lettersOrDigits.toSet().size == 1) return true
        return false
    }

    /**
     * Maps known Urdu/Hindi/variant spellings of popular apps to their canonical English name.
     */
    fun resolveCrossScriptAppAlias(rawQuery: String): String? {
        val norm = normalizeText(rawQuery).lowercase()
            .replace(Regex("[.,!?;:'\"]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (norm.isEmpty()) return null
        return crossScriptAppAliases[norm]
    }

    /**
     * Returns true if a Vosk/English inline transcript contains non-Latin script OR
     * Romanized Hindi/Urdu/Dakhni keywords, signaling that trailing audio should be
     * re-transcribed by the installed Whisper/Hinglish model without manual switching.
     */
    fun looksLikeIndicOrDakhniRoman(text: String): Boolean {
        val norm = normalizeText(text)
        if (norm.isEmpty()) return false
        val profile = detectScript(norm)
        if (profile.devanagariCount > 0 || profile.persoArabicCount > 0) return true
        val tokens = norm.lowercase()
            .split(Regex("[^\\p{L}0-9']+"))
            .filter { it.isNotBlank() }
        return tokens.any { it in romanIndicOrDakhniMarkers }
    }
}
