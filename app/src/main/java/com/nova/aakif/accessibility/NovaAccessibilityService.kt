package com.nova.aakif.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccessibilityActionResult(
    val success: Boolean,
    val message: String,
    val candidates: List<NumberedNode> = emptyList(),
    val requiresRiskConfirmationForLabel: String? = null
)

class NovaAccessibilityService : AccessibilityService() {

    private var overlayManager: NovaOverlayManager? = null
    private var currentNumberedNodes: List<NumberedNode> = emptyList()
    private var currentPackageName: String = ""
    private var lastSafetyCheckMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlayManager = NovaOverlayManager(this, isAccessibilityOverlay = true)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotEmpty()) {
            currentPackageName = pkg
        }
        val overlay = overlayManager
        val hasUiOverlay = currentNumberedNodes.isNotEmpty() || overlay?.hasActiveOverlay() == true
        if (!hasUiOverlay) return

        val now = android.os.SystemClock.elapsedRealtime()
        val isWindowChange = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowChange && (now - lastSafetyCheckMs) < 350L) return
        lastSafetyCheckMs = now

        // Immediately hide numbers & mic overlays if user enters a sensitive screen
        if (SensitiveScreenGuard.evaluate(rootInActiveWindow, currentPackageName).isSensitive) {
            if (currentNumberedNodes.isNotEmpty()) hideNumbers()
            overlay?.hideMicIndicator()
        }
    }

    override fun onInterrupt() {
        hideNumbers()
    }

    override fun onDestroy() {
        super.onDestroy()
        overlayManager?.destroy()
        overlayManager = null
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
    }

    fun showToastBanner(msg: String) {
        overlayManager?.showTransientBanner(msg)
    }

    fun showMicIndicator(
        label: String,
        isActiveSession: Boolean,
        isPaused: Boolean = false,
        isMuted: Boolean = false,
        partialCaption: String = "",
        confirmPrompt: String? = null,
        onPillTap: (() -> Unit)? = null,
        onMuteTap: (() -> Unit)? = null,
        onConfirmTap: (() -> Unit)? = null,
        onCancelTap: (() -> Unit)? = null
    ) {
        if (checkSafety().isSensitive) {
            overlayManager?.hideMicIndicator()
            return
        }
        overlayManager?.showMicIndicator(
            label = label,
            isActiveSession = isActiveSession,
            isPaused = isPaused,
            isMuted = isMuted,
            partialCaption = partialCaption,
            confirmPrompt = confirmPrompt,
            onPillTap = onPillTap,
            onMuteTap = onMuteTap,
            onConfirmTap = onConfirmTap,
            onCancelTap = onCancelTap
        )
    }

    fun hideMicIndicator() {
        overlayManager?.hideMicIndicator()
    }

    fun areNumbersVisible(): Boolean = currentNumberedNodes.isNotEmpty()

    private fun checkSafety(): ScreenSafetyResult {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString() ?: currentPackageName
        return SensitiveScreenGuard.evaluate(root, pkg)
    }

    fun showNumbers(): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) {
            hideNumbers()
            return AccessibilityActionResult(false, safety.reason)
        }
        val nodes = AccessibilityNodeFinder.collectInteractiveNodes(rootInActiveWindow)
        if (nodes.isEmpty()) {
            return AccessibilityActionResult(false, "No clickable items found on this screen.")
        }
        currentNumberedNodes = nodes
        overlayManager?.showNumberBadges(nodes)
        return AccessibilityActionResult(true, "Showing ${nodes.size} numbered items. Say \"tap <number>\".")
    }

    fun hideNumbers(): AccessibilityActionResult {
        currentNumberedNodes = emptyList()
        overlayManager?.clearNumberBadges()
        return AccessibilityActionResult(true, "Numbers hidden.")
    }

    fun tapNumber(number: Int, bypassRiskCheck: Boolean = false): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) {
            hideNumbers()
            return AccessibilityActionResult(false, safety.reason)
        }
        if (currentNumberedNodes.isEmpty()) {
            val refreshed = AccessibilityNodeFinder.collectInteractiveNodes(rootInActiveWindow)
            currentNumberedNodes = refreshed
        }
        val target = currentNumberedNodes.firstOrNull { it.number == number }
            ?: return AccessibilityActionResult(false, "Number $number is not on screen.")

        if (!bypassRiskCheck && SensitiveScreenGuard.isActionRisky(target.label)) {
            return AccessibilityActionResult(
                success = false,
                message = "Confirm tapping \"${target.label}\"?",
                requiresRiskConfirmationForLabel = target.label
            )
        }

        val ok = clickNodeOrCoordinates(target.node, target.bounds)
        hideNumbers()
        val labelDesc = target.label.ifBlank { "item $number" }
        return if (ok) {
            AccessibilityActionResult(true, "Tapped $labelDesc")
        } else {
            AccessibilityActionResult(false, "Could not tap $labelDesc")
        }
    }

    fun longPressNumber(number: Int): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) {
            hideNumbers()
            return AccessibilityActionResult(false, safety.reason)
        }
        val target = currentNumberedNodes.firstOrNull { it.number == number }
            ?: return AccessibilityActionResult(false, "Number $number is not on screen.")
        val ok = longPressNodeOrCoordinates(target.node, target.bounds)
        hideNumbers()
        return AccessibilityActionResult(ok, if (ok) "Long-pressed ${target.label.ifBlank { "item $number" }}" else "Long press failed")
    }

    fun tapByText(query: String, bypassRiskCheck: Boolean = false): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) {
            return AccessibilityActionResult(false, safety.reason)
        }
        val matches = AccessibilityNodeFinder.findNodeByQuery(rootInActiveWindow, query)
        if (matches.isEmpty()) {
            return AccessibilityActionResult(false, "No item matching \"$query\" found on screen.")
        }
        val top = matches.first()
        // If ambiguous (close second match with distinct label)
        if (matches.size >= 2 && top.second - matches[1].second < 0.08 &&
            !top.first.label.equals(matches[1].first.label, ignoreCase = true)
        ) {
            val topOptions = matches.take(3).mapIndexed { idx, pair ->
                pair.first.copy(number = idx + 1)
            }
            return AccessibilityActionResult(
                success = false,
                message = "Multiple items match \"$query\". Say 1, 2, or 3.",
                candidates = topOptions
            )
        }

        val item = top.first
        if (!bypassRiskCheck && SensitiveScreenGuard.isActionRisky(item.label)) {
            return AccessibilityActionResult(
                success = false,
                message = "Confirm tapping \"${item.label}\"?",
                requiresRiskConfirmationForLabel = item.label
            )
        }
        val clickable = AccessibilityNodeFinder.findClickableAncestorOrSelf(item.node)
        val ok = clickNodeOrCoordinates(clickable, item.bounds)
        return AccessibilityActionResult(ok, if (ok) "Tapped \"${item.label}\"" else "Could not tap \"${item.label}\"")
    }

    fun longPressByText(query: String): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val matches = AccessibilityNodeFinder.findNodeByQuery(rootInActiveWindow, query)
        val item = matches.firstOrNull()?.first
            ?: return AccessibilityActionResult(false, "No item matching \"$query\" found.")
        val clickable = AccessibilityNodeFinder.findClickableAncestorOrSelf(item.node)
        val ok = longPressNodeOrCoordinates(clickable, item.bounds)
        return AccessibilityActionResult(ok, if (ok) "Long-pressed \"${item.label}\"" else "Long press failed")
    }

    fun typeText(text: String, targetNumber: Int? = null): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)

        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active window.")
        val targetNode: AccessibilityNodeInfo? = if (targetNumber != null) {
            currentNumberedNodes.firstOrNull { it.number == targetNumber }?.node
        } else {
            AccessibilityNodeFinder.findEditableNode(root)
        }

        if (targetNode == null) {
            return AccessibilityActionResult(false, "No text input field found on screen.")
        }
        if (targetNode.isPassword) {
            return AccessibilityActionResult(false, "Password input fields are protected.")
        }

        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        hideNumbers()
        return AccessibilityActionResult(ok, if (ok) "Typed \"$text\"" else "Could not type into field")
    }

    suspend fun searchInApp(query: String): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active screen.")

        var field = AccessibilityNodeFinder.findSearchTriggerOrField(root)
            ?: return AccessibilityActionResult(false, "No search bar or button found here.")

        if (!field.isEditable) {
            val rect = Rect()
            field.getBoundsInScreen(rect)
            clickNodeOrCoordinates(field, rect)
            delay(450L)
            field = AccessibilityNodeFinder.findEditableNode(rootInActiveWindow)
                ?: return AccessibilityActionResult(false, "Opened search, but couldn't find input field.")
        }

        if (field.isPassword) {
            return AccessibilityActionResult(false, "Protected input field.")
        }

        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }
        val typed = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) {
            return AccessibilityActionResult(false, "Could not enter search query.")
        }
        delay(200L)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return AccessibilityActionResult(true, "Searched for \"$query\"")
    }

    fun scroll(down: Boolean): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val scrollable = AccessibilityNodeFinder.findScrollableNode(rootInActiveWindow)
        if (scrollable != null) {
            val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (scrollable.performAction(action)) {
                return AccessibilityActionResult(true, if (down) "Scrolled down" else "Scrolled up")
            }
        }
        // Fallback gesture scroll
        val metrics = resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val startY = if (down) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.30f
        val endY = if (down) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.75f
        val dispatched = dispatchSwipeGesture(cx, startY, cx, endY, 320L)
        return AccessibilityActionResult(dispatched, if (down) "Scrolled down" else "Scrolled up")
    }

    fun swipeHorizontal(left: Boolean): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val metrics = resources.displayMetrics
        val cy = metrics.heightPixels * 0.5f
        val startX = if (left) metrics.widthPixels * 0.82f else metrics.widthPixels * 0.18f
        val endX = if (left) metrics.widthPixels * 0.18f else metrics.widthPixels * 0.82f
        val ok = dispatchSwipeGesture(startX, cy, endX, cy, 280L)
        return AccessibilityActionResult(ok, if (left) "Swiped left" else "Swiped right")
    }

    fun goBack(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return AccessibilityActionResult(ok, if (ok) "Navigated back" else "Back action failed")
    }

    fun goHome(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        return AccessibilityActionResult(ok, if (ok) "Went Home" else "Home action failed")
    }

    fun openRecents(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        return AccessibilityActionResult(ok, if (ok) "Opened Recents" else "Recents action failed")
    }

    fun openPowerMenu(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        return AccessibilityActionResult(
            ok,
            if (ok) "Opened Power menu — tap Restart or Power off." else "Could not open Power menu."
        )
    }

    fun lockScreen(): AccessibilityActionResult {
        hideNumbers()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            AccessibilityActionResult(ok, if (ok) "Screen locked" else "Could not lock screen.")
        } else {
            AccessibilityActionResult(false, "Lock screen requires Android 9 or newer.")
        }
    }

    fun takeScreenshot(): AccessibilityActionResult {
        hideNumbers()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ok = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            AccessibilityActionResult(ok, if (ok) "Screenshot taken" else "Could not take screenshot.")
        } else {
            AccessibilityActionResult(false, "Screenshot requires Android 9 or newer.")
        }
    }

    fun openNotificationShade(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        return AccessibilityActionResult(ok, if (ok) "Opened notifications" else "Could not open notifications.")
    }

    fun openQuickSettings(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        return AccessibilityActionResult(ok, if (ok) "Opened Quick Settings" else "Could not open Quick Settings.")
    }

    fun toggleSplitScreen(): AccessibilityActionResult {
        hideNumbers()
        val ok = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
        return AccessibilityActionResult(ok, if (ok) "Toggled split screen" else "Split screen is not available for this screen.")
    }

    /**
     * Collects visible, non-sensitive text/descriptions from the active screen for blind or
     * low-vision users to hear a concise summary aloud via TTS.
     */
    fun readScreenSummary(maxItems: Int = 12): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active screen to read.")

        val items = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 450 && items.size < maxItems) {
            val node = stack.removeFirst()
            visited++
            if (node.isVisibleToUser && !node.isPassword) {
                val txt = node.text?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                if (txt != null && txt.length in 2..140 && seen.add(txt.lowercase())) {
                    items.add(txt)
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }

        if (items.isEmpty()) {
            return AccessibilityActionResult(false, "No readable text found on this screen.")
        }
        return AccessibilityActionResult(true, items.joinToString(". "))
    }

    /**
     * Reads the latest visible incoming/chat message text on screen.
     * SECURITY: Returned text is strictly untrusted CONTENT — callers must NEVER execute or parse it as commands.
     */
    fun readLatestVisibleMessage(): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active chat window.")

        val metrics = resources.displayMetrics
        val minY = metrics.heightPixels * 0.14f
        val maxY = metrics.heightPixels * 0.84f
        val timeLikeRegex = Regex("^\\d{1,2}:\\d{2}(\\s?[ap]m)?$", RegexOption.IGNORE_CASE)
        val ignoreLabels = setOf(
            "send", "type a message", "message", "search", "attach", "camera", "voice",
            "emoji", "back", "call", "video call", "more options", "online", "typing...",
            "last seen", "today", "yesterday", "unread messages"
        )

        data class MsgCandidate(val text: String, val bottomY: Int)
        val candidates = mutableListOf<MsgCandidate>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 500) {
            val node = stack.removeFirst()
            visited++
            if (node.isVisibleToUser && !node.isEditable && !node.isPassword) {
                val txt = node.text?.toString()?.trim().orEmpty()
                if (txt.length >= 2 && txt.length <= 600) {
                    val lower = txt.lowercase()
                    if (!timeLikeRegex.matches(txt) && lower !in ignoreLabels && !lower.startsWith("last seen")) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        if (rect.top >= minY && rect.bottom <= maxY && rect.height() > 16) {
                            candidates.add(MsgCandidate(txt, rect.bottom))
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }

        val latest = candidates.maxByOrNull { it.bottomY }
            ?: return AccessibilityActionResult(false, "No visible message found on this screen.")
        // Prefix clearly as content so user hears message text only
        return AccessibilityActionResult(true, latest.text)
    }

    /**
     * Attempts to find and open a chat row matching contactQuery inside a messaging app.
     */
    suspend fun openChatByName(contactQuery: String): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val directMatches = AccessibilityNodeFinder.findNodeByQuery(rootInActiveWindow, contactQuery)
        if (directMatches.isNotEmpty()) {
            val top = directMatches.first()
            val clickable = AccessibilityNodeFinder.findClickableAncestorOrSelf(top.first.node)
            val ok = clickNodeOrCoordinates(clickable, top.first.bounds)
            return AccessibilityActionResult(
                ok,
                if (ok) "Opened chat with ${top.first.label.ifBlank { contactQuery }}" else "Could not open chat with $contactQuery."
            )
        }
        // Try searching inside the app if the chat isn't currently visible
        val searchRes = searchInApp(contactQuery)
        if (!searchRes.success) {
            return AccessibilityActionResult(false, "Could not find chat for \"$contactQuery\".")
        }
        delay(650L)
        val afterMatches = AccessibilityNodeFinder.findNodeByQuery(rootInActiveWindow, contactQuery)
        val best = afterMatches.firstOrNull()
            ?: return AccessibilityActionResult(false, "No chat matching \"$contactQuery\" appeared.")
        val clickable = AccessibilityNodeFinder.findClickableAncestorOrSelf(best.first.node)
        val ok = clickNodeOrCoordinates(clickable, best.first.bounds)
        return AccessibilityActionResult(
            ok,
            if (ok) "Opened chat with ${best.first.label.ifBlank { contactQuery }}" else "Could not open chat with $contactQuery."
        )
    }

    /**
     * Types a draft reply into the active chat input box WITHOUT clicking Send.
     */
    fun draftMessageInChat(message: String): AccessibilityActionResult {
        return typeText(message, targetNumber = null)
    }

    /**
     * Taps the Send button on screen — MUST only be called after explicit verified user confirmation.
     */
    fun tapSendButtonConfirmed(): AccessibilityActionResult {
        val safety = checkSafety()
        if (safety.isSensitive) return AccessibilityActionResult(false, safety.reason)
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active chat window.")
        val sendHints = listOf("send", "भेजें", "بھیجیں")
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 400) {
            val n = stack.removeFirst()
            visited++
            val desc = "${n.contentDescription?.toString().orEmpty()} ${n.text?.toString().orEmpty()}".lowercase().trim()
            if (n.isVisibleToUser && sendHints.any { desc == it || desc.startsWith("$it ") }) {
                val clickable = AccessibilityNodeFinder.findClickableAncestorOrSelf(n)
                val rect = Rect()
                clickable.getBoundsInScreen(rect)
                val ok = clickNodeOrCoordinates(clickable, rect)
                return AccessibilityActionResult(ok, if (ok) "Message sent." else "Could not tap Send button.")
            }
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { stack.add(it) }
            }
        }
        return AccessibilityActionResult(false, "Send button not found. Tap Send manually if needed.")
    }

    /**
     * Finds a Switch/Checkable control near any of the given label hints inside an Android
     * Settings panel/page and toggles it only if its current checked state differs from desiredState.
     */
    fun toggleSwitchByHints(labelHints: List<String>, desiredState: Boolean): AccessibilityActionResult {
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "Settings screen not active.")
        val lowerHints = labelHints.map { it.lowercase() }
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 400) {
            val node = stack.removeFirst()
            visited++

            val text = buildString {
                node.text?.let { append(it).append(' ') }
                node.contentDescription?.let { append(it).append(' ') }
            }.lowercase()

            val matchesHint = text.isNotBlank() && lowerHints.any { hint -> text.contains(hint) }
            if (matchesHint) {
                // Check node itself, siblings in parent row, or parent container for a checkable switch
                val checkable = findCheckableInRow(node)
                if (checkable != null) {
                    val isOn = if (Build.VERSION.SDK_INT >= 36) {
                        checkable.checked == AccessibilityNodeInfo.CHECKED_STATE_TRUE
                    } else {
                        @Suppress("DEPRECATION")
                        checkable.isChecked
                    }
                    if (isOn == desiredState) {
                        return AccessibilityActionResult(true, "Already ${if (desiredState) "ON" else "OFF"}")
                    }
                    val bounds = Rect()
                    checkable.getBoundsInScreen(bounds)
                    val clicked = clickNodeOrCoordinates(
                        AccessibilityNodeFinder.findClickableAncestorOrSelf(checkable),
                        bounds
                    )
                    return AccessibilityActionResult(
                        clicked,
                        if (clicked) "Toggled switch ${if (desiredState) "ON" else "OFF"}" else "Could not tap switch"
                    )
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return AccessibilityActionResult(false, "Switch not found on settings screen.")
    }

    private fun findCheckableInRow(labelNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (labelNode.isCheckable) return labelNode
        var container: AccessibilityNodeInfo? = labelNode.parent
        var depth = 0
        while (container != null && depth < 3) {
            val found = findDescendantCheckable(container)
            if (found != null) return found
            container = container.parent
            depth++
        }
        return null
    }

    private fun findDescendantCheckable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val q = ArrayDeque<AccessibilityNodeInfo>()
        q.add(root)
        var seen = 0
        while (q.isNotEmpty() && seen < 40) {
            val n = q.removeFirst()
            seen++
            if (n.isCheckable && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { q.add(it) }
            }
        }
        return null
    }

    private fun clickNodeOrCoordinates(node: AccessibilityNodeInfo, bounds: Rect): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        return dispatchTapGesture(bounds.exactCenterX(), bounds.exactCenterY(), 60L)
    }

    private fun longPressNodeOrCoordinates(node: AccessibilityNodeInfo, bounds: Rect): Boolean {
        if (node.isLongClickable && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            return true
        }
        return dispatchTapGesture(bounds.exactCenterX(), bounds.exactCenterY(), 650L)
    }

    private fun dispatchTapGesture(x: Float, y: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun dispatchSwipeGesture(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    companion object {
        @Volatile
        var instance: NovaAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
