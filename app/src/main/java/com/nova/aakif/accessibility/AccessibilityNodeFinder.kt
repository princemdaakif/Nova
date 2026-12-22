package com.nova.aakif.accessibility

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.nova.aakif.voice.TransliterationMatcher

data class NumberedNode(
    val number: Int,
    val label: String,
    val bounds: Rect,
    val node: AccessibilityNodeInfo,
    val isEditable: Boolean
)

object AccessibilityNodeFinder {

    fun collectInteractiveNodes(root: AccessibilityNodeInfo?): List<NumberedNode> {
        if (root == null) return emptyList()
        val result = mutableListOf<NumberedNode>()
        val seenBounds = HashSet<String>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 450) {
            val node = stack.removeFirst()
            visited++

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val isVisible = node.isVisibleToUser && rect.width() > 6 && rect.height() > 6 &&
                rect.left >= 0 && rect.top >= 0

            if (isVisible && (node.isClickable || node.isLongClickable || node.isEditable)) {
                val label = extractBestLabel(node)
                val key = "${rect.left},${rect.top},${rect.right},${rect.bottom}"
                if (seenBounds.add(key)) {
                    result.add(
                        NumberedNode(
                            number = result.size + 1,
                            label = label,
                            bounds = rect,
                            node = node,
                            isEditable = node.isEditable
                        )
                    )
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return result
    }

    fun findNodeByQuery(root: AccessibilityNodeInfo?, query: String): List<Pair<NumberedNode, Double>> {
        if (root == null || query.isBlank()) return emptyList()
        val candidates = mutableListOf<NumberedNode>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 450) {
            val node = stack.removeFirst()
            visited++
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && rect.width() > 4 && rect.height() > 4) {
                val label = extractBestLabel(node)
                if (label.isNotBlank()) {
                    candidates.add(
                        NumberedNode(
                            number = candidates.size + 1,
                            label = label,
                            bounds = rect,
                            node = node,
                            isEditable = node.isEditable
                        )
                    )
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }

        // Prefer clickable/editable nodes if scores tie
        return TransliterationMatcher.findBestMatches(
            query = query,
            candidates = candidates,
            nameSelector = { it.label },
            threshold = 0.56
        ).sortedWith(
            compareByDescending<Pair<NumberedNode, Double>> { it.second }
                .thenByDescending { it.first.node.isClickable || it.first.node.isEditable }
        )
    }

    fun findClickableAncestorOrSelf(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable || cur.isEditable) return cur
            cur = cur.parent
            depth++
        }
        return node
    }

    fun findEditableNode(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
            if (focused.isEditable && focused.isVisibleToUser) return focused
        }
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 400) {
            val node = stack.removeFirst()
            visited++
            if (node.isEditable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return null
    }

    fun findSearchTriggerOrField(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        var fallbackEditable: AccessibilityNodeInfo? = null
        while (stack.isNotEmpty() && visited < 400) {
            val node = stack.removeFirst()
            visited++
            if (node.isVisibleToUser) {
                val label = extractBestLabel(node).lowercase()
                val viewId = node.viewIdResourceName?.lowercase().orEmpty()
                val isSearchNamed = label.contains("search") || label.contains("खोज") ||
                    label.contains("தேடு") || viewId.contains("search")
                if (node.isEditable && isSearchNamed) return node
                if (isSearchNamed && node.isClickable) return node
                if (node.isEditable && fallbackEditable == null) fallbackEditable = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return fallbackEditable
    }

    fun findScrollableNode(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 400) {
            val node = stack.removeFirst()
            visited++
            if (node.isScrollable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return null
    }

    fun extractBestLabel(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) return text
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotEmpty()) return desc
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hint = node.hintText?.toString()?.trim().orEmpty()
            if (hint.isNotEmpty()) return hint
        }
        return ""
    }
}
