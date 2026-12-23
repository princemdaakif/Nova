package com.nova.aakif.voice

import com.nova.aakif.data.local.UserDictionaryData
import com.nova.aakif.data.local.UserDictionaryProcessor
import com.nova.aakif.data.model.CommandConfig

data class PlannedStep(
    val description: String,
    val intent: NovaIntent
)

data class PlannerContext(
    val lastAppName: String = "",
    val lastContactName: String = "",
    val lastDraftedText: String = "",
    val wakePhrase: String = "Hey Nova"
)

/**
 * General, rule-based mixed-language planner for English + Hindi + Urdu + Dakhni commands
 * in ANY word order, with multi-step splitting and pronoun resolution ("uska", "usko", "wo", "that", "it").
 *
 * Does NOT hardcode any example sentences. Applies user nicknames, custom Dakhni phrases,
 * and remembered corrections before planning.
 */
object MixedLanguagePlanner {

    private val pronounContacts = setOf(
        "uska", "usko", "usku", "uski", "unse", "unka", "unki", "unko", "unku", "usse", "us", "inhe", "unhe",
        "him", "her", "them", "that contact", "last contact", "same person",
        "उसका", "उसको", "उसकी", "उनका", "उनको", "उनसे",
        "اسکا", "اسکو", "اسکی", "اس کا", "اس کو", "اس کی", "انکا", "انکو", "ان کا", "ان کو"
    )

    private val pronounApps = setOf(
        "it", "that", "this", "wo", "woh", "ye", "yeh", "same app", "that app", "this app", "wo app", "woh app",
        "वो", "यह", "وہ", "یہ"
    )

    private val openVerbs = listOf(
        "open kardo", "open karo", "open kar", "open kro", "open kr", "open",
        "khol do", "kholdo", "khol de", "kholde", "kholko", "kholke", "kholkar", "kholo", "khol",
        "chalu karo", "chalu kar", "chalu", "start", "launch",
        "खोल दो", "खोल दे", "खोलको", "खोलकर", "खोलो", "खोल", "ओपन करो", "ओपन",
        "کھول دو", "کھول دے", "کھول کر", "کھولو", "کھول", "اوپن کرو", "اوپن"
    )

    private val sendVerbs = listOf(
        "bhej dal", "bhaj dal", "bhejdaal", "bhej dalo", "bhej do", "bhejdo", "bhaj do", "bhej de", "bhejde",
        "send kardo", "send karo", "send kar", "send kro", "send kr",
        "bhejo", "bhej", "bhaj", "send",
        "भेज डाल", "भेज दो", "भेज दे", "भेजो", "भेज", "सेंड करो",
        "بھیج ڈال", "بھیج دو", "بھیج دے", "بھیجو", "بھیج", "سینڈ کرو"
    )

    private val callVerbs = listOf(
        "call kardo", "call karo", "call kar", "call lagao", "call laga", "call lagado",
        "phone lagao", "phone laga", "phone karo", "phone kar", "phone milao",
        "ring karo", "dial karo", "call", "dial", "ring",
        "कॉल करो", "कॉल लगाओ", "कॉल", "फोन करो", "फोन लगाओ",
        "کال کرو", "کال لگاؤ", "کال", "فون کرو", "فون لگاؤ", "ڈائل کرو"
    )

    private val searchVerbs = listOf(
        "search karo", "search kar", "dhundho", "dhoondo", "dhoond", "find karo", "search", "find",
        "सर्च करो", "सर्च", "खोजो", "ढूंढो",
        "سرچ کرو", "سرچ", "تلاش کرو"
    )

    private val playVerbs = listOf(
        "lagao", "laga do", "lagado", "laga", "chala do", "chalado", "chalao", "bajao", "play karo", "play",
        "लगाओ", "लगा दो", "चलाओ", "चला दो", "बजाओ", "प्ले",
        "لگاؤ", "لگا دو", "چلاؤ", "چلا دو", "پلے"
    )

