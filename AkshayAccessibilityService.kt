package com.akshayai.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

/**
 * User-authorized Accessibility Service for explicit assistant navigation commands.
 *
 * Security invariants:
 * - Only runs if the user manually enables AKSHAY AI in Android Accessibility Settings.
 * - Never executes while the device screen is locked (KeyguardManager check).
 * - Only performs explicit, confirmed user actions (scroll, back, home).
 */
class AkshayAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instanceRef: WeakReference<AkshayAccessibilityService>? = null

        fun isServiceEnabled(): Boolean = instanceRef?.get() != null

        fun performAuthorizedAction(action: String): Boolean {
            val service = instanceRef?.get() ?: return false
            if (service.isDeviceLocked()) return false

            return when (action.uppercase()) {
                "GO_BACK" -> service.performGlobalAction(GLOBAL_ACTION_BACK)
                "GO_HOME" -> service.performGlobalAction(GLOBAL_ACTION_HOME)
                "OPEN_RECENTS" -> service.performGlobalAction(GLOBAL_ACTION_RECENTS)
                "SCROLL_DOWN" -> service.performScroll(upwardSwipe = true)
                "SCROLL_UP" -> service.performScroll(upwardSwipe = false)
                else -> false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive observer: never captures passwords or sensitive text fields.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instanceRef?.clear()
        instanceRef = null
        super.onDestroy()
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return km.isKeyguardLocked
    }

    private fun performScroll(upwardSwipe: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val startY = if (upwardSwipe) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.30f
        val endY = if (upwardSwipe) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.72f

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
