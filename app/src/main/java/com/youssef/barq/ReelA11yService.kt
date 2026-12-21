package com.youssef.barq

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

/**
 * The one thing this service does: notice that the app underneath scrolled.
 *
 * The player window takes no touches at all, so a swipe goes straight to Facebook from the first
 * movement. That means our own window never hears it, and this is how we hear it instead: the
 * system tells us the reel view scrolled, and the layer closes on that first scroll.
 *
 * It reads no window content, and it is asked for one event type only.
 */
class ReelA11yService : AccessibilityService() {

    companion object {
        /** Set while the layer is open, cleared when it closes. */
        @Volatile
        var onScroll: (() -> Unit)? = null

        /** Fired when a copy-link item was pressed in the app underneath. */
        @Volatile
        var onCopyClick: (() -> Unit)? = null



        /** Whether the user has switched this service on in the system settings. */
        fun isEnabled(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.resolveInfo?.serviceInfo?.packageName == context.packageName }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED ->
                if (CopyGate.scrollCloses(FloatService.isRunning, onScroll != null)) onScroll?.invoke()
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                // Armed, Facebook only. Nothing is read from the event and nothing is written
                // anywhere: which item was pressed, and in which app, stays on the phone.
                if (!CopyGate.shouldAct(event.packageName?.toString(), FloatService.isRunning)) return
                onCopyClick?.invoke()
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        // Both hooks, not just the scroll: a static reference left behind keeps the service's
        // listener - and through it the floating service - alive after the service is gone.
        onScroll = null
        onCopyClick = null
        super.onDestroy()
    }
}