    private val readMessageSignals = listOf(
        "kya message aaya", "kya msg aaya", "kya paigham aaya", "kya paighaam aaya",
        "latest message", "new message", "last message", "naya message", "aakhri message",
        "read message", "read messages", "message padho", "message padh", "message sunao",
        "message dekho", "message open", "latest one open", "msg aaya", "message aaya",
        "msg padho", "paigham padho", "paigham sunao", "messages",
        "क्या मैसेज आया", "मैसेज पढ़ो", "मैसेज सुनाओ", "मैसेज दिखाओ", "मैसेज खोलो",
        "کیا میسج آیا", "کیا پیغام آیا", "میسج پڑھو", "میسج دکھاؤ", "میسج کھولو",
        "پیغام پڑھو", "پیغام سناؤ", "آخری پیغام", "نیا پیغام"
    )

    /**
     * Normalizes a mixed-language utterance using the user's personal corrections and dictionary,
     * then splits it into ordered executable steps.
     */
    fun plan(
        rawUtterance: String,
        dictionary: UserDictionaryData = UserDictionaryData(),
        context: PlannerContext = PlannerContext(),
        activeConfig: CommandConfig? = null,
        englishConfig: CommandConfig? = null,
        awaitingConfirmation: Boolean = false,
        awaitingChoiceCount: Int = 0
    ): List<PlannedStep> {
        val corrected = UserDictionaryProcessor.applyCorrections(rawUtterance, dictionary.corrections)
        val cleaned = UtteranceCleaner.clean(corrected, activeConfig)
        if (cleaned.isBlank()) return emptyList()

        // Confirmation and disambiguation take absolute priority
        if (awaitingConfirmation) {
            if (CommandParser.isMultilingualConfirmYes(cleaned)) {
                return listOf(PlannedStep("Confirm action", NovaIntent.ConfirmYes))
            }
            if (CommandParser.isMultilingualConfirmNo(cleaned)) {
                return listOf(PlannedStep("Cancel action", NovaIntent.ConfirmNo))
            }
        }
        if (awaitingChoiceCount > 0) {
            val picked = CommandParser.parse(cleaned, activeConfig, englishConfig, false, awaitingChoiceCount)
            if (picked is NovaIntent.PickCandidate || picked is NovaIntent.ConfirmNo) {
                return listOf(PlannedStep("Select choice", picked))
            }
        }

        // Strip leading wake phrase ("Nova, WhatsApp kholo" -> "WhatsApp kholo")
        val (_, withoutWake) = ContinuousSessionHelper.extractWakeAndCommand(cleaned, context.wakePhrase)
        val effective = withoutWake.ifBlank { cleaned }

        // First try splitting multi-step sentences cleanly
        val clauses = splitIntoClauses(effective)
        val steps = mutableListOf<PlannedStep>()
        var currentApp = context.lastAppName
        var currentContact = context.lastContactName

        for (clause in clauses) {
            val parsedClauseSteps = parseClause(
                clause = clause,
                dictionary = dictionary,
                currentApp = currentApp,
                currentContact = currentContact,
                activeConfig = activeConfig,
                englishConfig = englishConfig
            )
            for (s in parsedClauseSteps) {
                steps.add(s)
                when (val i = s.intent) {
                    is NovaIntent.OpenApp -> currentApp = i.query
                    is NovaIntent.OpenChatByName -> currentContact = i.contactQuery
                    is NovaIntent.CallContact -> currentContact = i.contactQuery
                    is NovaIntent.SendWhatsApp -> currentContact = i.contactQuery
                    is NovaIntent.SendSms -> currentContact = i.contactQuery
                    is NovaIntent.ReadLatestMessage -> if (!i.contactQuery.isNullOrBlank()) currentContact = i.contactQuery
                    is NovaIntent.ShareLatestPhoto -> currentContact = i.contactQuery
                    else -> Unit
                }
            }
        }

        return if (steps.isNotEmpty()) {
            steps
        } else {
            val fallback = CommandParser.parse(cleaned, activeConfig, englishConfig, awaitingConfirmation, awaitingChoiceCount)
            listOf(PlannedStep(cleaned, fallback))
        }
    }

