package com.nova.aakif.ui.i18n

data class UiStrings(
    val appName: String = "Nova",
    val authorCredit: String = "App by: Mohammed Aakif",
    val navHome: String = "Home",
    val navLanguages: String = "Languages",
    val navSetup: String = "Setup",
    val navSettings: String = "Settings",
    val tapToSpeak: String = "Tap Mic to Speak",
    val listening: String = "Listening...",
    val wakeListenerOn: String = "Wake Word Active",
    val wakeListenerOff: String = "Wake Word Paused",
    val startWakeService: String = "Start Listening Service",
    val stopWakeService: String = "Stop Service",
    val speechLanguageLabel: String = "Voice Language",
    val typeCommandHint: String = "Or type a command to run offline...",
    val runCommand: String = "Run",
    val historyTitle: String = "Recent Commands",
    val noHistoryYet: String = "No voice commands yet. Tap the microphone or say \"Hey Nova\".",
    val clearHistory: String = "Clear",
    val confirmYes: String = "Confirm",
    val confirmNo: String = "Cancel",
    val missingTtsTitle: String = "Offline voice missing",
    val installVoice: String = "Install Voice",
    val languagesTitle: String = "Offline Speech Packs",
    val freeStorageLabel: String = "Free internal storage",
    val download: String = "Download",
    val cancel: String = "Cancel",
    val verify: String = "Verify",
    val delete: String = "Delete",
    val setActive: String = "Use",
    val activeBadge: String = "Active",
    val editCommands: String = "Commands JSON",
    val setupTitle: String = "Permissions & Setup",
    val setupSubtitle: String = "Grant only what you use. Voice and screen data stay strictly on this phone.",
    val grantPermission: String = "Enable",
    val grantedBadge: String = "Ready",
    val finishSetup: String = "Continue to Nova",
    val settingsTitle: String = "Settings & Privacy",
    val wakeWordLabel: String = "Wake Phrase (Vosk English)",
    val saveWakeWord: String = "Save Wake Word",
    val uiLanguageLabel: String = "App UI Language",
    val themeLabel: String = "Appearance",
    val speakResponsesLabel: String = "Speak replies with offline TTS",
    val startOnBootLabel: String = "Restart listening after reboot",
    val privacyCardTitle: String = "100% On-Device Privacy",
    val privacyCardBody: String = "No analytics, no ads, no accounts, and no telemetry. All voice and message processing stays on your phone. Internet is used only for offline model downloads and signature-verified app updates. Text inside received messages is treated only as content, never as commands. Password, OTP, banking, and payment screens are automatically blocked."
)

