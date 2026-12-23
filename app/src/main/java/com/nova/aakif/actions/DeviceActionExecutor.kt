package com.nova.aakif.actions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.nova.aakif.accessibility.NovaAccessibilityService
import com.nova.aakif.accessibility.NumberedNode
import com.nova.aakif.data.local.NovaLocalToolsProcessor
import com.nova.aakif.data.local.NovaLocalToolsStore
import com.nova.aakif.data.local.NovaPreferences
import com.nova.aakif.data.local.UserDictionaryProcessor
import com.nova.aakif.data.local.UserDictionaryStore
import com.nova.aakif.voice.BiometricGate
import com.nova.aakif.voice.MediaAction
import com.nova.aakif.voice.NovaIntent
import com.nova.aakif.voice.NovaNotificationListenerService
import com.nova.aakif.voice.TransliterationMatcher
import com.nova.aakif.voice.VolumeDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LaunchableApp(
    val label: String,
    val packageName: String
)

data class ContactEntry(
    val name: String,
    val phoneNumber: String
)

sealed interface PendingConfirmation {
    val summary: String

    data class Call(val contact: ContactEntry) : PendingConfirmation {
        override val summary: String = "Call ${contact.name} (${contact.phoneNumber})?"
    }

    data class SendSms(val contact: ContactEntry, val message: String) : PendingConfirmation {
        override val summary: String = "Send SMS to ${contact.name}: \"${message.ifBlank { "(compose)" }}\"?"
    }

    data class SendWhatsApp(val contact: ContactEntry, val message: String) : PendingConfirmation {
        override val summary: String = "Send WhatsApp to ${contact.name}: \"${message.ifBlank { "(open chat)" }}\"?"
    }

    data class RiskyTap(val label: String, val targetNumber: Int? = null, val targetQuery: String? = null) :
        PendingConfirmation {
        override val summary: String = "Confirm action on \"$label\"?"
    }

    data class ToggleSetting(val target: SettingToggleTarget, val enable: Boolean) : PendingConfirmation {
        override val summary: String = "Turn ${if (enable) "ON" else "OFF"} ${target.displayName}?"
    }

    data class OpenSecuritySettings(val query: String) : PendingConfirmation {
        override val summary: String = "Open Security settings (unlock required)?"
    }

    data class SendDraftReply(val messageText: String, val contactHint: String? = null) : PendingConfirmation {
        override val summary: String =
            "Send reply${if (!contactHint.isNullOrBlank()) " to $contactHint" else ""}: \"$messageText\"?"
    }

    data class SharePhoto(val contact: ContactEntry) : PendingConfirmation {
        override val summary: String = "Share a photo with ${contact.name} on WhatsApp?"
    }
}

sealed interface DisambiguationRequest {
    val prompt: String
    val optionLabels: List<String>

    data class Apps(val apps: List<LaunchableApp>) : DisambiguationRequest {
        override val prompt: String = "Which app did you mean?"
        override val optionLabels: List<String> = apps.map { it.label }
    }

    data class Contacts(
        val contacts: List<ContactEntry>,
        val intentKind: ContactActionKind,
        val message: String = ""
    ) : DisambiguationRequest {
        override val prompt: String = "Which contact did you mean?"
        override val optionLabels: List<String> = contacts.map { "${it.name} (${it.phoneNumber})" }
    }

    data class ScreenItems(val items: List<NumberedNode>) : DisambiguationRequest {
        override val prompt: String = "Which screen item did you mean?"
        override val optionLabels: List<String> = items.map { it.label }
    }
}

enum class ContactActionKind { CALL, WHATSAPP, SMS, OPEN }

data class ExecutionOutcome(
    val succeeded: Boolean,
    val responseText: String,
    val pendingConfirmation: PendingConfirmation? = null,
    val disambiguation: DisambiguationRequest? = null
)

