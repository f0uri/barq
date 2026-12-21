package com.youssef.barq

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The vertical drag that closes the layer, and the gestures that must not.
 *
 * The drag has to clear 12dp and be more vertical than horizontal: a tap still plays and pauses,
 * and a sideways movement is not a dismissal.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class PlayerLayerGestureTest {

    private fun layer(dismissed: () -> Unit): Pair<PlayerLayer, FrameLayout> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val panel = PlayerLayer(activity, onClose = {}, onRetry = {}, onSwipeDismiss = dismissed)
        root.addView(panel, FrameLayout.LayoutParams(900, 1800))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 900, 1800)
        shadowOf(Looper.getMainLooper()).idle()
        return panel to root
    }

    private fun drag(panel: PlayerLayer, dx: Float, dy: Float) {
        val card = panel.getChildAt(0)
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(0L, 0L, action, x, y, 0)
            card.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 500f, 900f)
        send(MotionEvent.ACTION_MOVE, 500f + dx, 900f + dy)
        send(MotionEvent.ACTION_UP, 500f + dx, 900f + dy)
    }

    @Test
    fun aShortDragDoesNotCloseIt() {
        var closed = 0
        val (panel, _) = layer { closed++ }
        drag(panel, 0f, 20f) // about 7dp at this density
        assertEquals(0, closed)
    }

    @Test
    fun aSidewaysDragDoesNotCloseIt() {
        var closed = 0
        val (panel, _) = layer { closed++ }
        drag(panel, 260f, 40f)
        assertEquals(0, closed)
    }

    @Test
    fun aVerticalDragPastTheSlopClosesItOnce() {
        var closed = 0
        val (panel, _) = layer { closed++ }
        drag(panel, 0f, 60f) // about 22dp: past the 12dp slop
        assertEquals(1, closed)
    }
}
