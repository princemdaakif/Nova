package com.nova.aakif.accessibility

import android.view.accessibility.AccessibilityNodeInfo

data class ScreenSafetyResult(
    val isSensitive: Boolean,
    val reason: String = ""
)

object SensitiveScreenGuard {

    private val blockedPackageKeywords = listOf(
        "paisa", "phonepe", "paytm", "upi", "bhim", "cred", "dreamplug",
        "mobikwik", "freecharge", "amazonpay", "paypal", "stripe", "razorpay",
        "bank", "sbi", "hdfc", "icici", "axis", "kotak", "bob", "pnb", "canara",
        "indusind", "yesbank", "idfc", "federal", "wallet", "passbook",
        "authenticator", "bitwarden", "1password", "keepass", "lastpass",
        "packageinstaller", "permissioncontroller"
    )

    private val sensitiveTextMarkers = listOf(
        "enter otp", "one time password", "one-time password", "verification code",
        "enter pin", "upi pin", "mpin", "atm pin", "cvv", "card number", "expiry date",
        "net banking", "netbanking", "authorize payment", "pay now", "confirm payment",
        "enter password", "passcode", "unlock wallet", "biometric prompt",
        "ओटीपी", "यूपीआई पिन", "पासवर्ड", "कार्ड नंबर", "पेमेंट",
        "ஓடிபி", "கடவுச்சொல்", "وٹی پی", "پاس ورڈ"
    )

    fun evaluate(root: AccessibilityNodeInfo?, packageName: String?): ScreenSafetyResult {
        val pkg = packageName?.lowercase().orEmpty()
        if (pkg.isNotEmpty() && blockedPackageKeywords.any { pkg.contains(it) }) {
            return ScreenSafetyResult(
                isSensitive = true,
                reason = "Banking, payment, authenticator, or security app ($packageName) is protected."
            )
        }
        if (root == null) return ScreenSafetyResult(isSensitive = false)

        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var inspected = 0
        while (stack.isNotEmpty() && inspected < 350) {
            val node = stack.removeFirst()
            inspected++

            if (node.isPassword) {
                return ScreenSafetyResult(
                    isSensitive = true,
                    reason = "Password or PIN input field detected on screen."
                )
            }

            val combined = buildString {
                node.text?.let { append(it).append(' ') }
                node.contentDescription?.let { append(it).append(' ') }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    node.hintText?.let { append(it).append(' ') }
                }
            }.lowercase()

            if (combined.isNotBlank()) {
                for (marker in sensitiveTextMarkers) {
                    if (combined.contains(marker)) {
                        return ScreenSafetyResult(
                            isSensitive = true,
                            reason = "Protected screen ($marker) detected."
                        )
                    }
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return ScreenSafetyResult(isSensitive = false)
    }

    fun isActionRisky(utteranceOrSummary: String): Boolean {
        val lower = utteranceOrSummary.lowercase()
        val riskyTerms = listOf(
            "buy", "purchase", "checkout", "pay ", "order", "delete", "remove",
            "uninstall", "erase", "transfer", "खरीदें", "भुगतान", "हटाएं", "डिलीट"
        )
        return riskyTerms.any { lower.contains(it) }
    }
}
