package com.nova.aakif.data.model

enum class ModelFamily {
    INDIC_CONFORMER_CTC,
    ENGLISH_NEMO_CTC,
    VOSK_ENGLISH
}

data class LanguageInfo(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val script: String,
    val isRtl: Boolean,
    val localeTag: String,
    val modelPath: String,
    val tokensPath: String,
    val expectedModelBytes: Long,
    val expectedTokensBytes: Long,
    val usesSharedIndicTokens: Boolean,
) {
    val totalDownloadBytes: Long get() = expectedModelBytes + if (usesSharedIndicTokens) 0L else expectedTokensBytes
    val huggingFaceModelUrl: String
        get() = "https://huggingface.co/NiranjanYadavIN/indicconformer-sherpa-onnx/resolve/main/$modelPath"
    val huggingFaceTokensUrl: String
        get() = "https://huggingface.co/NiranjanYadavIN/indicconformer-sherpa-onnx/resolve/main/$tokensPath"
}

enum class VoskVariant(
    val id: String,
    val displayName: String,
    val url: String,
    val archiveDirName: String,
    val expectedZipBytes: Long
) {
    EN_IN(
        id = "vosk-en-in",
        displayName = "Vosk Indian English (Small 0.4)",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
        archiveDirName = "vosk-model-small-en-in-0.4",
        expectedZipBytes = 37_500_000L
    ),
    EN_US(
        id = "vosk-en-us",
        displayName = "Vosk US English (Small 0.15)",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        archiveDirName = "vosk-model-small-en-us-0.15",
        expectedZipBytes = 41_205_935L
    )
}

enum class SpeakerModelVariant(
    val id: String,
    val displayName: String,
    val fileName: String,
    val url: String,
    val expectedBytes: Long
) {
    WESPEAKER_RESNET34(
        id = "spk-wespeaker-resnet34",
        displayName = "WeSpeaker ResNet34 (Compact, Recommended)",
        fileName = "wespeaker_en_voxceleb_resnet34.onnx",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/wespeaker_en_voxceleb_resnet34.onnx",
        expectedBytes = 26_534_404L
    ),
    NEMO_TITANET_SMALL(
        id = "spk-nemo-titanet-small",
        displayName = "NVIDIA NeMo TitaNet-Small",
        fileName = "nemo_en_titanet_small.onnx",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/nemo_en_titanet_small.onnx",
        expectedBytes = 40_257_283L
    )
}

object SileroVadModelInfo {
    const val ID = "silero-vad"
    const val DISPLAY_NAME = "Silero VAD (Voice Activity Detection)"
    const val FILE_NAME = "silero_vad.onnx"
    const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
    const val EXPECTED_BYTES = 643_854L
}

enum class MixedAsrModelVariant(
    val id: String,
    val displayName: String,
    val repoFolder: String,
    val decoderFile: String,
    val encoderFile: String,
    val tokensFile: String,
    val expectedDecoderBytes: Long,
    val expectedEncoderBytes: Long,
    val expectedTokensBytes: Long,
    val whisperLanguageHint: String,
    val benchmarkNote: String
) {
    HINGLISH_SWIFT(
        id = "mixed-hi-hinglish-swift",
        displayName = "Hinglish Swift (Whisper-base, Recommended)",
        repoFolder = "hi-hinglish-swift",
        decoderFile = "decoder.int8.onnx",
        encoderFile = "encoder.int8.onnx",
        tokensFile = "tokens.txt",
        expectedDecoderBytes = 130_781_044L,
        expectedEncoderBytes = 29_122_029L,
        expectedTokensBytes = 816_730L,
        whisperLanguageHint = "hi",
        benchmarkNote = "Oriserve code-switched Hinglish fine-tune; outputs Romanized English+Hindi+Urdu/Dakhni. Published WER: 35.1% FLEURS / 65.2% Indic-Voices."
    ),
    HINGLISH_APEX(
        id = "mixed-hi-hinglish-apex",
        displayName = "Hinglish Apex (Whisper Turbo, High Accuracy)",
        repoFolder = "hi-hinglish-apex",
        decoderFile = "decoder.int8.onnx",
        encoderFile = "encoder.int8.onnx",
        tokensFile = "tokens.txt",
        expectedDecoderBytes = 361_153_351L,
        expectedEncoderBytes = 674_716_505L,
        expectedTokensBytes = 816_730L,
        whisperLanguageHint = "hi",
        benchmarkNote = "Oriserve Whisper Large-V3 Turbo Hinglish fine-tune; best for noisy mixed speech. Published WER: 29.8% FLEURS / 47.6% Indic-Voices."
    ),
    WHISPER_MULTILINGUAL_SWIFT(
        id = "mixed-whisper-multilingual-swift",
        displayName = "Whisper Multilingual Swift (Small, Auto-Detect)",
        repoFolder = "whisper-multilingual-swift",
        decoderFile = "decoder.int8.onnx",
        encoderFile = "encoder.int8.onnx",
        tokensFile = "tokens.txt",
        expectedDecoderBytes = 262_434_151L,
        expectedEncoderBytes = 112_445_386L,
        expectedTokensBytes = 816_730L,
        whisperLanguageHint = "",
        benchmarkNote = "OpenAI Whisper-small multilingual int8; handles English, Urdu, and Hindi scripts with auto-detect."
    ),
    WHISPER_MULTILINGUAL_APEX(
        id = "mixed-whisper-multilingual-apex",
        displayName = "Whisper Multilingual Apex (Large-V3 Turbo)",
        repoFolder = "whisper-multilingual-apex",
        decoderFile = "decoder.int8.onnx",
        encoderFile = "encoder.int8.onnx",
        tokensFile = "tokens.txt",
        expectedDecoderBytes = 361_152_887L,
        expectedEncoderBytes = 674_716_477L,
        expectedTokensBytes = 816_730L,
        whisperLanguageHint = "",
        benchmarkNote = "OpenAI Whisper Large-V3 Turbo multilingual int8; highest multilingual script accuracy on larger-RAM phones."
    );

    val totalDownloadBytes: Long
        get() = expectedDecoderBytes + expectedEncoderBytes + expectedTokensBytes

    val encoderUrl: String
        get() = "${LanguageCatalog.HF_REPO_BASE}/$repoFolder/$encoderFile"

    val decoderUrl: String
        get() = "${LanguageCatalog.HF_REPO_BASE}/$repoFolder/$decoderFile"

    val tokensUrl: String
        get() = "${LanguageCatalog.HF_REPO_BASE}/$repoFolder/$tokensFile"
}