object UiStringCatalog {
    fun forLanguage(code: String): UiStrings = when (code) {
        "hi" -> UiStrings(
            navHome = "होम",
            navLanguages = "भाषाएँ",
            navSetup = "सेटअप",
            navSettings = "सेटिंग्स",
            tapToSpeak = "बोलने के लिए माइक दबाएँ",
            listening = "सुन रहा हूँ...",
            wakeListenerOn = "वेक वर्ड चालू है",
            wakeListenerOff = "वेक वर्ड बंद है",
            startWakeService = "लिसनिंग सेवा शुरू करें",
            stopWakeService = "सेवा बंद करें",
            speechLanguageLabel = "बोलने की भाषा",
            typeCommandHint = "या यहाँ कमांड टाइप करें...",
            runCommand = "चलाएँ",
            historyTitle = "हाल के कमांड",
            noHistoryYet = "अभी कोई कमांड नहीं। माइक दबाएँ या \"Hey Nova\" बोलें।",
            clearHistory = "साफ़ करें",
            confirmYes = "पुष्टि करें",
            confirmNo = "रद्द करें",
            missingTtsTitle = "ऑफ़लाइन आवाज़ उपलब्ध नहीं",
            installVoice = "आवाज़ इंस्टॉल करें",
            languagesTitle = "ऑफ़लाइन स्पीच पैक",
            freeStorageLabel = "उपलब्ध स्टोरेज",
            download = "डाउनलोड",
            cancel = "रद्द",
            verify = "जाँचें",
            delete = "हटाएँ",
            setActive = "चुनें",
            activeBadge = "सक्रिय",
            editCommands = "कमांड JSON",
            setupTitle = "अनुमतियाँ और सेटअप",
            setupSubtitle = "केवल आवश्यक अनुमतियाँ दें। आपकी आवाज़ और स्क्रीन डेटा फोन में ही रहता है।",
            grantPermission = "सक्षम करें",
            grantedBadge = "तैयार",
            finishSetup = "नोवा शुरू करें",
            settingsTitle = "सेटिंग्स और गोपनीयता",
            wakeWordLabel = "वेक वर्ड (Vosk अंग्रेज़ी)",
            saveWakeWord = "सहेजें",
            uiLanguageLabel = "ऐप की भाषा",
            themeLabel = "थीम",
            speakResponsesLabel = "ऑफ़लाइन आवाज़ से उत्तर दें",
            startOnBootLabel = "रीबूट के बाद सेवा शुरू करें",
            privacyCardTitle = "100% ऑन-डिवाइस गोपनीयता"
        )

        "bn", "as" -> UiStrings(
            navHome = "হোম",
            navLanguages = "ভাষা",
            navSetup = "সেটআপ",
            navSettings = "সেটিংস",
            tapToSpeak = "কথা বলতে মাইক চাপুন",
            listening = "শুনছি...",
            wakeListenerOn = "ওয়েক ওয়ার্ড চালু",
            wakeListenerOff = "ওয়েক ওয়ার্ড বন্ধ",
            startWakeService = "লিসেনিং চালু করুন",
            stopWakeService = "বন্ধ করুন",
            speechLanguageLabel = "ভয়েস ভাষা",
            historyTitle = "সাম্প্রতিক কমান্ড",
            clearHistory = "মুছুন",
            confirmYes = "নিশ্চিত করুন",
            confirmNo = "বাতিল",
            download = "ডাউনলোড",
            delete = "মুছুন",
            setActive = "ব্যবহার করুন",
            activeBadge = "সক্রিয়",
            setupTitle = "অনুমতি ও সেটআপ",
            settingsTitle = "সেটিংস ও গোপনীয়তা"
        )

        "mr" -> UiStrings(
            navHome = "होम",
            navLanguages = "भाषा",
            navSetup = "सेटअप",
            navSettings = "सेटिंग्ज",
            tapToSpeak = "बोलण्यासाठी माइक दाबा",
            listening = "ऐकत आहे...",
            startWakeService = "सेवा सुरू करा",
            stopWakeService = "सेवा थांबवा",
            speechLanguageLabel = "आवाजाची भाषा",
            historyTitle = "अलीकडील कमांड्स",
            download = "डाउनलोड",
            delete = "हटवा",
            setActive = "निवडा",
            setupTitle = "परवानग्या आणि सेटअप",
            settingsTitle = "सेटिंग्ज आणि गोपनीयता"
        )

        "ta" -> UiStrings(
            navHome = "முகப்பு",
            navLanguages = "மொழிகள்",
            navSetup = "அமைப்பு",
            navSettings = "அமைப்புகள்",
            tapToSpeak = "பேச மைக்கை அழுத்தவும்",
            listening = "கேட்கிறது...",
            startWakeService = "சேவையைத் தொடங்கு",
            stopWakeService = "நிறுத்து",
            speechLanguageLabel = "பேச்சு மொழி",
            historyTitle = "சமீபத்திய கட்டளைகள்",
            download = "பதிவிறக்கு",
            delete = "நீக்கு",
            setActive = "தேர்வு",
            setupTitle = "அனுமதிகள்",
            settingsTitle = "அமைப்புகள் & தனியுரிமை"
        )

        "te" -> UiStrings(
            navHome = "హోమ్",
            navLanguages = "భాషలు",
            navSetup = "సెటప్",
            navSettings = "సెట్టింగ్స్",
            tapToSpeak = "మాట్లాడటానికి మైక్ నొక్కండి",
            listening = "వింటోంది...",
            startWakeService = "సేవను ప్రారంభించు",
            stopWakeService = "ఆపు",
            speechLanguageLabel = "వాయిస్ భాష",
            historyTitle = "ఇటీవలి ఆదేశాలు",
            download = "డౌన్‌లోడ్",
            delete = "తొలగించు",
            setActive = "ఎంచుకో"
        )

        "kn" -> UiStrings(
            navHome = "ಮುಖಪುಟ",
            navLanguages = "ಭಾಷೆಗಳು",
            navSetup = "ಸೆಟಪ್",
            navSettings = "ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            tapToSpeak = "ಮಾತನಾಡಲು ಮೈಕ್ ಒತ್ತಿರಿ",
            listening = "ಕೇಳುತ್ತಿದೆ...",
            download = "ಡೌನ್‌ಲೋಡ್",
            delete = "ಅಳಿಸಿ"
        )

        "ml" -> UiStrings(
            navHome = "ഹോം",
            navLanguages = "ഭാഷകൾ",
            navSetup = "സെറ്റപ്പ്",
            navSettings = "ക്രമീകരണങ്ങൾ",
            tapToSpeak = "സംസാരിക്കാൻ മൈക്ക് അമർത്തുക",
            listening = "ശ്രദ്ധിക്കുന്നു...",
            download = "ഡൗൺലോഡ്",
            delete = "നീക്കം ചെയ്യുക"
        )

        "gu" -> UiStrings(
            navHome = "હોમ",
            navLanguages = "ભાષાઓ",
            navSetup = "સેટઅપ",
            navSettings = "સેટિંગ્સ",
            tapToSpeak = "બોલવા માટે માઇક દબાવો",
            listening = "સાંભળી રહ્યું છે...",
            download = "ડાઉનલોડ",
            delete = "કાઢી નાખો"
        )

        "pa" -> UiStrings(
            navHome = "ਹੋਮ",
            navLanguages = "ਭਾਸ਼ਾਵਾਂ",
            navSetup = "ਸੈੱਟਅੱਪ",
            navSettings = "ਸੈਟਿੰਗਾਂ",
            tapToSpeak = "ਬੋਲਣ ਲਈ ਮਾਈਕ ਦਬਾਓ",
            listening = "ਸੁਣ ਰਿਹਾ ਹੈ...",
            download = "ਡਾਊਨਲੋਡ",
            delete = "ਹਟਾਓ"
        )

        "or" -> UiStrings(
            navHome = "ହୋମ୍",
            navLanguages = "ଭାଷା",
            navSetup = "ସେଟଅପ୍",
            navSettings = "ସେଟିଂସ୍",
            tapToSpeak = "କହିବା ପାଇଁ ମାଇକ୍ ଦବାନ୍ତୁ",
            listening = "ଶୁଣୁଛି...",
            download = "ଡାଉନଲୋଡ୍",
            delete = "ହଟାନ୍ତୁ"
        )

        "ur", "ks" -> UiStrings(
            navHome = "ہوم",
            navLanguages = "زبانیں",
            navSetup = "سیٹ اپ",
            navSettings = "ترتیبات",
            tapToSpeak = "بولنے کے لیے مائیک دبائیں",
            listening = "سن رہا ہے...",
            wakeListenerOn = "ویک ورڈ فعال ہے",
            wakeListenerOff = "ویک ورڈ بند ہے",
            startWakeService = "سروس شروع کریں",
            stopWakeService = "سروس بند کریں",
            speechLanguageLabel = "آواز کی زبان",
            historyTitle = "حالیہ کمانڈز",
            confirmYes = "تصدیق کریں",
            confirmNo = "منسوخ کریں",
            download = "ڈاؤن لوڈ",
            delete = "حذف کریں",
            setActive = "منتخب کریں",
            setupTitle = "اجازتیں اور سیٹ اپ",
            settingsTitle = "ترتیبات اور رازداری"
        )

        else -> UiStrings()
    }
}
