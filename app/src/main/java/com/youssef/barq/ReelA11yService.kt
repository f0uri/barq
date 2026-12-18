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
                // Only the label of what was pressed is read, never the screen's content.
                val text = event.text.joinToString(" ")
                val desc = event.contentDescription?.toString().orEmpty()
                val packageName = event.packageName?.toString()
                // Every click is logged with what was pressed, so the phone tells us the truth.
                android.util.Log.i(
                    "BarqA11y",
                    "click pkg=" + packageName + " text=[" + text + "] desc=[" + desc + "] armed=" + FloatService.isRunning
                )
                // Armed, Facebook only. The label is not trusted to decide anything.
                if (!CopyGate.shouldAct(packageName, FloatService.isRunning)) return
                onCopyClick?.invoke()
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        onScroll = null
        super.onDestroy()
    }
}
