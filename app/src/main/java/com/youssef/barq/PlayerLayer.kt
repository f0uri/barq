package com.youssef.barq

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import kotlin.math.abs
import kotlin.math.min

/**
 * The floating layer: a transparent full-screen view whose only solid part is the video card in
 * the middle. Everything outside the card is transparent and never takes a touch, so the app
 * underneath keeps scrolling.
 */
class PlayerLayer(
    context: Context,
    private val onClose: () -> Unit,
    private val onRetry: () -> Unit,
    private val onTapVideo: () -> Unit = {},
    private val onSwipeDismiss: () -> Unit = {}
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density

    /** A vertical drag past this much is a dismissal, not a scroll. */
    private val dismissSlop = 12f * density
    private var downX = 0f
    private var downY = 0f
    private fun dp(value: Number): Int = (value.toFloat() * density).toInt()

    private val regular = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_regular)
    private val bold = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_bold)

    val card: FrameLayout
    val video: FrameLayout
    private val loading: LinearLayout
    private val failure: LinearLayout
    private val close: FrameLayout
    private val indicator: PlayPause
    private val guide: Guide

    init {
        // Nothing outside the card: no scrim, no touch target, the app below stays live.
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = false
        isFocusable = false
        layoutDirection = View.LAYOUT_DIRECTION_RTL

        card = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xFF000000.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            elevation = dp(18).toFloat()
            clipToOutline = true
            isClickable = true
            setOnClickListener { onTapVideo() }
        }

        // A vertical drag closes the layer, so the reel underneath can be scrolled again. The
        // drag has to clear 12dp and be more vertical than horizontal, so a tap and a sideways
        // gesture are untouched.
        card.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.y - downY
                    val dx = event.x - downX
                    if (abs(dy) > dismissSlop && abs(dy) > abs(dx)) {
                        onSwipeDismiss()
                        true
                    } else false
                }
                else -> false
            }
        }

        video = FrameLayout(context)
        card.addView(video, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        loading = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(Spinner(context), LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            addView(TextView(context).apply {
                text = "جاري تجهيز الفيديو…"
                typeface = regular
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(0xFFE9EEF9.toInt())
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        card.addView(loading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        failure = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            addView(TextView(context).apply {
                text = "ما قدرناش نجيبو الفيديو"
                typeface = bold
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(0xFFE9EEF9.toInt())
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(TextView(context).apply {
                text = "حاول مرة أخرى"
                typeface = bold
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                // White, not the #E9EEF9 used elsewhere: on the fill below, #E9EEF9 measures 4.05:1
                // and white measures 4.71:1.
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(9), dp(18), dp(9))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    // White text sits on this one: the darker red, 4.71:1 (the accent is 3.79:1).
                    setColor(0xFFE0223B.toInt())
                }
                setOnClickListener { onRetry() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        card.addView(failure, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        close = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(19).toFloat()
                setColor(0x99000000.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            addView(GlyphView(context).apply { kind = "close"; tint = 0xFFFFFFFF.toInt() },
                LayoutParams(dp(16), dp(16), Gravity.CENTER))
            setOnClickListener { onClose() }
        }
        card.addView(close, LayoutParams(dp(38), dp(38), Gravity.TOP or Gravity.START).apply {
            topMargin = dp(10)
            marginStart = dp(10)
        })

        indicator = PlayPause(context).apply { alpha = 0f }
        card.addView(indicator, LayoutParams(dp(64), dp(64), Gravity.CENTER))

        guide = Guide(context).apply {
            visibility = View.GONE
            isClickable = false
        }
        card.addView(guide, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        addView(card, LayoutParams(dp(0), dp(0), Gravity.CENTER))
    }

    /** The card is the video: 9:16 inside the screen, with room above and below for the app. */
    fun place(screenWidth: Int, screenHeight: Int, widthFraction: Float = 1f) {
        val width = min((screenWidth * widthFraction).toInt() - dp(24), dp(360))
        val height = min((width * 16f / 9f).toInt(), screenHeight - dp(180))
        val params = card.layoutParams as LayoutParams
        params.width = width
        params.height = height
        card.layoutParams = params
    }

    /**
     * The layer over the reel itself: the window is the video's own rectangle, so the card fills
     * it edge to edge: the window is already the video's own rectangle, so nothing is drawn over
     * the reel's buttons, which stay outside this window and belong to Facebook.
     */
    fun fullBleed() {
        // The window is exactly the video: an opaque black ground, so nothing is composited
        // through the surface.
        setBackgroundColor(0xFF000000.toInt())
        val params = card.layoutParams as LayoutParams
        params.width = LayoutParams.MATCH_PARENT
        params.height = LayoutParams.MATCH_PARENT
        card.layoutParams = params
        card.background = GradientDrawable().apply { setColor(0xFF000000.toInt()) }
    }

    /** A tap on the video: the icon shows, then fades on its own. */
    fun flash(playing: Boolean) {
        showIndicator(playing)
        indicator.animate().cancel()
        indicator.animate().alpha(0f).setStartDelay(650).setDuration(300).start()
    }

    /** The same icon, held still: what a render shows. */
    fun showIndicator(playing: Boolean) {
        indicator.playing = playing
        indicator.alpha = 1f
    }

    /** The strip carries the X when the video window takes no touch; hide the dead one. */
    fun showClose(show: Boolean) {
        close.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** Thin lines on the layer's own edges, so the rectangle can be checked against the reel. */
    fun guides(on: Boolean) {
        guide.visibility = if (on) View.VISIBLE else View.GONE
    }

    fun state(phase: String) {
        loading.visibility = if (phase == "loading") View.VISIBLE else View.GONE
        failure.visibility = if (phase == "failure") View.VISIBLE else View.GONE
        // The tap icon belongs to a playing video, never to a message.
        if (phase != "none") {
            indicator.animate().cancel()
            indicator.alpha = 0f
        }
    }

    /** The loading arc, drawn rather than animated: the same shape on the phone and in a render. */
    private class Spinner(context: Context) : View(context) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * resources.displayMetrics.density
            color = 0xFFFA2D48.toInt()
            strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val inset = stroke.strokeWidth
            val rect = RectF(inset, inset, width - inset, height - inset)
            canvas.drawArc(rect, -90f, 250f, false, stroke)
        }
    }
}

/**
 * The only touchable part of the layer: pause and close, in two small circles.
 *
 * It lives in its own window, above the video window, because the video window takes no touch at
 * all - the reel's own buttons and the first swipe belong to Facebook, not to us.
 */
fun layerButtons(context: Context, onPause: () -> Unit, onClose: () -> Unit): View {
    val density = context.resources.displayMetrics.density
    fun dp(v: Number) = (v.toFloat() * density).toInt()
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val pause = PlayPause(context).apply {
        playing = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x99000000.toInt())
            setStroke(dp(1), 0x33FFFFFF)
        }
        setOnClickListener {
            playing = !playing
            invalidate()
            onPause()
        }
    }
    row.addView(pause, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) })
    val close = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x99000000.toInt())
            setStroke(dp(1), 0x33FFFFFF)
        }
        addView(GlyphView(context).apply { kind = "close"; tint = 0xFFFFFFFF.toInt() },
            FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
        setOnClickListener { onClose() }
    }
    row.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
    return row
}

/** Pause bars or a play triangle, shown on a tap and faded out. */
internal class PlayPause(context: Context) : View(context) {
    var playing: Boolean = true
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawCircle(w / 2f, h / 2f, w * 0.42f, dot)
        if (playing) {
            val bw = w * 0.07f
            val bh = h * 0.30f
            canvas.drawRoundRect(
                w / 2f - bw * 1.9f, h / 2f - bh / 2f, w / 2f - bw * 0.9f, h / 2f + bh / 2f,
                bw * 0.4f, bw * 0.4f, bar
            )
            canvas.drawRoundRect(
                w / 2f + bw * 0.9f, h / 2f - bh / 2f, w / 2f + bw * 1.9f, h / 2f + bh / 2f,
                bw * 0.4f, bw * 0.4f, bar
            )
        } else {
            path.reset()
            path.moveTo(w * 0.42f, h * 0.34f)
            path.lineTo(w * 0.66f, h * 0.50f)
            path.lineTo(w * 0.42f, h * 0.66f)
            path.close()
            canvas.drawPath(path, bar)
        }
    }
}

/** The layer's own boundary, one thin dashed line, for checking the fit. */
internal class Guide(context: Context) : View(context) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = 0x80FFFFFF.toInt()
        pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(6f * resources.displayMetrics.density, 5f * resources.displayMetrics.density), 0f
        )
    }
    override fun onDraw(canvas: Canvas) {
        val inset = line.strokeWidth
        canvas.drawRect(inset, inset, width - inset, height - inset, line)
    }
}

/** A video card placeholder for renders: the same box the SurfaceView will fill. */
internal class VideoStand(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xFF0D1220.toInt(), 0xFF161B2A.toInt(), 0xFF0A0E18.toInt()),
            floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
    }
}