    /**
     * Splits compound utterances on natural connectors across English, Hindi, Urdu, and Dakhni,
     * including "<app> kholko/kholke <next clause>" patterns, while preserving connectors
     * inside dictated message payloads (e.g. "reply mein chai aur biscuit bhej dal").
     */
    fun splitIntoClauses(input: String): List<String> {
        var s = MultilingualScriptHelper.normalizeText(input).trim()
        if (s.isEmpty()) return emptyList()

        // Normalize mid-sentence participial open verbs ("kholko"/"kholke"/"kholkar") into a step break
        s = s.replace(
            Regex("(?<!\\S)(kholko|kholke|kholkar|खोलको|खोलकर|کھول\\s+کر)(?=\\s+\\S)", RegexOption.IGNORE_CASE),
            "khol ;;"
        )

        // Protect connectors inside dictated reply/type/note payloads by temporarily replacing them
        val protectedToken = "\uE000"
        val payloadRegex = Regex(
            "(?i)(reply\\s+(?:mein|me|mai|with|saying)|jawab\\s+(?:mein|me)|جواب\\s+میں|जवाब\\s+में|रिप्लाई\\s+में|likho|likh\\s+do|type\\s+karo|type|note\\s+likho|save\\s+note|لکھو|लिखो)\\s+(.+?)(?=(?:\\s+(?:bhej\\s+dal|bhaj\\s+dal|bhej\\s+do|bhejdo|bhej\\s+de|send\\s+karo|send\\s+kar|bhejo|bhej|send|بھیج\\s+ڈال|بھیج\\s+دو|भेज\\s+डाल|भेज\\s+दो)\\s+(?:aur|and|then|phir|fir|uske\\s+baad|और|फिर|اور|پھر))|$)",
        )
        val masked = payloadRegex.replace(s) { m ->
            val head = m.groupValues[1]
            val body = m.groupValues[2]
                .replace(Regex("(?i)\\s+(aur|and|then|phir|fir|phr|uske\\s+baad|iske\\s+baad|after\\s+that|और|फिर|اور|پھر)\\s+")) { conn ->
                    "${protectedToken}W_${conn.groupValues[1]}${protectedToken}"
                }
                .replace(",", "${protectedToken}C${protectedToken}")
            "$head $body"
        }

        val connectorRegex = Regex(
            "(?:\\s*;;\\s*|\\s*;\\s*|\\s*,\\s*|\\s+(?:aur\\s+phir|aur\\s+fir|aur|and|then|phir|fir|phr|baad\\s+mein|uske\\s+baad|iske\\s+baad|after\\s+that|और\\s+फिर|उसके\\s+बाद|इसके\\s+बाद|और|फिर|اور\\s+پھر|اس\\s+کے\\s+بعد|اور|پھر)\\s+)",
            RegexOption.IGNORE_CASE
        )
        return masked.split(connectorRegex)
            .map { seg ->
                seg.replace("${protectedToken}C${protectedToken}", ",")
                    .replace(Regex("${protectedToken}W_([^${protectedToken}]+)${protectedToken}")) { " ${it.groupValues[1]} " }
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.isNotEmpty() }
    }

