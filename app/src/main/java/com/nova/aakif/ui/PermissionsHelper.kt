package com.nova.aakif.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.nova.aakif.accessibility.NovaAccessibilityService

enum class NovaPermissionId {
    MICROPHONE,
    CONTACTS,
    PHONE,
    SMS,
    NOTIFICATIONS,
    ACCESSIBILITY,
    OVERLAY,
    BATTERY_OPTIMIZATION,
    DEFAULT_ASSISTANT,
    WRITE_SETTINGS,
    DND_ACCESS,
    NOTIFICATION_ACCESS
}

data class PermissionItemState(
    val id: NovaPermissionId,
    val title: String,
    val reason: String,
    val granted: Boolean,
    val isRuntimePermission: Boolean,
    val runtimePermissionName: String? = null
)

object PermissionsHelper {

    fun collectStates(context: Context): List<PermissionItemState> {
        return listOf(
            PermissionItemState(
                id = NovaPermissionId.MICROPHONE,
                title = "Microphone",
                reason = "Required for offline wake word (\"Hey Nova\") and voice commands in all 23 languages.",
                granted = hasRuntime(context, Manifest.permission.RECORD_AUDIO),
                isRuntimePermission = true,
                runtimePermissionName = Manifest.permission.RECORD_AUDIO
            ),
            PermissionItemState(
                id = NovaPermissionId.CONTACTS,
                title = "Contacts",
                reason = "Lets you say \"Call Rahul\" or \"WhatsApp Amma\" matching native & English names.",
                granted = hasRuntime(context, Manifest.permission.READ_CONTACTS),
                isRuntimePermission = true,
                runtimePermissionName = Manifest.permission.READ_CONTACTS
            ),
            PermissionItemState(
                id = NovaPermissionId.PHONE,
                title = "Phone",
                reason = "Places phone calls after you explicitly confirm \"Yes\".",
                granted = hasRuntime(context, Manifest.permission.CALL_PHONE),
                isRuntimePermission = true,
                runtimePermissionName = Manifest.permission.CALL_PHONE
            ),
            PermissionItemState(
                id = NovaPermissionId.SMS,
                title = "SMS",
                reason = "Sends text messages after you review and confirm the recipient and text.",
                granted = hasRuntime(context, Manifest.permission.SEND_SMS),
                isRuntimePermission = true,
                runtimePermissionName = Manifest.permission.SEND_SMS
            ),
            PermissionItemState(
                id = NovaPermissionId.NOTIFICATIONS,
                title = "Notifications",
                reason = "Shows the persistent listening indicator with Stop button, and tap-to-start after reboot.",
                granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    hasRuntime(context, Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    true
                },
                isRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                runtimePermissionName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.POST_NOTIFICATIONS
                } else {
                    null
                }
            ),
            PermissionItemState(
                id = NovaPermissionId.ACCESSIBILITY,
                title = "Accessibility Service",
                reason = "Lets Nova open apps, tap, long press, scroll, type, search, and show numbered item badges. Sensitive screens are blocked.",
                granted = isAccessibilityEnabled(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.OVERLAY,
                title = "Display Over Other Apps",
                reason = "Fallback permission for displaying floating feedback banners across apps.",
                granted = Settings.canDrawOverlays(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.BATTERY_OPTIMIZATION,
                title = "Ignore Battery Optimization",
                reason = "Prevents Android from killing the offline wake-word service in the background.",
                granted = isIgnoringBatteryOptimizations(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.DEFAULT_ASSISTANT,
                title = "Default Digital Assistant",
                reason = "Lets you launch Nova by long-pressing Power/Home and helps restore listening after reboot.",
                granted = isDefaultAssistant(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.WRITE_SETTINGS,
                title = "Modify System Settings",
                reason = "Required to adjust screen brightness, screen timeout, and auto-rotate by voice.",
                granted = Settings.System.canWrite(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.DND_ACCESS,
                title = "Do Not Disturb Access",
                reason = "Required to switch between ringer, silent mode, and Do Not Disturb by voice.",
                granted = hasDndAccess(context),
                isRuntimePermission = false
            ),
            PermissionItemState(
                id = NovaPermissionId.NOTIFICATION_ACCESS,
                title = "Notification Access (Optional)",
                reason = "Lets Nova read incoming non-sensitive notifications aloud when you ask. OTP, password, banking, and payment alerts are always skipped.",
                granted = isNotificationListenerEnabled(context),
                isRuntimePermission = false
            )
        )
    }

    private fun isNotificationListenerEnabled(context: Context): Boolean {
        if (com.nova.aakif.voice.NovaNotificationListenerService.isConnected.value) return true
        val expected = ComponentName(context, com.nova.aakif.voice.NovaNotificationListenerService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return enabled.split(":").any { it.equals(expected, ignoreCase = true) }
    }

    private fun hasDndAccess(context: Context): Boolean {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    private fun hasRuntime(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (NovaAccessibilityService.isConnected.value) return true
        val expected = ComponentName(context, NovaAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isDefaultAssistant(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            ) {
                return true
            }
        }
        val assistant = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
        if (assistant.contains(context.packageName, ignoreCase = true)) {
            return true
        }
        val voiceInteraction = Settings.Secure.getString(context.contentResolver, "voice_interaction_service").orEmpty()
        return voiceInteraction.contains(context.packageName, ignoreCase = true)
    }

    private fun resolveDefaultAssistantSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return candidates.firstOrNull { it.resolveActivity(pm) != null }
            ?: Intent(Settings.ACTION_SETTINGS)
    }

    fun openDefaultAssistantSettings(context: Context) {
        val intent = resolveDefaultAssistantSettingsIntent(context)
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            val fallback = Intent(Settings.ACTION_SETTINGS)
            if (context !is android.app.Activity) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    @SuppressLint("BatteryLife")
    fun buildSettingsIntent(context: Context, id: NovaPermissionId): Intent {
        return when (id) {
            NovaPermissionId.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            NovaPermissionId.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            NovaPermissionId.BATTERY_OPTIMIZATION -> Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            )
            NovaPermissionId.DEFAULT_ASSISTANT -> resolveDefaultAssistantSettingsIntent(context)
            NovaPermissionId.WRITE_SETTINGS -> Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            NovaPermissionId.DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            NovaPermissionId.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            NovaPermissionId.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            else -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    fun launchSpecialPermission(context: Context, id: NovaPermissionId) {
        if (id == NovaPermissionId.DEFAULT_ASSISTANT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                runCatching {
                    val roleIntent = rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                    if (context !is android.app.Activity) {
                        roleIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(roleIntent)
                    return
                }
            }
        }
        val primary = buildSettingsIntent(context, id)
        if (context !is android.app.Activity) {
            primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(primary)
        }.onFailure {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            if (context !is android.app.Activity) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }
}