const val MIXED_LANGUAGE_CODE = "mixed"

sealed interface PackStatus {
    data object NotInstalled : PackStatus
    data class Downloading(val progress: Float, val bytesRead: Long, val totalBytes: Long) : PackStatus
    data class Verifying(val message: String) : PackStatus
    data class Installed(val sizeBytes: Long, val verified: Boolean) : PackStatus
    data class Error(val message: String) : PackStatus
}

object LanguageCatalog {
    const val HF_REPO_BASE = "https://huggingface.co/NiranjanYadavIN/indicconformer-sherpa-onnx/resolve/main"
    const val SHARED_INDIC_TOKENS_PATH = "tokens.txt"
    const val SHARED_INDIC_TOKENS_BYTES = 67_605L

    val allLanguages: List<LanguageInfo> = listOf(
        LanguageInfo("en", "English", "English", "Latin", false, "en-IN", "en/model.int8.onnx", "en/tokens.txt", 174_610_057L, 11_433L, false),
        LanguageInfo("hi", "Hindi", "हिन्दी", "Devanagari", false, "hi-IN", "hi/model.int8.onnx", "tokens.txt", 197_595_593L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("as", "Assamese", "অসমীয়া", "Bengali-Assamese", false, "as-IN", "as/model.int8.onnx", "tokens.txt", 197_595_509L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("bn", "Bengali", "বাংলা", "Bengali", false, "bn-IN", "bn/model.int8.onnx", "tokens.txt", 197_595_578L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("brx", "Bodo", "बड़ो", "Devanagari", false, "brx-IN", "brx/model.int8.onnx", "tokens.txt", 197_584_960L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("doi", "Dogri", "डोगरी", "Devanagari", false, "doi-IN", "doi/model.int8.onnx", "tokens.txt", 197_584_880L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("gu", "Gujarati", "ગુજરાતી", "Gujarati", false, "gu-IN", "gu/model.int8.onnx", "tokens.txt", 197_595_461L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("kn", "Kannada", "ಕನ್ನಡ", "Kannada", false, "kn-IN", "kn/model.int8.onnx", "tokens.txt", 197_595_728L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("ks", "Kashmiri", "کٲشُر", "Perso-Arabic", true, "ks-IN", "ks/model.int8.onnx", "tokens.txt", 197_584_968L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("kok", "Konkani", "कोंकणी", "Devanagari", false, "kok-IN", "kok/model.int8.onnx", "tokens.txt", 197_585_030L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("mai", "Maithili", "मैथिली", "Devanagari", false, "mai-IN", "mai/model.int8.onnx", "tokens.txt", 197_585_045L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("ml", "Malayalam", "മലയാളം", "Malayalam", false, "ml-IN", "ml/model.int8.onnx", "tokens.txt", 197_595_555L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("mni", "Manipuri", "ꯃꯩꯇꯩꯂꯣꯟ", "Meetei Mayek", false, "mni-IN", "mni/model.int8.onnx", "tokens.txt", 197_585_042L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("mr", "Marathi", "मराठी", "Devanagari", false, "mr-IN", "mr/model.int8.onnx", "tokens.txt", 197_595_593L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("ne", "Nepali", "नेपाली", "Devanagari", false, "ne-IN", "ne/model.int8.onnx", "tokens.txt", 197_585_135L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("or", "Odia", "ଓଡ଼ିଆ", "Odia", false, "or-IN", "or/model.int8.onnx", "tokens.txt", 197_584_928L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("pa", "Punjabi", "ਪੰਜਾਬੀ", "Gurmukhi", false, "pa-IN", "pa/model.int8.onnx", "tokens.txt", 197_595_548L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("sa", "Sanskrit", "संस्कृतम्", "Devanagari", false, "sa-IN", "sa/model.int8.onnx", "tokens.txt", 197_585_030L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("sat", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ", "Ol Chiki / Devanagari", false, "sat-IN", "sat/model.int8.onnx", "tokens.txt", 197_584_818L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("sd", "Sindhi", "सिन्धी / سنڌي", "Devanagari", false, "sd-IN", "sd/model.int8.onnx", "tokens.txt", 197_584_945L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("ta", "Tamil", "தமிழ்", "Tamil", false, "ta-IN", "ta/model.int8.onnx", "tokens.txt", 197_595_513L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("te", "Telugu", "తెలుగు", "Telugu", false, "te-IN", "te/model.int8.onnx", "tokens.txt", 197_595_693L, SHARED_INDIC_TOKENS_BYTES, true),
        LanguageInfo("ur", "Urdu", "اردو", "Perso-Arabic", true, "ur-IN", "ur/model.int8.onnx", "tokens.txt", 197_585_089L, SHARED_INDIC_TOKENS_BYTES, true),
    )

    fun byCode(code: String): LanguageInfo =
        allLanguages.firstOrNull { it.code == code } ?: allLanguages.first()
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(java.util.Locale.US, "%.0f KB", kb)
    }
}
