package com.youssef.barq

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * The marks, drawn rather than imported.
 *
 * A vector asset is a file with a licence and a size; these are a dozen lines each, they take the
 * tint and the weight they are given, and they carry no dependency. Sizes are the spec's.
 */
class GlyphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var kind: String = "play"
        set(value) {
            field = value
            invalidate()
        }

    var tint: Int = Color.WHITE
        set(value) {
            field = value
            paint.color = value
            invalidate()
        }

    /** Stroke width in dp for the outlined marks; 0 fills them. */
    var weight: Float = 1.7f
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val unit = minOf(w, h)
        val stroke = weight * resources.displayMetrics.density
        paint.style = if (weight <= 0f) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = stroke
        path.reset()

        when (kind) {
            "play" -> {
                paint.style = Paint.Style.FILL
                path.moveTo(w * 0.30f, h * 0.18f)
                path.lineTo(w * 0.84f, h * 0.50f)
                path.lineTo(w * 0.30f, h * 0.82f)
                path.close()
                canvas.drawPath(path, paint)
            }
            "pause" -> {
                paint.style = Paint.Style.FILL
                rect.set(w * 0.26f, h * 0.16f, w * 0.42f, h * 0.84f)
                canvas.drawRoundRect(rect, w * 0.06f, w * 0.06f, paint)
                rect.set(w * 0.58f, h * 0.16f, w * 0.74f, h * 0.84f)
                canvas.drawRoundRect(rect, w * 0.06f, w * 0.06f, paint)
            }
            "back" -> {
                path.moveTo(w * 0.62f, h * 0.16f)
                path.lineTo(w * 0.28f, h * 0.50f)
                path.lineTo(w * 0.62f, h * 0.84f)
                canvas.drawPath(path, paint)
            }
            "close" -> {
                canvas.drawLine(w * 0.24f, h * 0.24f, w * 0.76f, h * 0.76f, paint)
                canvas.drawLine(w * 0.76f, h * 0.24f, w * 0.24f, h * 0.76f, paint)
            }
            "fullscreen" -> {
                canvas.drawLine(w * 0.16f, h * 0.34f, w * 0.16f, h * 0.16f, paint)
                canvas.drawLine(w * 0.16f, h * 0.16f, w * 0.34f, h * 0.16f, paint)
                canvas.drawLine(w * 0.84f, h * 0.66f, w * 0.84f, h * 0.84f, paint)
                canvas.drawLine(w * 0.84f, h * 0.84f, w * 0.66f, h * 0.84f, paint)
            }
            "fullscreenExit" -> {
                canvas.drawLine(w * 0.34f, h * 0.16f, w * 0.34f, h * 0.34f, paint)
                canvas.drawLine(w * 0.34f, h * 0.34f, w * 0.16f, h * 0.34f, paint)
                canvas.drawLine(w * 0.66f, h * 0.84f, w * 0.66f, h * 0.66f, paint)
                canvas.drawLine(w * 0.66f, h * 0.66f, w * 0.84f, h * 0.66f, paint)
            }
            "chevron" -> {
                path.moveTo(w * 0.30f, h * 0.24f)
                path.lineTo(w * 0.66f, h * 0.50f)
                path.lineTo(w * 0.30f, h * 0.76f)
                canvas.drawPath(path, paint)
            }
            "rew" -> {
                canvas.drawArc(rect.apply { set(w * 0.14f, h * 0.18f, w * 0.86f, h * 0.90f) }, 210f, 240f, false, paint)
                path.moveTo(w * 0.14f, h * 0.30f)
                path.lineTo(w * 0.14f, h * 0.10f)
                path.lineTo(w * 0.32f, h * 0.20f)
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            "fwd" -> {
                canvas.drawArc(rect.apply { set(w * 0.14f, h * 0.18f, w * 0.86f, h * 0.90f) }, 90f, 240f, false, paint)
                path.moveTo(w * 0.86f, h * 0.30f)
                path.lineTo(w * 0.86f, h * 0.10f)
                path.lineTo(w * 0.68f, h * 0.20f)
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            "resize" -> {
                canvas.drawLine(w * 0.70f, h * 0.30f, w * 0.30f, h * 0.70f, paint)
                canvas.drawLine(w * 0.30f, h * 0.70f, w * 0.30f, h * 0.50f, paint)
                canvas.drawLine(w * 0.30f, h * 0.70f, w * 0.50f, h * 0.70f, paint)
            }
            "rotate" -> {
                canvas.drawArc(rect.apply { set(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f) }, 40f, 280f, false, paint)
                path.moveTo(w * 0.82f, h * 0.16f)
                path.lineTo(w * 0.90f, h * 0.38f)
                path.lineTo(w * 0.68f, h * 0.34f)
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            "mark" -> {
                paint.style = Paint.Style.FILL
                path.moveTo(w * 0.56f, h * 0.06f)
                path.lineTo(w * 0.22f, h * 0.55f)
                path.lineTo(w * 0.47f, h * 0.55f)
                path.lineTo(w * 0.41f, h * 0.94f)
                path.lineTo(w * 0.78f, h * 0.44f)
                path.lineTo(w * 0.53f, h * 0.44f)
                path.close()
                canvas.drawPath(path, paint)
            }
        }
        // Keep the reference used, so the compiler does not warn on an unused local.
        if (unit < 0f) paint.color = tint
    }
}