    private fun parseClause(
        clause: String,
        dictionary: UserDictionaryData,
        currentApp: String,
        currentContact: String,
        activeConfig: CommandConfig?,
        englishConfig: CommandConfig?
    ): List<PlannedStep> {
        val raw = clause.trim()
        val lower = raw.lowercase()
        val out = mutableListOf<PlannedStep>()

        // 1. Handle "<app> khol ... <remaining>" when a single clause contains an app open plus another command
        val trailingParticles = setOf("do", "de", "karo", "kar", "dal", "daal", "دو", "دے", "کرو", "दो", "दे", "करो")
        val kholMidMatch = Regex(
            "^(.+?)\\s+(?:khol\\s+do|kholdo|khol\\s+de|kholko|kholke|kholkar|kholo|khol|open\\s+kardo|open\\s+karo|open\\s+kar|open|खोल\\s+दो|खोल\\s+दे|खोलो|खोल|کھول\\s+دو|کھول\\s+کر|کھولو|کھول)\\s+(.+)$",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (kholMidMatch != null) {
            val left = kholMidMatch.groupValues[1].trim()
            val right = kholMidMatch.groupValues[2].trim()
            val leftTokens = left.split(Regex("\\s+")).size
            val rightIsOnlyParticle = right.lowercase() in trailingParticles
            val looksLikeMessageOpen = readMessageSignals.any { lower.contains(it) } ||
                left.contains("latest", ignoreCase = true) ||
                left.contains("last", ignoreCase = true) ||
                left.contains("one", ignoreCase = true) ||
                left.contains("message", ignoreCase = true) ||
                left.contains("msg", ignoreCase = true) ||
                left.contains("paigham", ignoreCase = true) ||
                left.contains("chat", ignoreCase = true) ||
                left.contains("پیغام", ignoreCase = true) ||
                left.contains("میسج", ignoreCase = true) ||
                left.contains("मैसेज", ignoreCase = true)
            if (leftTokens in 1..2 && !rightIsOnlyParticle && !looksLikeMessageOpen && left.lowercase() !in pronounContacts) {
                val appName = resolveAppToken(left, currentApp)
                out.add(PlannedStep("Open $appName", NovaIntent.OpenApp(appName)))
                out.addAll(parseClause(right, dictionary, appName, currentContact, activeConfig, englishConfig))
                return out
            }
        }

        // 1b. Handle "<contact> ka/ki/ke/k chat kholo / open chat"
        val chatOpenMatch = Regex(
            "^(.+?)\\s+(?:ka|ki|ke|k|का|की|के|کا|کی|کے)?\\s*(?:chat|चैट|چیٹ)\\s+(?:kholo|khol\\s+do|kholdo|khol|kholko|open\\s+karo|open|खोलो|खोल|کھولو|کھول)$",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (chatOpenMatch != null) {
            val rawPerson = chatOpenMatch.groupValues[1].trim()
            val resolvedPerson = resolveContactToken(rawPerson, dictionary, currentContact)
            if (resolvedPerson.isNotBlank()) {
                return listOf(PlannedStep("Open $resolvedPerson chat", NovaIntent.OpenChatByName(resolvedPerson)))
            }
        }

        // 1c. Handle Hindi/Urdu/Dakhni scroll: "neeche scroll karo", "upar scroll karo", "scroll neeche"
        if (lower.contains("scroll") || lower.contains("स्क्रॉल") || lower.contains("سکرول") || lower.contains("اسکرول")) {
            val isDown = lower.contains("neeche") || lower.contains("niche") || lower.contains("down") ||
                lower.contains("नीचे") || lower.contains("نیچے")
            val isUp = lower.contains("upar") || lower.contains("up") || lower.contains("ऊपर") || lower.contains("اوپر")
            if (isDown) return listOf(PlannedStep("Scroll down", NovaIntent.ScrollDown))
            if (isUp) return listOf(PlannedStep("Scroll up", NovaIntent.ScrollUp))
        }

        // 1d. Handle "likho <text>" / "<text> likho" / "type <text>"
        val likhoPrefix = Regex("^(?:likho|likh\\s+do|likhdo|likh\\s+de|likh|type\\s+karo|type\\s+kar|type|लिखो|लिख\\s+दो|लिख|टाइप\\s+करो|لکھو|لکھ\\s+دو|لکھ|ٹائپ\\s+کرو)\\s+(.+)$", RegexOption.IGNORE_CASE).find(raw)
        if (likhoPrefix != null) {
            val textBody = likhoPrefix.groupValues[1].trim()
            if (textBody.isNotBlank()) {
                return listOf(PlannedStep("Type \"$textBody\"", NovaIntent.TypeText(textBody)))
            }
        }
        val likhoSuffix = Regex("^(.+?)\\s+(?:likho|likh\\s+do|likhdo|likh\\s+de|likh|type\\s+karo|type\\s+kar|लिखो|लिख\\s+दो|लिख|टाइप\\s+करो|لکھو|لکھ\\s+دو|لکھ|ٹائپ\\s+کرو)$", RegexOption.IGNORE_CASE).find(raw)
        if (likhoSuffix != null) {
            val textBody = likhoSuffix.groupValues[1].trim()
            if (textBody.isNotBlank()) {
                return listOf(PlannedStep("Type \"$textBody\"", NovaIntent.TypeText(textBody)))
            }
        }

        // 1e. Handle notification shade pull-down vs on-demand notification reader
        if (lower.contains("notification") || lower.contains("notifications") ||
            lower.contains("नोटिफिकेशन") || lower.contains("نوٹیفیکیشن")
        ) {
            val isPullShade = Regex("(?i)\\b(open|show|pull\\s+down|expand)\\s+notifications?\\b").containsMatchIn(lower) ||
                lower.contains("notification shade") || lower.contains("notification panel") || lower.contains("notification bar")
            if (isPullShade) {
                return listOf(PlannedStep("Open notifications", NovaIntent.OpenNotificationShade))
            }
            val appMatch = Regex(
                "^([\\p{L}0-9]+)\\s+(?:ka|ki|ke|from|of)?\\s*notifications?",
                RegexOption.IGNORE_CASE
            ).find(raw)
            val appHint = appMatch?.groupValues?.get(1)?.trim()
                ?.takeUnless { it.lowercase() in setOf("read", "show", "kya", "my", "mere", "latest", "check", "any", "new", "all") }
            return listOf(PlannedStep("Read notifications", NovaIntent.ReadNotifications(appHint)))
        }

        // 1f. Handle offline notes: "note likho buy milk", "save note buy milk", "read my notes"
        if (Regex("(?i)\\b(read|show|list)\\s+(?:my\\s+)?notes?\\b").containsMatchIn(lower) ||
            lower == "notes" || lower == "my notes" || lower.contains("notes padho") || lower.contains("notes dikhao")
        ) {
            return listOf(PlannedStep("Read saved notes", NovaIntent.ReadNotes))
        }
        val noteSaveMatch = Regex(
            "^(?:save\\s+note|take\\s+a?\\s*note|add\\s+note|note\\s+likho|note\\s+karo|note\\s+save\\s+karo|note)\\s*[:\\-]?\\s+(.+)$",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (noteSaveMatch != null) {
            val noteText = noteSaveMatch.groupValues[1].trim()
            if (noteText.isNotBlank()) {
                return listOf(PlannedStep("Save note \"$noteText\"", NovaIntent.SaveNote(noteText)))
            }
        }

        // 1g. Handle voice reminders: "remind me in 10 minutes drink water", "10 min baad yaad dilao medicine"
        if (lower.contains("remind me") || lower.contains("yaad dilao") || lower.contains("reminder") ||
            lower.contains("याद दिलाओ") || lower.contains("یاد دلاؤ")
        ) {
            val timeRegex = Regex("(?i)(?:in\\s+)?(\\d+\\s*(?:sec(?:ond)?s?|min(?:ute)?s?|hr|hrs|hour(?:s)?|ghante|minute|min))(?:\\s+baad)?")
            val timeMatch = timeRegex.find(raw)
            val timeHint = timeMatch?.value?.trim().orEmpty()
            val cleanedText = raw
                .replace(Regex("(?i)\\b(remind me to|remind me|set a reminder to|set reminder|yaad dilao|reminder|to)\\b"), "")
                .replace(timeRegex, "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { "Reminder" }
            if (timeHint.isNotBlank()) {
                return listOf(PlannedStep("Set reminder \"$cleanedText\" ($timeHint)", NovaIntent.CreateReminder(cleanedText, timeHint)))
            }
        }

        // 2. Handle "<contact> ka/ki/ke/k kya message aaya / latest message / paigham padho"
        if (readMessageSignals.any { lower.contains(it) } ||
            ((lower.contains("message") || lower.contains("msg") || lower.contains("paigham") || lower.contains("میسج") || lower.contains("پیغام") || lower.contains("मैसेज")) &&
                (lower.contains("aaya") || lower.contains("aya") || lower.contains("padh") || lower.contains("sunao") || lower.contains("dekho") ||
                    lower.contains("read") || lower.contains("latest") || lower.contains("آیا") || lower.contains("پڑھ") || lower.contains("आया") || lower.contains("पढ़")))
        ) {
            val contactHint = extractSubjectBeforePossessive(raw, dictionary, currentContact)
            if (contactHint.isNotBlank()) {
                out.add(PlannedStep("Find $contactHint chat", NovaIntent.OpenChatByName(contactHint)))
            }
            out.add(PlannedStep("Read latest message", NovaIntent.ReadLatestMessage(contactHint.ifBlank { null })))
            return out
        }

        // 3. Handle reply draft: "uska reply mein <text> bhej dal" / "اسکا جواب میں <text> بھیج دو"
        val replyMatch = Regex(
            "(?:reply\\s+(?:mein|me|mai|with|saying|to)?|jawab\\s+(?:mein|me|mai)?|جواب\\s+(?:میں|دو)|जवाब\\s+(?:में|दो)|रिप्लाई\\s+(?:में|करो))\\s+(.+)",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (replyMatch != null) {
            val afterReply = replyMatch.groupValues[1].trim()
            val msgBody = stripTrailingSendVerbs(afterReply)
                .replace(Regex("^[:\\s]+"), "")
                .trim()
            val targetContact = extractSubjectBeforePossessive(raw, dictionary, currentContact)
                .ifBlank { currentContact }
            if (msgBody.isNotBlank()) {
                out.add(
                    PlannedStep(
                        "Type reply \"$msgBody\" & ask confirmation",
                        NovaIntent.DraftReply(msgBody, targetContact.ifBlank { null })
                    )
                )
                return out
            }
        }

        // 4. Handle "last photo / latest photo <person> ko bhej"
        if ((lower.contains("last photo") || lower.contains("latest photo") || lower.contains("aakhri photo") || lower.contains("pichli photo")) &&
            sendVerbs.any { lower.contains(it) }
        ) {
            val recipient = extractRecipientBeforeKo(raw, dictionary, currentContact)
            val resolved = recipient.ifBlank { currentContact }
            if (resolved.isNotBlank()) {
                out.add(PlannedStep("Share latest photo with $resolved", NovaIntent.ShareLatestPhoto(resolved)))
                return out
            }
            return listOf(PlannedStep("Ask who to send photo to", NovaIntent.Unknown("Who should I send the latest photo to?")))
        }

        // 5. Handle "<app> mein <query> search karo / dhundho"
        val inAppSearchMatch = Regex(
            "^(.+?)\\s+(?:mein|me|mai|pe|par|in|on|में|میں)\\s+(.+?)\\s+(?:search\\s+karo|search\\s+kar|search|dhundho|dhoondo|find|सर्च\\s+करो|सर्च|खोजो|سرچ\\s+کرو|سرچ)$",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (inAppSearchMatch != null) {
            val appRaw = inAppSearchMatch.groupValues[1].trim()
            val query = inAppSearchMatch.groupValues[2].trim()
            val appName = resolveAppToken(appRaw, currentApp)
            if (appName.isNotBlank()) {
                out.add(PlannedStep("Open $appName", NovaIntent.OpenApp(appName)))
            }
            out.add(PlannedStep("Search \"$query\"", NovaIntent.SearchInApp(query)))
            return out
        }

        // 6. Handle "<query> lagao / chala do / play" (e.g., "naat lagao" after opening YouTube)
        val playSuffixMatch = findSuffixMatch(raw, playVerbs)
        if (playSuffixMatch != null) {
            val subject = playSuffixMatch.trim()
            if (subject.isNotBlank() && !subject.lowercase().contains("phone") && !subject.lowercase().contains("call")) {
                out.add(PlannedStep("Search & play \"$subject\"", NovaIntent.SearchInApp(subject)))
                return out
            }
        }

        // 7. Handle brightness/volume relative adjustments across EN / HI / UR / Dakhni
        if (lower.contains("brightness") || lower.contains("roshni") || lower.contains("ब्राइटनेस") ||
            lower.contains("रोशनी") || lower.contains("روشنی") || lower.contains("برائٹنس")
        ) {
            val num = CommandParser.extractNumber(lower)
            if (num != null) {
                return listOf(PlannedStep("Set brightness to $num%", NovaIntent.SetBrightnessPercent(num.coerceIn(1, 100))))
            }
            val down = lower.contains("kam") || lower.contains("thoda kam") || lower.contains("low") ||
                lower.contains("down") || lower.contains("decrease") || lower.contains("dim") ||
                lower.contains("कम") || lower.contains("کم")
            val up = lower.contains("zyada") || lower.contains("badhao") || lower.contains("high") ||
                lower.contains("up") || lower.contains("increase") || lower.contains("बढ़ाओ") ||
                lower.contains("ज्यादा") || lower.contains("زیادہ") || lower.contains("بڑھاؤ")
            if (down || up) {
                return listOf(PlannedStep(if (down) "Decrease brightness" else "Increase brightness", NovaIntent.AdjustBrightness(up = !down)))
            }
        }

        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz") ||
            lower.contains("वॉल्यूम") || lower.contains("आवाज़") || lower.contains("आवाज") ||
            lower.contains("والیوم") || lower.contains("آواز")
        ) {
            val num = CommandParser.extractNumber(lower)
            if (num != null) {
                return listOf(PlannedStep("Set volume to $num%", NovaIntent.SetVolumePercent(num.coerceIn(0, 100))))
            }
            val down = lower.contains("kam") || lower.contains("down") || lower.contains("decrease") ||
                lower.contains("कम") || lower.contains("کم")
            val up = lower.contains("zyada") || lower.contains("badhao") || lower.contains("up") ||
                lower.contains("increase") || lower.contains("बढ़ाओ") || lower.contains("ज्यादा") ||
                lower.contains("زیادہ") || lower.contains("بڑھاؤ")
            if (down || up) {
                return listOf(
                    PlannedStep(
                        if (down) "Decrease volume" else "Increase volume",
                        NovaIntent.AdjustVolume(if (down) VolumeDirection.DOWN else VolumeDirection.UP)
                    )
                )
            }
        }

        // 8. Handle "<person> ko/ku call karo / phone lagao"
        val callSuffix = findSuffixMatch(raw, callVerbs)
        if (callSuffix != null) {
            val target = resolveContactToken(stripTrailingPostposition(callSuffix), dictionary, currentContact)
            if (target.isNotBlank()) {
                return listOf(PlannedStep("Call $target", NovaIntent.CallContact(target)))
            }
        }

        // 9. Handle "<person> ko/ku <msg> bhej dal / send"
        val sendSuffix = findSuffixMatch(raw, sendVerbs)
        if (sendSuffix != null) {
            val koMatch = Regex("^(.+?)\\s+(?:ko|ku|to|को|کو)\\s+(.+)$", RegexOption.IGNORE_CASE).find(sendSuffix)
            if (koMatch != null) {
                val target = resolveContactToken(koMatch.groupValues[1].trim(), dictionary, currentContact)
                val msg = koMatch.groupValues[2].trim()
                if (target.isNotBlank() && msg.isNotBlank()) {
                    return listOf(PlannedStep("Draft WhatsApp to $target: \"$msg\"", NovaIntent.SendWhatsApp(target, msg)))
                }
            } else {
                val target = resolveContactToken(stripTrailingPostposition(sendSuffix), dictionary, currentContact)
                if (target.isNotBlank() && currentContact.isNotBlank()) {
                    return listOf(PlannedStep("Type reply \"$sendSuffix\"", NovaIntent.DraftReply(sendSuffix, currentContact)))
                }
            }
        }

        // 9b. Prioritize explicit system commands (e.g. "open quick settings", "open display settings", "open camera")
        // before generic "open <app>" matching so they never get treated as app names.
        val systemCheck = CommandParser.parse(raw, activeConfig, englishConfig)
        if (systemCheck is NovaIntent.OpenQuickSettings ||
            systemCheck is NovaIntent.OpenPowerMenu ||
            systemCheck is NovaIntent.LockScreen ||
            systemCheck is NovaIntent.TakeScreenshot ||
            systemCheck is NovaIntent.OpenNotificationShade ||
            systemCheck is NovaIntent.ToggleSplitScreen ||
            systemCheck is NovaIntent.OpenSettingPage ||
            systemCheck is NovaIntent.OpenCamera ||
            systemCheck is NovaIntent.SetTimer ||
            systemCheck is NovaIntent.ReadBatteryLevel ||
            systemCheck is NovaIntent.ReadTimeAndDate ||
            systemCheck is NovaIntent.ToggleTorch
        ) {
            return listOf(PlannedStep(raw, systemCheck))
        }

        // 10. Handle "<app> khol / kholko / khol do / open karo / واٹس ایپ کھولو" or "open <app>"
        val openSuffix = findSuffixMatch(raw, openVerbs)
        if (openSuffix != null && openSuffix.isNotBlank()) {
            val appName = resolveAppToken(openSuffix, currentApp)
            if (appName.isNotBlank()) {
                return listOf(PlannedStep("Open $appName", NovaIntent.OpenApp(appName)))
            }
        }
        val openPrefix = findPrefixMatch(raw, openVerbs)
        if (openPrefix != null && openPrefix.isNotBlank()) {
            val appName = resolveAppToken(openPrefix, currentApp)
            if (appName.isNotBlank()) {
                return listOf(PlannedStep("Open $appName", NovaIntent.OpenApp(appName)))
            }
        }

        // 11. Handle normalized phrases through existing CommandParser
        val phraseNormalized = UserDictionaryProcessor.normalizeCustomPhrases(raw, dictionary.customPhrases)
        val parsed = CommandParser.parse(phraseNormalized, activeConfig, englishConfig)
        if (parsed !is NovaIntent.Unknown) {
            return listOf(PlannedStep(raw, parsed))
        }

        // Last attempt directly on raw clause
        val direct = CommandParser.parse(raw, activeConfig, englishConfig)
        return listOf(PlannedStep(raw, direct))
    }

    private fun extractSubjectBeforePossessive(
        text: String,
        dictionary: UserDictionaryData,
        currentContact: String
    ): String {
        val m = Regex(
            "(?:^|\\s)([\\p{L}0-9]+)\\s+(?:ka|ki|ke|k|का|की|के|کا|کی|کے)\\b",
            RegexOption.IGNORE_CASE
        ).find(text)
        val candidate = m?.groupValues?.get(1)?.trim().orEmpty()
        if (candidate.isEmpty()) return ""
        return resolveContactToken(candidate, dictionary, currentContact)
    }

    private fun extractRecipientBeforeKo(
        text: String,
        dictionary: UserDictionaryData,
        currentContact: String
    ): String {
        val cleaned = text.replace(Regex("(?i)(last|latest|aakhri|pichli|آخری|پچھلی|आखिरी|पिछली)\\s+(?:photo|فوٹو|تصویر|फोटो)"), "").trim()
        val m = Regex("^(.+?)\\s+(?:ko|ku|to|को|کو)\\b", RegexOption.IGNORE_CASE).find(cleaned)
        val raw = m?.groupValues?.get(1)?.trim().orEmpty()
        return if (raw.isNotBlank()) resolveContactToken(raw, dictionary, currentContact) else ""
    }

    private fun resolveContactToken(
        raw: String,
        dictionary: UserDictionaryData,
        currentContact: String
    ): String {
        val cleaned = stripTrailingPostposition(raw).trim()
        val lower = cleaned.lowercase()
        if (lower in pronounContacts) {
            return currentContact
        }
        val nick = UserDictionaryProcessor.resolveContactNickname(cleaned, dictionary.nicknames)
        return nick?.contactName ?: cleaned
    }

    private fun resolveAppToken(raw: String, currentApp: String): String {
        val trimmed = raw.trim()
        MultilingualScriptHelper.resolveCrossScriptAppAlias(trimmed)?.let { return it }
        val cleaned = trimmed.replace(Regex("(?i)\\s+(?:app|ko|ku|mein|me|mai|please|plz|ایپ|کو|ऐप|को)$"), "").trim()
        if (cleaned.lowercase() in pronounApps) return currentApp
        return MultilingualScriptHelper.resolveCrossScriptAppAlias(cleaned) ?: cleaned
    }

    private fun stripTrailingPostposition(text: String): String {
        return text.trim()
            .replace(Regex("(?i)\\s+(ko|ku|ka|ki|ke|k|se|par|pe|mein|me|mai|to|for|को|का|की|के|से|کو|کا|کی|کے|سے)$"), "")
            .trim()
    }

    private fun findPrefixMatch(text: String, prefixes: List<String>): String? {
        val lower = text.lowercase().trim()
        for (p in prefixes.sortedByDescending { it.length }) {
            val pl = p.lowercase()
            if (lower.startsWith("$pl ")) {
                return text.substring(p.length).trim()
            }
        }
        return null
    }

    private fun stripTrailingSendVerbs(text: String): String {
        var result = text.trim()
        val sorted = sendVerbs.sortedByDescending { it.length }
        for (v in sorted) {
            val regex = Regex("(?i)\\s+${Regex.escape(v)}$")
            if (regex.containsMatchIn(result)) {
                result = result.replace(regex, "").trim()
                break
            }
        }
        return result
    }

    private fun findSuffixMatch(text: String, suffixes: List<String>): String? {
        val lower = text.lowercase().trim()
        for (s in suffixes.sortedByDescending { it.length }) {
            val sl = s.lowercase()
            if (lower.endsWith(" $sl")) {
                return text.substring(0, text.length - s.length).trim()
            }
        }
        return null
    }
}