class DeviceActionExecutor(
    private val context: Context,
    private val preferences: NovaPreferences,
    private val systemSettingsController: SystemSettingsController = SystemSettingsController(context),
    private val userDictionaryStore: UserDictionaryStore? = null,
    private val localToolsStore: NovaLocalToolsStore? = null
) {

    private fun requireUnlockedForRisky(actionLabel: String): ExecutionOutcome? {
        if (BiometricGate.isPhoneLocked(context)) {
            return ExecutionOutcome(
                succeeded = false,
                responseText = "Please unlock your phone first to $actionLabel."
            )
        }
        return null
    }

    suspend fun execute(
        intent: NovaIntent,
        pendingConfirmation: PendingConfirmation?,
        disambiguation: DisambiguationRequest?
    ): ExecutionOutcome {
        return when (intent) {
            NovaIntent.ConfirmYes -> {
                if (pendingConfirmation == null) {
                    ExecutionOutcome(false, "Nothing is waiting for confirmation.")
                } else {
                    executeConfirmed(pendingConfirmation)
                }
            }

            NovaIntent.ConfirmNo -> {
                if (pendingConfirmation != null || disambiguation != null) {
                    ExecutionOutcome(true, "Cancelled.")
                } else {
                    ExecutionOutcome(false, "Cancelled.")
                }
            }

            is NovaIntent.PickCandidate -> {
                if (disambiguation == null) {
                    ExecutionOutcome(false, "No selection is open.")
                } else {
                    handleSelection(intent.index, disambiguation)
                }
            }

            is NovaIntent.OpenApp -> openAppByQuery(intent.query)
            NovaIntent.ReopenLastApp -> reopenLastApp()
            NovaIntent.OpenLastContact -> openLastContact()
            is NovaIntent.CallContact -> {
                requireUnlockedForRisky("place a call")
                    ?: prepareContactAction(intent.contactQuery, ContactActionKind.CALL)
            }
            is NovaIntent.SendWhatsApp -> {
                requireUnlockedForRisky("send a WhatsApp message")
                    ?: prepareContactAction(intent.contactQuery, ContactActionKind.WHATSAPP, intent.message)
            }
            is NovaIntent.SendSms -> {
                requireUnlockedForRisky("send an SMS")
                    ?: prepareContactAction(intent.contactQuery, ContactActionKind.SMS, intent.message)
            }
            is NovaIntent.SetAlarm -> setAlarm(intent.timeText)
            is NovaIntent.ToggleTorch -> toggleTorch(intent.enable)
            is NovaIntent.AdjustVolume -> adjustVolume(intent.direction)
            is NovaIntent.SetVolumePercent -> {
                val (ok, msg) = systemSettingsController.setVolumePercent(intent.percent)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.SetBrightnessPercent -> {
                val (ok, msg) = systemSettingsController.setBrightnessPercent(intent.percent)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.AdjustBrightness -> {
                val (ok, msg) = systemSettingsController.adjustBrightness(intent.up)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.SetRingerMode -> {
                val (ok, msg) = systemSettingsController.setRingerOrDnd(intent.target)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.SetScreenTimeout -> {
                val (ok, msg) = systemSettingsController.setScreenTimeoutSeconds(intent.seconds)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.SetAutoRotate -> {
                val (ok, msg) = systemSettingsController.setAutoRotate(intent.enable)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.ToggleSystemSetting -> {
                val couldDisconnect = (intent.target == SettingToggleTarget.AIRPLANE_MODE && intent.enable) ||
                    (intent.target != SettingToggleTarget.AIRPLANE_MODE && !intent.enable && intent.target.riskOfDisconnect)
                if (couldDisconnect) {
                    val pending = PendingConfirmation.ToggleSetting(intent.target, intent.enable)
                    ExecutionOutcome(
                        succeeded = true,
                        responseText = "${pending.summary} This may disconnect your device. Say \"Yes\" to confirm or \"No\" to cancel.",
                        pendingConfirmation = pending
                    )
                } else {
                    val (ok, msg) = systemSettingsController.togglePanelSetting(intent.target, intent.enable)
                    ExecutionOutcome(ok, msg)
                }
            }
            is NovaIntent.OpenSettingPage -> {
                val lowerQ = intent.query.lowercase()
                val isSecurity = lowerQ.contains("security") || lowerQ.contains("lock") ||
                    lowerQ.contains("biometric") || lowerQ.contains("privacy") || lowerQ.contains("password")
                if (isSecurity) {
                    requireUnlockedForRisky("open Security settings")?.let { return it }
                }
                val (ok, msg) = systemSettingsController.openSettingPage(intent.query)
                ExecutionOutcome(ok, msg)
            }
            is NovaIntent.MediaControl -> controlMedia(intent.action)

            // Accessibility actions
            NovaIntent.ShowNumbers -> withAccessibility { it.showNumbers() }
            NovaIntent.HideNumbers -> withAccessibility { it.hideNumbers() }
            NovaIntent.ScrollDown -> withAccessibility { it.scroll(down = true) }
            NovaIntent.ScrollUp -> withAccessibility { it.scroll(down = false) }
            NovaIntent.SwipeLeft -> withAccessibility { it.swipeHorizontal(left = true) }
            NovaIntent.SwipeRight -> withAccessibility { it.swipeHorizontal(left = false) }
            NovaIntent.Back -> withAccessibility { it.goBack() }
            NovaIntent.Home -> withAccessibility { it.goHome() }
            NovaIntent.Recents -> withAccessibility { it.openRecents() }
            NovaIntent.OpenPowerMenu -> withAccessibility { it.openPowerMenu() }
            NovaIntent.LockScreen -> withAccessibility { it.lockScreen() }
            NovaIntent.TakeScreenshot -> withAccessibility { it.takeScreenshot() }
            NovaIntent.OpenNotificationShade -> withAccessibility { it.openNotificationShade() }
            NovaIntent.OpenQuickSettings -> withAccessibility { it.openQuickSettings() }
            NovaIntent.ToggleSplitScreen -> withAccessibility { it.toggleSplitScreen() }
            is NovaIntent.OpenCamera -> openCamera(intent.front)
            is NovaIntent.SetTimer -> setTimer(intent.durationText)
            NovaIntent.ReadBatteryLevel -> readBatteryLevel()
            is NovaIntent.ReadTimeAndDate -> readTimeOrDate(intent.dateOnly)
            is NovaIntent.TapNumber -> handleTapNumber(intent.number)
            is NovaIntent.LongPressNumber -> withAccessibility { it.longPressNumber(intent.number) }
            is NovaIntent.TapTarget -> handleTapTarget(intent.query)
            is NovaIntent.LongPressTarget -> withAccessibility { it.longPressByText(intent.query) }
            is NovaIntent.TypeText -> withAccessibility { it.typeText(intent.text, intent.targetNumber) }
            is NovaIntent.SearchInApp -> {
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service in Permissions to search inside apps.")
                val res = acc.searchInApp(intent.query)
                ExecutionOutcome(res.success, res.message)
            }
            is NovaIntent.OpenChatByName -> {
                val resolved = resolveNickname(intent.contactQuery)
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service to open chats.")
                val res = acc.openChatByName(resolved)
                if (res.success) preferences.rememberLastContact(resolved, "")
                ExecutionOutcome(res.success, res.message)
            }
            is NovaIntent.ReadLatestMessage -> {
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service to read messages.")
                val res = acc.readLatestVisibleMessage()
                if (!res.success) {
                    ExecutionOutcome(false, res.message)
                } else {
                    // SECURITY: Message text is strictly CONTENT — wrapped & never re-parsed as a command.
                    ExecutionOutcome(true, "Latest message says: \"${res.message}\"")
                }
            }
            is NovaIntent.DraftReply -> {
                requireUnlockedForRisky("draft and send a reply")?.let { return it }
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service to type your reply.")
                val typed = acc.draftMessageInChat(intent.messageText)
                if (!typed.success) {
                    ExecutionOutcome(false, "Could not type your reply: ${typed.message}")
                } else {
                    val contactLabel = intent.contactQuery?.let { resolveNickname(it) }
                    val pending = PendingConfirmation.SendDraftReply(intent.messageText, contactLabel)
                    ExecutionOutcome(
                        succeeded = true,
                        responseText = "Typed reply: \"${intent.messageText}\". Say \"haan\", \"yes\", or \"bhej\" to send, or \"no\" to cancel.",
                        pendingConfirmation = pending
                    )
                }
            }
            is NovaIntent.ShareLatestPhoto -> {
                requireUnlockedForRisky("share a photo")?.let { return it }
                preparePhotoShare(intent.contactQuery)
            }
            is NovaIntent.ReadNotifications -> {
                if (!NovaNotificationListenerService.isConnected.value) {
                    val expected = android.content.ComponentName(context, NovaNotificationListenerService::class.java).flattenToString()
                    val enabledList = android.provider.Settings.Secure.getString(
                        context.contentResolver,
                        "enabled_notification_listeners"
                    ).orEmpty()
                    val msg = if (enabledList.split(":").any { it.equals(expected, ignoreCase = true) }) {
                        "Notification Access is enabled, waiting for Android to reconnect. Try toggling it off and on if needed."
                    } else {
                        "Enable Notification Access in Setup to read notifications on demand."
                    }
                    return ExecutionOutcome(false, msg)
                }
                val items = NovaNotificationListenerService.recentNotifications(intent.appQuery, limit = 5)
                if (items.isEmpty()) {
                    val scope = if (intent.appQuery.isNullOrBlank()) "" else " from ${intent.appQuery}"
                    ExecutionOutcome(true, "No recent non-sensitive notifications$scope.")
                } else {
                    // SECURITY: Untrusted notification text is read aloud strictly as content — never re-parsed as commands.
                    val summary = items.joinToString(". ") { n ->
                        val body = listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString(": ")
                        "${n.appLabel}: $body"
                    }
                    ExecutionOutcome(true, "Recent notifications: $summary")
                }
            }
            is NovaIntent.SaveNote -> {
                val store = localToolsStore ?: return ExecutionOutcome(false, "Offline notes store is unavailable.")
                store.addNote(intent.text)
                ExecutionOutcome(true, "Saved note: \"${intent.text}\".")
            }
            NovaIntent.ReadNotes -> {
                val notes = localToolsStore?.snapshot()?.notes.orEmpty().take(5)
                if (notes.isEmpty()) {
                    ExecutionOutcome(true, "You have no saved notes yet.")
                } else {
                    val summary = notes.mapIndexed { idx, n -> "${idx + 1}. ${n.text}" }.joinToString(". ")
                    ExecutionOutcome(true, "Saved notes: $summary")
                }
            }
            is NovaIntent.CreateReminder -> {
                val store = localToolsStore ?: return ExecutionOutcome(false, "Offline reminders store is unavailable.")
                val triggerMs = NovaLocalToolsProcessor.parseRelativeReminderMs(intent.timeHint)
                    ?: return ExecutionOutcome(false, "Could not understand reminder time \"${intent.timeHint}\". Try \"in 10 minutes\".")
                store.addReminder(intent.text, triggerMs)
                ExecutionOutcome(true, "Reminder set (${intent.timeHint}): \"${intent.text}\".")
            }

            is NovaIntent.Unknown -> {
                if (intent.text.isBlank()) {
                    ExecutionOutcome(false, "Didn't catch anything. Please try again.")
                } else {
                    ExecutionOutcome(false, "Unsure how to handle \"${intent.text}\". Try \"Restart phone\", \"Screenshot\", \"Battery\", \"Brightness 70%\", or \"Open <app>\".")
                }
            }
        }
    }

    private suspend fun executeConfirmed(confirmation: PendingConfirmation): ExecutionOutcome {
        return when (confirmation) {
            is PendingConfirmation.Call -> {
                requireUnlockedForRisky("place a call") ?: performCall(confirmation.contact)
            }
            is PendingConfirmation.SendSms -> {
                requireUnlockedForRisky("send an SMS") ?: performSms(confirmation.contact, confirmation.message)
            }
            is PendingConfirmation.SendWhatsApp -> {
                requireUnlockedForRisky("send a WhatsApp message") ?: performWhatsApp(confirmation.contact, confirmation.message)
            }
            is PendingConfirmation.RiskyTap -> {
                requireUnlockedForRisky("complete \"${confirmation.label}\"")?.let { return it }
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Accessibility service is not connected.")
                val res = if (confirmation.targetNumber != null) {
                    acc.tapNumber(confirmation.targetNumber, bypassRiskCheck = true)
                } else {
                    acc.tapByText(confirmation.targetQuery.orEmpty(), bypassRiskCheck = true)
                }
                ExecutionOutcome(res.success, res.message)
            }
            is PendingConfirmation.ToggleSetting -> {
                if (!confirmation.enable && confirmation.target == SettingToggleTarget.LOCATION) {
                    requireUnlockedForRisky("turn off Location")?.let { return it }
                }
                val (ok, msg) = systemSettingsController.togglePanelSetting(confirmation.target, confirmation.enable)
                ExecutionOutcome(ok, msg)
            }
            is PendingConfirmation.OpenSecuritySettings -> {
                requireUnlockedForRisky("open Security settings")?.let { return it }
                val (ok, msg) = systemSettingsController.openSettingPage(confirmation.query)
                ExecutionOutcome(ok, msg)
            }
            is PendingConfirmation.SendDraftReply -> {
                requireUnlockedForRisky("send a reply")?.let { return it }
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Accessibility service is not connected.")
                val res = acc.tapSendButtonConfirmed()
                ExecutionOutcome(res.success, res.message)
            }
            is PendingConfirmation.SharePhoto -> {
                requireUnlockedForRisky("share a photo")?.let { return it }
                // Zero-permission flow: open WhatsApp chat for the contact so the user selects the photo safely via system picker
                performWhatsApp(confirmation.contact, "")
            }
        }
    }

    private suspend fun handleSelection(index: Int, disambiguation: DisambiguationRequest): ExecutionOutcome {
        return when (disambiguation) {
            is DisambiguationRequest.Apps -> {
                val app = disambiguation.apps.getOrNull(index - 1)
                    ?: return ExecutionOutcome(false, "Invalid choice.")
                launchApp(app)
            }
            is DisambiguationRequest.Contacts -> {
                val contact = disambiguation.contacts.getOrNull(index - 1)
                    ?: return ExecutionOutcome(false, "Invalid choice.")
                preferences.rememberLastContact(contact.name, contact.phoneNumber)
                when (disambiguation.intentKind) {
                    ContactActionKind.CALL -> ExecutionOutcome(true, "Confirm calling ${contact.name}?", PendingConfirmation.Call(contact))
                    ContactActionKind.WHATSAPP -> ExecutionOutcome(true, "Confirm WhatsApp to ${contact.name}?", PendingConfirmation.SendWhatsApp(contact, disambiguation.message))
                    ContactActionKind.SMS -> ExecutionOutcome(true, "Confirm SMS to ${contact.name}?", PendingConfirmation.SendSms(contact, disambiguation.message))
                    ContactActionKind.OPEN -> openContactCard(contact)
                }
            }
            is DisambiguationRequest.ScreenItems -> {
                val item = disambiguation.items.getOrNull(index - 1)
                    ?: return ExecutionOutcome(false, "Invalid choice.")
                val acc = NovaAccessibilityService.instance
                    ?: return ExecutionOutcome(false, "Accessibility service disconnected.")
                val res = acc.tapByText(item.label)
                ExecutionOutcome(res.success, res.message)
            }
        }
    }

    private suspend fun openAppByQuery(query: String): ExecutionOutcome = withContext(Dispatchers.IO) {
        val apps = loadLaunchableApps()
        val aliases = localToolsStore?.snapshot()?.appAliases.orEmpty()
        val matchedAlias = NovaLocalToolsProcessor.resolveAppAlias(query, aliases)
        if (matchedAlias != null) {
            val byPkg = apps.firstOrNull { it.packageName == matchedAlias.packageName && matchedAlias.packageName.isNotBlank() }
                ?: TransliterationMatcher.findBestMatches(matchedAlias.appName, apps, { it.label }, threshold = 0.56)
                    .firstOrNull()?.first
            if (byPkg != null) return@withContext launchApp(byPkg)
        }
        val normalizedQuery = com.nova.aakif.voice.MultilingualScriptHelper.resolveCrossScriptAppAlias(query) ?: query
        val matches = TransliterationMatcher.findBestMatches(normalizedQuery, apps, { it.label }, threshold = 0.56)
        if (matches.isEmpty()) {
            return@withContext ExecutionOutcome(false, "Could not find an app matching \"$query\".")
        }
        val top = matches.first()
        if (matches.size >= 2 && top.second < 0.85 && (top.second - matches[1].second) < 0.08) {
            val topThree = matches.take(3).map { it.first }
            return@withContext ExecutionOutcome(
                succeeded = false,
                responseText = "Multiple apps match \"$query\": ${topThree.mapIndexed { i, a -> "${i + 1}. ${a.label}" }.joinToString(", ")}",
                disambiguation = DisambiguationRequest.Apps(topThree)
            )
        }
        launchApp(top.first)
    }

    private suspend fun launchApp(app: LaunchableApp): ExecutionOutcome {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ExecutionOutcome(false, "Cannot launch ${app.label}.")

        return runCatching {
            context.startActivity(launchIntent)
            preferences.rememberLastApp(app.packageName, app.label)
            ExecutionOutcome(true, "Opened ${app.label}")
        }.getOrElse {
            ExecutionOutcome(false, "Failed to open ${app.label}: ${it.message}")
        }
    }

    private suspend fun reopenLastApp(): ExecutionOutcome {
        val prefs = preferences.current()
        if (prefs.lastAppPackage.isBlank()) {
            return ExecutionOutcome(false, "No previous app remembered yet.")
        }
        return launchApp(LaunchableApp(prefs.lastAppName.ifBlank { prefs.lastAppPackage }, prefs.lastAppPackage))
    }

    private suspend fun openLastContact(): ExecutionOutcome {
        val prefs = preferences.current()
        if (prefs.lastContactName.isBlank() || prefs.lastContactPhone.isBlank()) {
            return ExecutionOutcome(false, "No recent contact remembered yet.")
        }
        return openContactCard(ContactEntry(prefs.lastContactName, prefs.lastContactPhone))
    }

    private fun openContactCard(contact: ContactEntry): ExecutionOutcome {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(contact.phoneNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(dialIntent)
            ExecutionOutcome(true, "Opened ${contact.name}")
        }.getOrElse {
            ExecutionOutcome(false, "Could not open contact ${contact.name}.")
        }
    }

    private suspend fun prepareContactAction(
        query: String,
        kind: ContactActionKind,
        message: String = ""
    ): ExecutionOutcome {
        if (query.isBlank()) {
            return ExecutionOutcome(false, "Please specify a contact name.")
        }
        // Handle "that contact" / "last contact" pronouns
        val lower = query.lowercase().trim()
        if (lower in setOf("that contact", "last contact", "him", "her", "them", "उसे", "उसको")) {
            val prefs = preferences.current()
            if (prefs.lastContactName.isNotBlank() && prefs.lastContactPhone.isNotBlank()) {
                val c = ContactEntry(prefs.lastContactName, prefs.lastContactPhone)
                return buildConfirmationForContact(c, kind, message)
            }
        }

        val hasContactsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        // Check personal nickname mapping first (e.g. "Abba" -> real contact name/phone)
        val nickMatch = userDictionaryStore?.snapshot()?.nicknames?.let {
            UserDictionaryProcessor.resolveContactNickname(query, it)
        }
        if (nickMatch != null && nickMatch.phoneNumber.isNotBlank()) {
            val c = ContactEntry(nickMatch.contactName, nickMatch.phoneNumber)
            preferences.rememberLastContact(c.name, c.phoneNumber)
            return buildConfirmationForContact(c, kind, message)
        }
        val effectiveQuery = nickMatch?.contactName ?: query

        if (!hasContactsPerm) {
            // If query looks like raw digits, allow confirming direct number
            val digits = effectiveQuery.filter { it.isDigit() || it == '+' }
            if (digits.length >= 6) {
                return buildConfirmationForContact(ContactEntry(digits, digits), kind, message)
            }
            return ExecutionOutcome(false, "Contacts permission is required to find \"$effectiveQuery\". Grant it in Setup.")
        }

        val contacts = queryContacts()
        val matches = TransliterationMatcher.findBestMatches(effectiveQuery, contacts, { it.name }, threshold = 0.56)
            .distinctBy { it.first.phoneNumber.takeLast(10) }

        if (matches.isEmpty()) {
            return ExecutionOutcome(false, "No contact matching \"$effectiveQuery\" found.")
        }

        val top = matches.first()
        if (matches.size >= 2 && top.second < 0.88 && (top.second - matches[1].second) < 0.08) {
            val topThree = matches.take(3).map { it.first }
            return ExecutionOutcome(
                succeeded = false,
                responseText = "Multiple contacts match \"$effectiveQuery\": ${topThree.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")}",
                disambiguation = DisambiguationRequest.Contacts(topThree, kind, message)
            )
        }

        val chosen = top.first
        preferences.rememberLastContact(chosen.name, chosen.phoneNumber)
        return buildConfirmationForContact(chosen, kind, message)
    }

    private fun resolveNickname(query: String): String {
        val nick = userDictionaryStore?.snapshot()?.nicknames?.let {
            UserDictionaryProcessor.resolveContactNickname(query, it)
        }
        return nick?.contactName ?: query
    }

    private suspend fun preparePhotoShare(query: String): ExecutionOutcome {
        val resolved = resolveNickname(query)
        val nickEntry = userDictionaryStore?.snapshot()?.nicknames?.let {
            UserDictionaryProcessor.resolveContactNickname(query, it)
        }
        val contact = if (nickEntry != null && nickEntry.phoneNumber.isNotBlank()) {
            ContactEntry(nickEntry.contactName, nickEntry.phoneNumber)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            TransliterationMatcher.findBestMatches(resolved, queryContacts(), { it.name }, threshold = 0.56)
                .firstOrNull()?.first
        } else null

        if (contact == null) {
            return ExecutionOutcome(false, "Could not find contact \"$resolved\" to share a photo.")
        }
        preferences.rememberLastContact(contact.name, contact.phoneNumber)
        val pending = PendingConfirmation.SharePhoto(contact)
        return ExecutionOutcome(
            succeeded = true,
            responseText = "${pending.summary} Say \"haan\", \"yes\", or \"bhej\" to open WhatsApp and pick the photo.",
            pendingConfirmation = pending
        )
    }

    private fun buildConfirmationForContact(
        contact: ContactEntry,
        kind: ContactActionKind,
        message: String
    ): ExecutionOutcome {
        val pending = when (kind) {
            ContactActionKind.CALL -> PendingConfirmation.Call(contact)
            ContactActionKind.SMS -> PendingConfirmation.SendSms(contact, message)
            ContactActionKind.WHATSAPP -> PendingConfirmation.SendWhatsApp(contact, message)
            ContactActionKind.OPEN -> return openContactCard(contact)
        }
        return ExecutionOutcome(
            succeeded = true,
            responseText = "${pending.summary} Say \"Yes\" to confirm or \"No\" to cancel.",
            pendingConfirmation = pending
        )
    }

    private fun performCall(contact: ContactEntry): ExecutionOutcome {
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(contact.phoneNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ExecutionOutcome(true, if (hasCallPerm) "Calling ${contact.name}" else "Opened dialer for ${contact.name}")
        }.getOrElse {
            ExecutionOutcome(false, "Could not start call: ${it.message}")
        }
    }

    private fun performSms(contact: ContactEntry, message: String): ExecutionOutcome {
        val hasSmsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (hasSmsPerm && message.isNotBlank()) {
            return runCatching {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                val parts = smsManager.divideMessage(message)
                smsManager.sendMultipartTextMessage(contact.phoneNumber, null, parts, null, null)
                ExecutionOutcome(true, "Sent SMS to ${contact.name}")
            }.getOrElse {
                openSmsComposer(contact, message)
            }
        }
        return openSmsComposer(contact, message)
    }

    private fun openSmsComposer(contact: ContactEntry, message: String): ExecutionOutcome {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(contact.phoneNumber)}")).apply {
            if (message.isNotBlank()) putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ExecutionOutcome(true, "Opened SMS to ${contact.name}")
        }.getOrElse {
            ExecutionOutcome(false, "No SMS app available.")
        }
    }

    private fun performWhatsApp(contact: ContactEntry, message: String): ExecutionOutcome {
        val normalizedPhone = contact.phoneNumber.filter { it.isDigit() }
        val encodedMsg = Uri.encode(message)
        val uri = if (normalizedPhone.isNotBlank()) {
            "https://wa.me/$normalizedPhone" + if (message.isNotBlank()) "?text=$encodedMsg" else ""
        } else {
            "https://wa.me/?text=$encodedMsg"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ExecutionOutcome(true, "Opened WhatsApp for ${contact.name}")
        }.getOrElse {
            ExecutionOutcome(false, "WhatsApp could not be opened.")
        }
    }

    private fun setAlarm(timeText: String): ExecutionOutcome {
        val numbers = Regex("\\d+").findAll(timeText).mapNotNull { it.value.toIntOrNull() }.toList()
        var hour = numbers.getOrNull(0)
        var minute = numbers.getOrNull(1) ?: 0
        val lower = timeText.lowercase()
        if (hour != null) {
            if ((lower.contains("pm") || lower.contains("evening") || lower.contains("night")) && hour in 1..11) {
                hour += 12
            } else if ((lower.contains("am") || lower.contains("morning")) && hour == 12) {
                hour = 0
            }
            hour = hour.coerceIn(0, 23)
            minute = minute.coerceIn(0, 59)
        }
        val intent = if (hour != null) {
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(intent)
            ExecutionOutcome(
                true,
                if (hour != null) String.format(Locale.US, "Alarm screen opened for %02d:%02d", hour, minute) else "Opened Alarms"
            )
        }.getOrElse {
            ExecutionOutcome(false, "No Clock/Alarm app available.")
        }
    }

    private fun openCamera(front: Boolean): ExecutionOutcome {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            if (front) {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ExecutionOutcome(true, if (front) "Opened front camera" else "Opened Camera")
        }.getOrElse {
            ExecutionOutcome(false, "No Camera app available.")
        }
    }

    private fun setTimer(durationText: String): ExecutionOutcome {
        val lower = durationText.lowercase()
        val match = Regex("(\\d+)\\s*(sec(?:ond)?s?|min(?:ute)?s?|hr|hrs|hour(?:s)?|ghante|minute|min)?").find(lower)
        val num = match?.groupValues?.get(1)?.toIntOrNull()
        val unit = match?.groupValues?.get(2).orEmpty()
        val totalSeconds = when {
            num == null -> 0
            unit.startsWith("h") || unit.startsWith("g") -> num * 3600
            unit.startsWith("s") -> num
            else -> num * 60
        }.coerceAtLeast(0)

        val intent = if (totalSeconds > 0) {
            Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, totalSeconds)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(AlarmClock.ACTION_SHOW_TIMERS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(intent)
            val msg = if (totalSeconds > 0) {
                val label = when {
                    totalSeconds >= 3600 -> "${totalSeconds / 3600} hr"
                    totalSeconds >= 60 -> "${totalSeconds / 60} min"
                    else -> "$totalSeconds sec"
                }
                "Timer opened for $label"
            } else {
                "Opened Timers"
            }
            ExecutionOutcome(true, msg)
        }.getOrElse {
            ExecutionOutcome(false, "No Clock/Timer app available.")
        }
    }

    private fun readBatteryLevel(): ExecutionOutcome {
        val bm = context.getSystemService(BatteryManager::class.java)
            ?: return ExecutionOutcome(false, "Battery status unavailable.")
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) bm.isCharging else false
        if (pct in 0..100) {
            val state = if (charging) " and charging" else ""
            return ExecutionOutcome(true, "Battery is at $pct%$state.")
        }
        return ExecutionOutcome(false, "Could not read battery level.")
    }

    private fun readTimeOrDate(dateOnly: Boolean): ExecutionOutcome {
        val now = Date()
        return if (dateOnly) {
            val dateStr = DateFormat.getDateInstance(DateFormat.FULL).format(now)
            ExecutionOutcome(true, "Today is $dateStr.")
        } else {
            val timeStr = DateFormat.getTimeInstance(DateFormat.SHORT).format(now)
            ExecutionOutcome(true, "It's $timeStr.")
        }
    }

    private fun toggleTorch(enable: Boolean): ExecutionOutcome {
        return runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
                ?: return ExecutionOutcome(false, "Camera service unavailable on this device.")
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ExecutionOutcome(false, "No camera flash available on this device.")
            cm.setTorchMode(cameraId, enable)
            ExecutionOutcome(true, if (enable) "Torch turned on" else "Torch turned off")
        }.getOrElse {
            ExecutionOutcome(false, "Could not control torch: ${it.message}")
        }
    }

    private fun adjustVolume(direction: VolumeDirection): ExecutionOutcome {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return ExecutionOutcome(false, "Audio service unavailable.")
        return runCatching {
            when (direction) {
                VolumeDirection.UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                VolumeDirection.DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                VolumeDirection.MUTE -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            }
            val msg = when (direction) {
                VolumeDirection.UP -> "Volume increased"
                VolumeDirection.DOWN -> "Volume decreased"
                VolumeDirection.MUTE -> "Volume muted"
            }
            ExecutionOutcome(true, msg)
        }.getOrElse {
            ExecutionOutcome(false, "Could not adjust volume.")
        }
    }

    private fun controlMedia(action: MediaAction): ExecutionOutcome {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return ExecutionOutcome(false, "Audio service unavailable.")
        val keyCode = when (action) {
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            ExecutionOutcome(true, "Media: ${action.name.lowercase()}")
        }.getOrElse {
            ExecutionOutcome(false, "Could not control media playback.")
        }
    }

    private fun handleTapNumber(number: Int): ExecutionOutcome {
        val acc = NovaAccessibilityService.instance
            ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service in Setup first.")
        val res = acc.tapNumber(number)
        if (res.requiresRiskConfirmationForLabel != null) {
            return ExecutionOutcome(
                succeeded = true,
                responseText = "${res.message} Say \"Yes\" or \"No\".",
                pendingConfirmation = PendingConfirmation.RiskyTap(res.requiresRiskConfirmationForLabel, targetNumber = number)
            )
        }
        return ExecutionOutcome(res.success, res.message)
    }

    private fun handleTapTarget(query: String): ExecutionOutcome {
        val acc = NovaAccessibilityService.instance
            ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service in Setup first.")
        val res = acc.tapByText(query)
        if (res.requiresRiskConfirmationForLabel != null) {
            return ExecutionOutcome(
                succeeded = true,
                responseText = "${res.message} Say \"Yes\" or \"No\".",
                pendingConfirmation = PendingConfirmation.RiskyTap(res.requiresRiskConfirmationForLabel, targetQuery = query)
            )
        }
        if (res.candidates.isNotEmpty()) {
            return ExecutionOutcome(
                succeeded = false,
                responseText = res.message,
                disambiguation = DisambiguationRequest.ScreenItems(res.candidates)
            )
        }
        return ExecutionOutcome(res.success, res.message)
    }

    private inline fun withAccessibility(block: (NovaAccessibilityService) -> com.nova.aakif.accessibility.AccessibilityActionResult): ExecutionOutcome {
        val acc = NovaAccessibilityService.instance
            ?: return ExecutionOutcome(false, "Enable Nova Accessibility Service in Setup to interact with apps.")
        val res = block(acc)
        return ExecutionOutcome(res.success, res.message)
    }

    private fun loadLaunchableApps(): List<LaunchableApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pm = context.packageManager
        val resolved = pm.queryIntentActivities(intent, 0)
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm).toString().trim()
            if (label.isEmpty()) null else LaunchableApp(label, pkg)
        }.distinctBy { it.packageName }
    }

    private fun queryContacts(): List<ContactEntry> {
        val results = mutableListOf<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 1500) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (name.isNotEmpty() && num.isNotEmpty()) {
                        results.add(ContactEntry(name, num))
                    }
                }
            }
        }
        return results
    }
}
