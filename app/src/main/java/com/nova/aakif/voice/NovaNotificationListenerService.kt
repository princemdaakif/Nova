package com.nova.aakif.voice

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

data class CapturedNotification(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAtMs: Long
)

/**
 * Pure JVM privacy filter so OTPs, passwords, banking, and payment notifications
 * are never stored in memory or read aloud.
 */
object SensitiveNotificationFilter {
    private val blockedPackages = listOf(
        "bank", "paytm", "phonepe", "gpay", "tez", "paisa", "bhim", "upi",
        "cred", "mobikwik", "freecharge", "amazonpay",
        "authenticator", "authy", "bitwarden", "1password", "keepass", "lastpass", "wallet"
    )
    private val blockedTerms = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "security code", "pin is", "cvv", "password", "passcode", "2fa", "login code",
        "upi pin", "debited", "credited", "account balance", "bank alert"
    )

    fun isSensitive(packageName: String, title: String, text: String): Boolean {
        val pkgLower = packageName.lowercase()
        if (blockedPackages.any { pkgLower.contains(it) }) return true
        val combined = "$title $text".lowercase()
        return blockedTerms.any { combined.contains(it) }
    }
}

/**
 * On-device notification cache for "read my notifications" on demand.
 * SECURITY:
 * - Never writes notifications to disk or sends them anywhere.
 * - Filters out OTP, password, banking, and payment notifications.
 * - Notification text is strictly untrusted content, never parsed as commands.
 */
class NovaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName == packageName) return
        if (n.isOngoing) return

        val extras = n.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        if (SensitiveNotificationFilter.isSensitive(n.packageName, title, text)) {
            return
        }

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(n.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(n.packageName.substringAfterLast('.'))

        val item = CapturedNotification(
            key = n.key,
            packageName = n.packageName,
            appLabel = appLabel,
            title = title.take(100),
            text = text.take(260),
            postedAtMs = n.postTime
        )
        recentBuffer.removeAll { it.key == item.key }
        recentBuffer.add(0, item)
        while (recentBuffer.size > 15) {
            recentBuffer.removeAt(recentBuffer.size - 1)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val k = sbn?.key ?: return
        recentBuffer.removeAll { it.key == k }
    }

    companion object {
        private val recentBuffer = CopyOnWriteArrayList<CapturedNotification>()
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun recentNotifications(appQuery: String? = null, limit: Int = 5): List<CapturedNotification> {
            val filtered = if (appQuery.isNullOrBlank()) {
                recentBuffer.toList()
            } else {
                val q = appQuery.lowercase().trim()
                recentBuffer.filter {
                    it.appLabel.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            return filtered.take(limit)
        }
    }
}
