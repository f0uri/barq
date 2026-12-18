package com.youssef.barq

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The floating layer in its three states, drawn over a stand-in for the app underneath.
 * The backdrop is a neutral feed, not a copy of any app: only the layer is being designed here.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class PlayerLayerRenderTest {

    @Test
    fun theLayerInThreeStates() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        root.addView(StandInApp(activity), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val layer = PlayerLayer(activity, onClose = {}, onRetry = {}, onTapVideo = {})
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        val d = activity.resources.displayMetrics.density
        val strip = 0
        val frame = OverlayGeometry.videoArea(
            width, height, (88 * d).toInt(), (124 * d).toInt(), strip
        )
        root.addView(layer, FrameLayout.LayoutParams(frame.width, frame.height).apply {
            leftMargin = frame.x
            topMargin = frame.y
        })
        layer.fullBleed()
        layer.showClose(false)
        layer.guides(true)
        // The touchable strip, in its own window in the app: drawn here at the same offset.
        val buttons = layerButtons(activity, onPause = {}, onClose = {})
        root.addView(buttons, FrameLayout.LayoutParams(
            (88 * d).toInt(), (40 * d).toInt()
        ).apply {
            leftMargin = frame.x + frame.width - (88 * d).toInt() - (10 * d).toInt()
            topMargin = frame.y + (10 * d).toInt()
        })
        layer.video.addView(VideoStand(activity), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        layer.state("loading")
        println("FRAME x=" + frame.x + " y=" + frame.y + " w=" + frame.width + " h=" + frame.height + " screen=" + width + "x" + height + " strip=" + strip)

        fun layout() {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, width, height)
            shadowOf(Looper.getMainLooper()).idle()
        }

        layout()
        root.captureRoboImage("build/screenshots/30_layer_loading.png")

        layer.state("none")
        layout()
        root.captureRoboImage("build/screenshots/31_layer_playing.png")

        layer.state("failure")
        layout()
        root.captureRoboImage("build/screenshots/32_layer_failure.png")

    }
}

/** A neutral feed standing in for the app the layer floats over. Not any real app's design. */
private class StandInApp(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF15171C.toInt())
        paint.color = 0xFF1E2128.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), 62f * d, paint)
        paint.color = 0xFF2A2E37.toInt()
        canvas.drawCircle(30f * d, 31f * d, 13f * d, paint)
        canvas.drawRect(56f * d, 22f * d, 160f * d, 40f * d, paint)
        var y = 86f * d
        repeat(3) {
            paint.color = 0xFF1C1F26.toInt()
            val h = 250f * d
            canvas.drawRoundRect(14f * d, y, width - 14f * d, y + h, 16f * d, 16f * d, paint)
            paint.color = 0xFF2A2E37.toInt()
            canvas.drawCircle(34f * d, y + 30f * d, 12f * d, paint)
            canvas.drawRect(54f * d, y + 22f * d, 150f * d, y + 38f * d, paint)
            paint.color = 0xFF23262E.toInt()
            canvas.drawRoundRect(24f * d, y + 56f * d, width - 24f * d, y + h - 60f * d, 12f * d, 12f * d, paint)
            y += h + 16f * d
        }
    }
}
