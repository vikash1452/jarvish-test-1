package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.automation.SafetyAssessment
import com.example.automation.SafetyGuardrails
import com.example.data.ScreenTargetNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "JarvisAccessibility"

enum class ScrollDirection { UP, DOWN, LEFT, RIGHT }

enum class GlobalNavAction {
    BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, SCREENSHOT
}

sealed interface AccessibilityTapResult {
    data class Executed(val targetLabel: String, val index: Int) : AccessibilityTapResult
    data class SafetyBlocked(
        val target: ScreenTargetNode,
        val assessment: SafetyAssessment
    ) : AccessibilityTapResult
    data class NotFound(val reason: String) : AccessibilityTapResult
}

/**
 * Real Android AccessibilityService powering h4harshill/jarvis-android's signature features:
 * - "Show numbers": enumerates clickable UI elements across any active app
 * - "Tap <N>" / "Tap <label>": clicks nodes with SafetyGuardrails protection
 * - "Scroll down/up/left/right": gesture-dispatched smooth scrolling
 * - "Go back / Home / Recents / Notifications / Screenshot": global actions
 * - "Read screen": summarizes visible on-screen text
 */
class JarvisAccessibilityService : AccessibilityService() {

    private val trackedNodes = mutableMapOf<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.d(TAG, "JarvisAccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (_showNumbersActive.value && event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            scanAndNumberInteractiveElements()
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "JarvisAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        clearTrackedNodes()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        _showNumbersActive.value = false
        _screenTargets.value = emptyList()
        super.onDestroy()
    }

    fun scanAndNumberInteractiveElements(): List<ScreenTargetNode> {
        clearTrackedNodes()
        val root = rootInActiveWindow ?: run {
            _screenTargets.value = emptyList()
            return emptyList()
        }

        val collected = mutableListOf<ScreenTargetNode>()
        var nextIndex = 1

        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || nextIndex > 24) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val isValidBounds = rect.width() >= 24 && rect.height() >= 24 &&
                rect.left >= 0 && rect.top >= 0

            val label = buildNodeLabel(node)
            if (node.isVisibleToUser && node.isClickable && isValidBounds && label.isNotBlank()) {
                val assessment = SafetyGuardrails.assess(label)
                val target = ScreenTargetNode(
                    index = nextIndex,
                    label = label,
                    boundsLeft = rect.left,
                    boundsTop = rect.top,
                    boundsRight = rect.right,
                    boundsBottom = rect.bottom,
                    isSensitive = assessment.isSensitive,
                    sensitiveReason = assessment.riskCategory.ifBlank { null },
                    isSandboxDemo = false
                )
                trackedNodes[nextIndex] = AccessibilityNodeInfo.obtain(node)
                collected.add(target)
                nextIndex++
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i))
            }
        }

        traverse(root)
        _screenTargets.value = collected
        _showNumbersActive.value = collected.isNotEmpty()
        return collected
    }

    fun hideNumbers() {
        _showNumbersActive.value = false
        _screenTargets.value = emptyList()
        clearTrackedNodes()
    }

    fun tapByIndex(
        index: Int,
        safetyGuardrailsEnabled: Boolean,
        bypassSafety: Boolean = false
    ): AccessibilityTapResult {
        if (trackedNodes.isEmpty()) {
            scanAndNumberInteractiveElements()
        }
        val target = _screenTargets.value.firstOrNull { it.index == index }
            ?: return AccessibilityTapResult.NotFound("No element numbered #$index on screen.")

        val assessment = SafetyGuardrails.assess(target.label)
        if (safetyGuardrailsEnabled && !bypassSafety && assessment.isSensitive) {
            return AccessibilityTapResult.SafetyBlocked(target, assessment)
        }

        val node = trackedNodes[index]
        val clicked = if (node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            true
        } else {
            val cx = (target.boundsLeft + target.boundsRight) / 2f
            val cy = (target.boundsTop + target.boundsBottom) / 2f
            dispatchTapGesture(cx, cy)
        }

        return if (clicked) {
            AccessibilityTapResult.Executed(target.label, index)
        } else {
            AccessibilityTapResult.NotFound("Could not dispatch tap for #$index (${target.label}).")
        }
    }

    fun tapByLabel(
        query: String,
        safetyGuardrailsEnabled: Boolean,
        bypassSafety: Boolean = false
    ): AccessibilityTapResult {
        val targets = if (_screenTargets.value.isEmpty()) {
            scanAndNumberInteractiveElements()
        } else {
            _screenTargets.value
        }
        val clean = query.trim().lowercase()
        val match = targets.firstOrNull { it.label.lowercase().contains(clean) }
            ?: return AccessibilityTapResult.NotFound("Could not find \"$query\" on the current screen.")
        return tapByIndex(match.index, safetyGuardrailsEnabled, bypassSafety)
    }

    fun performScroll(direction: ScrollDirection): Boolean {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val path = Path()
        when (direction) {
            ScrollDirection.DOWN -> {
                path.moveTo(w * 0.5f, h * 0.72f)
                path.lineTo(w * 0.5f, h * 0.25f)
            }
            ScrollDirection.UP -> {
                path.moveTo(w * 0.5f, h * 0.28f)
                path.lineTo(w * 0.5f, h * 0.75f)
            }
            ScrollDirection.LEFT -> {
                path.moveTo(w * 0.80f, h * 0.5f)
                path.lineTo(w * 0.20f, h * 0.5f)
            }
            ScrollDirection.RIGHT -> {
                path.moveTo(w * 0.20f, h * 0.5f)
                path.lineTo(w * 0.80f, h * 0.5f)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun performGlobalNavigation(action: GlobalNavAction): Boolean {
        val globalAction = when (action) {
            GlobalNavAction.BACK -> GLOBAL_ACTION_BACK
            GlobalNavAction.HOME -> GLOBAL_ACTION_HOME
            GlobalNavAction.RECENTS -> GLOBAL_ACTION_RECENTS
            GlobalNavAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            GlobalNavAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            GlobalNavAction.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_TAKE_SCREENSHOT
                } else {
                    return false
                }
            }
        }
        return performGlobalAction(globalAction)
    }

    fun readVisibleScreenText(): String {
        val root = rootInActiveWindow ?: return "No active screen content available."
        val snippets = linkedSetOf<String>()

        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null || snippets.size >= 18) return
            if (node.isVisibleToUser) {
                val txt = node.text?.toString()?.trim().orEmpty()
                if (txt.length in 2..120) {
                    snippets.add(txt)
                }
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i))
            }
        }
        walk(root)
        return if (snippets.isEmpty()) {
            "I could not find readable text on the current screen."
        } else {
            snippets.joinToString(" · ")
        }
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun buildNodeLabel(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) return text.take(40)
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotBlank()) return desc.take(40)
        // Check immediate child text
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childText = child.text?.toString()?.trim().orEmpty()
            if (childText.isNotBlank()) return childText.take(40)
            val childDesc = child.contentDescription?.toString()?.trim().orEmpty()
            if (childDesc.isNotBlank()) return childDesc.take(40)
        }
        return ""
    }

    private fun clearTrackedNodes() {
        trackedNodes.values.forEach {
            @Suppress("DEPRECATION")
            runCatching { it.recycle() }
        }
        trackedNodes.clear()
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _screenTargets = MutableStateFlow<List<ScreenTargetNode>>(emptyList())
        val screenTargets: StateFlow<List<ScreenTargetNode>> = _screenTargets.asStateFlow()

        private val _showNumbersActive = MutableStateFlow(false)
        val showNumbersActive: StateFlow<Boolean> = _showNumbersActive.asStateFlow()
    }
}
