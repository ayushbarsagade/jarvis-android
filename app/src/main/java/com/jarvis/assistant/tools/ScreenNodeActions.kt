package com.jarvis.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.service.JarvisAccessibilityService

internal object ScreenNodeActions {
    fun performTapOnNode(
        service: JarvisAccessibilityService,
        number: Int,
        expectedBounds: Rect,
        longPress: Boolean
    ): Boolean {
        val nodes = ScreenSnapshotBuilder.collectRawNodes(service)
        val node = nodes.getOrNull(number - 1)
        if (node != null) {
            val action = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
            var cur: AccessibilityNodeInfo? = node
            repeat(4) {
                if (cur != null) {
                    val actionable = if (longPress) cur!!.isLongClickable else cur!!.isClickable
                    if (actionable && cur!!.performAction(action)) return true
                    cur = cur!!.parent
                }
            }
            if (node.performAction(action)) return true
        }

        val cx = expectedBounds.centerX().toFloat().coerceAtLeast(1f)
        val cy = expectedBounds.centerY().toFloat().coerceAtLeast(1f)
        val path = Path().apply { moveTo(cx, cy) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, if (longPress) 600L else 60L))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    fun performTypeOnNode(
        service: JarvisAccessibilityService,
        number: Int,
        text: String,
        submit: Boolean,
        clearFirst: Boolean
    ): Boolean {
        val nodes = ScreenSnapshotBuilder.collectRawNodes(service)
        val node = nodes.getOrNull(number - 1) ?: return false
        val editNode = if (node.isEditable) node else (findEditableChild(node) ?: node)
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        editNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val finalText = if (clearFirst) text else (editNode.text?.toString().orEmpty()) + text
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        if (!editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        if (submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            editNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return true
    }

    fun performScroll(service: JarvisAccessibilityService, direction: String): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val scrollAction = when (direction) {
            "up", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        val scrollable = findScrollableNode(root, scrollAction)
        if (scrollable != null && scrollable.performAction(scrollAction)) return true

        val dm = service.resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val cy = dm.heightPixels * 0.5f
        val (dx, dy) = when (direction) {
            "up" -> 0f to dm.heightPixels * 0.35f
            "down" -> 0f to -dm.heightPixels * 0.35f
            "left" -> dm.widthPixels * 0.35f to 0f
            "right" -> -dm.widthPixels * 0.35f to 0f
            else -> 0f to -dm.heightPixels * 0.35f
        }
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + dx, cy + dy)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    fun performGlobalKey(service: JarvisAccessibilityService, key: String): Boolean {
        return when (key.trim().lowercase()) {
            "back" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "recents" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            "notifications" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            "enter" -> performEnterOnFocused(service)
            else -> false
        }
    }

    private fun findEditableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditableChild(child)?.let { return it }
        }
        return null
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo, actionId: Int): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isScrollable && node.actionList.any { it.id == actionId }) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findScrollableNode(child, actionId)?.let { return it }
        }
        return null
    }

    private fun performEnterOnFocused(service: JarvisAccessibilityService): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val root = service.rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }
}
