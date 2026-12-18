package com.youssef.barq

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The input panel as it is drawn by this build, in the two states that were reported broken:
 * after a paste (the field filled) and after a tap outside the card (the panel still up).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class InputPanelRenderTest {

    private val link = "https://www.facebook.com/reel/682865820350105"

    @Test
    fun pasteFillsTheFieldAndAnOutsideTapKeepsThePanel() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        root.setBackgroundColor(0xFF0E0E12.toInt())
        activity.setContentView(root)

        var closed = false
        var submitted = ""
        val panel = InputPanel(activity, onClose = { closed = true }, onSubmit = { submitted = it })
        root.addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()

        // The paste chip: the clipboard holds a reel link, the chip is pressed.
        val clip = activity.getSystemService(ClipboardManager::class.java)
        clip.setPrimaryClip(ClipData.newPlainText("", link))
        panel.pasteFromClipboard()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("the paste must hand the extracted link over", link, submitted)
        val shown = panel.field.text.toString()
        assertTrue("the field must show the host at the start, not only the tail: $shown", shown.startsWith("facebook.com"))
        assertTrue("the field must shorten the middle: $shown", shown.contains("…"))
        assertTrue("the field must keep the tail: $shown", shown.endsWith("20350105"))
        assertFalse("paste must not close the panel", closed)
        assertTrue("the panel must still be attached", panel.parent != null)
        println("METRICS paint=" + panel.field.paint.measureText(panel.field.text.toString()) + " size=" + panel.field.textSize)
        println("SHOWN [" + panel.field.layout.text + "] ellStart=" + panel.field.layout.getEllipsisStart(0) + " ellCount=" + panel.field.layout.getEllipsisCount(0) + " scrollX=" + panel.field.scrollX)
        println("MEASURED card=${panel.getChildAt(0).width} field=${panel.field.width} text=${panel.field.layout?.width} panel=${panel.width}")
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        panel.captureRoboImage("build/screenshots/20_paste_filled.png")

        // A tap on the backdrop, well outside the card.
        panel.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 12f, 12f, 0))
        panel.dispatchTouchEvent(MotionEvent.obtain(0L, 12L, MotionEvent.ACTION_UP, 12f, 12f, 0))
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("a backdrop tap must not close the panel", closed)
        assertEquals("the panel must still be showing", View.VISIBLE, panel.visibility)
        assertNotNull("the panel must still be attached", panel.parent)

        // The field still holds the link: submitting it again hands the same address over.
        submitted = ""
        panel.submit()
        assertEquals("the field must still hold the pasted link", link, submitted)
        panel.captureRoboImage("build/screenshots/21_panel_after_outside_tap.png")
    }
}
