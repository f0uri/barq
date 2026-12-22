package com.youssef.barq

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * The player's chrome, as the spec lays it out.
 *
 * One class builds it twice: small inside the floating window, large inside the full-screen
 * player. The sizes below are the spec's literals, split into the two scales it names; the
 * colours are برق's own tokens where the spec names theirs, which is the one substitution
 * allowed, and every size, position, gesture and state is the spec's.
 */
class Chrome(
    context: Context,
    private val big: Boolean,
    private val cb: Callbacks
) : FrameLayout(context) {

    interface Callbacks {
        fun onBack()
        fun onClose()
        fun onFullscreen()
        fun onTogglePlay()
        fun onSeek(position: Int, fromUser: Boolean)
        fun onRewind()
        fun onForward()
        fun onSpeed()
        fun onQuality(index: Int)
    }

    private val density = resources.displayMetrics.density
    private fun dp(value: Number): Int = (value.toFloat() * density).toInt()
    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics
    )

    private val regular: Typeface? = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_regular)
    private val bold: Typeface? = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_bold)

    val topBar: LinearLayout
    val centreRow: LinearLayout
    private val bottomBar: LinearLayout
    private val playGlyph: GlyphView
    private val bottomPlay: GlyphView
    private val titleView: TextView
    private val qualityChip: TextView
    private val speedChip: TextView
    private val positionLabel: TextView
    private val durationLabel: TextView
    private val seek: SeekBar
    private val spinner: ProgressBar
    private val qualityPanel: LinearLayout
    private val timingLine: TextView
    private val errorCard: LinearLayout
    private val errorText: TextView
    private val rewind: FrameLayout
    private val forward: FrameLayout
    private val resize: FrameLayout
    private val rotate: FrameLayout
    private var qualities: List<String> = emptyList()
    private var qualityOpen = false
    private var dragging = false

    var speed: Float = 1f
        private set

    /** The corner grip, so the window can size itself from it. */
    val resizeHandle: View get() = resize

    init {
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setBackgroundColor(Color.TRANSPARENT)

        // ---- top bar
        topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC000000.toInt(), Color.TRANSPARENT)
            )
            setPadding(dp(if (big) 8 else 4), dp(2), dp(if (big) 8 else 4), dp(if (big) 18 else 14))
        }
        topBar.addView(iconButton("back", if (big) 22 else 18, if (big) 8 else 6, if (big) 38 else 30) { cb.onBack() })
        titleView = TextView(context).apply {
            typeface = bold
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(if (big) 14f else 12.5f))
            setTextColor(0xFFE9EEF9.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(if (big) 6 else 2), 0, 0, 0)
            visibility = if (big) View.VISIBLE else View.INVISIBLE
        }
        topBar.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        qualityChip = chip(if (big) 12f else 11f) { toggleQuality() }
        qualityChip.visibility = View.GONE
        topBar.addView(qualityChip)
        if (big) {
            topBar.addView(iconButton("fullscreen", 22, 8, 38) { cb.onFullscreen() })
            speedChip = chip(12f) { cb.onSpeed() }
            topBar.addView(speedChip)
        } else {
            topBar.addView(iconButton("fullscreen", 18, 6, 30) { cb.onFullscreen() })
            topBar.addView(iconButton("close", 18, 6, 30) { cb.onClose() })
            speedChip = chip(11f) { cb.onSpeed() }
        }
        addView(topBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // ---- centre transport row
        centreRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        rewind = circleButton("rew", if (big) 24 else 18, if (big) 12 else 9, if (big) 48 else 36, 0x66000000) { cb.onRewind() }
        playGlyph = GlyphView(context).apply { kind = "play"; tint = 0xFFFFFFFF.toInt() }
        val playButton = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFA2D48.toInt())
            }
            addView(playGlyph, LayoutParams(dp(if (big) 32 else 24), dp(if (big) 32 else 24), Gravity.CENTER))
            setOnClickListener { cb.onTogglePlay() }
        }
        forward = circleButton("fwd", if (big) 24 else 18, if (big) 12 else 9, if (big) 48 else 36, 0x66000000) { cb.onForward() }
        val centreParams = LinearLayout.LayoutParams(dp(if (big) 64 else 46), dp(if (big) 64 else 46)).apply {
            marginStart = dp(if (big) 22 else 14)
            marginEnd = dp(if (big) 22 else 14)
        }
        centreRow.addView(rewind)
        centreRow.addView(playButton, centreParams)
        centreRow.addView(forward)
        addView(centreRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        // ---- spinner
        spinner = ProgressBar(context).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFFFA2D48.toInt())
            visibility = View.GONE
        }
        addView(spinner, LayoutParams(dp(if (big) 40 else 32), dp(if (big) 40 else 32), Gravity.CENTER))

        // ---- bottom bar
        bottomBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xCC000000.toInt(), Color.TRANSPARENT)
            )
            setPadding(dp(if (big) 22 else 16), dp(if (big) 8 else 10), dp(if (big) 22 else 16), dp(if (big) 10 else 4))
        }
        if (big) {
            bottomPlay = GlyphView(context).apply { kind = "play"; tint = 0xFFFFFFFF.toInt() }
            bottomBar.addView(FrameLayout(context).apply {
                addView(bottomPlay, LayoutParams(dp(20), dp(20), Gravity.CENTER))
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setOnClickListener { cb.onTogglePlay() }
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
        } else {
            bottomPlay = GlyphView(context)
        }
        positionLabel = timeLabel(if (big) 11.5f else 10.5f)
        seek = SeekBar(context).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFFA2D48.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFFFA2D48.toInt())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x55FFFFFF)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) cb.onSeek(progress, true)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar?) { dragging = false }
            })
        }
        durationLabel = timeLabel(if (big) 11.5f else 10.5f)
        bottomBar.addView(positionLabel)
        bottomBar.addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottomBar.addView(durationLabel)
        if (big) {
            rotate = iconButton("rotate", 20, 8, 36) { rotate() }
            bottomBar.addView(rotate)
        } else {
            rotate = FrameLayout(context)
        }
        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // ---- speed chip, bottom end in the window only
        if (!big) {
            addView(speedChip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(10)
                bottomMargin = dp(34)
            })
        }

        // ---- resize handle
        resize = FrameLayout(context).apply {
            addView(GlyphView(context).apply { kind = "resize"; tint = 0xCCFFFFFF.toInt() }, LayoutParams(dp(18), dp(18), Gravity.CENTER))
            setPadding(dp(6), dp(6), dp(4), dp(4))
        }
        addView(resize, LayoutParams(dp(36), dp(36), Gravity.BOTTOM or Gravity.END))

        // ---- the timing line: shown only when the first frame took long enough to explain
        timingLine = TextView(context).apply {
            typeface = regular
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(if (big) 10.5f else 9.5f))
            setTextColor(0xCCFFFFFF.toInt())
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0x66000000)
            }
            visibility = View.GONE
        }
        addView(timingLine, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            marginStart = dp(10)
            bottomMargin = dp(if (big) 54 else 40)
        })

        // ---- quality panel
        qualityPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xE6101626.toInt())
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
            visibility = View.GONE
        }
        addView(qualityPanel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(40)
            marginEnd = dp(10)
        })

        // ---- error card
        errorCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(if (big) 18 else 14).toFloat()
                setColor(0xE6000000.toInt())
            }
            setPadding(dp(if (big) 22 else 14), dp(if (big) 20 else 10), dp(if (big) 22 else 14), dp(if (big) 18 else 10))
            visibility = View.GONE
        }
        errorText = TextView(context).apply {
            typeface = regular
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(if (big) 13f else 12f))
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        errorCard.addView(errorText)
        errorCard.addView(TextView(context).apply {
            text = "عاود"
            typeface = bold
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(if (big) 13.5f else 12.5f))
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(7), dp(18), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(if (big) 20 else 16).toFloat()
                // White text sits on this one: the darker red, 4.71:1.
                setColor(0xFFE0223B.toInt())
            }
            setOnClickListener { hideError() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(if (big) 14 else 8)
            gravity = Gravity.CENTER
        })
        addView(errorCard, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            marginStart = dp(if (big) 26 else 14)
            marginEnd = dp(if (big) 26 else 14)
        })

        setPlaying(false)
        setSpeed(1f)
    }

    private fun timeLabel(size: Float): TextView = TextView(context).apply {
        typeface = regular
        setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(size))
        setTextColor(Color.WHITE)
        text = "0:00"
    }

    private fun chip(size: Float, onClick: () -> Unit): TextView = TextView(context).apply {
        typeface = bold
        setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(size))
        setTextColor(Color.WHITE)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0x66000000)
        }
        setOnClickListener { onClick() }
    }

    private fun iconButton(kind: String, iconDp: Int, padDp: Int, boxDp: Int, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            addView(GlyphView(context).apply {
                this.kind = kind
                tint = Color.WHITE
            }, LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
            setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(boxDp), dp(boxDp))
        }

    private fun circleButton(kind: String, iconDp: Int, padDp: Int, boxDp: Int, fill: Int, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(fill)
            }
            addView(GlyphView(context).apply {
                this.kind = kind
                tint = Color.WHITE
            }, LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
            setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(boxDp), dp(boxDp))
        }

    // ---- state, from the engine

    fun bind(title: String, qualities: List<String>, selected: Int) {
        titleView.text = title
        this.qualities = qualities
        qualityChip.text = qualities.getOrNull(selected) ?: ""
        qualityChip.visibility = if (qualities.size > 1) View.VISIBLE else View.GONE
        buildQualityRows(selected)
    }

    fun setPlaying(playing: Boolean) {
        playGlyph.kind = if (playing) "pause" else "play"
        bottomPlay.kind = if (playing) "pause" else "play"
    }

    fun setProgress(positionMs: Long, durationMs: Long) {
        positionLabel.text = clock(positionMs)
        durationLabel.text = clock(durationMs)
        if (!dragging && durationMs > 0) {
            seek.progress = ((positionMs * 1000) / durationMs).toInt().coerceIn(0, 1000)
        }
    }

    fun setBuffering(buffering: Boolean) {
        spinner.visibility = if (buffering) View.VISIBLE else View.GONE
    }

    /** «الصفحة 2.3s · probe 0.3s · أول صورة 0.6s», unobtrusive, under the video. */
    fun showTiming(line: String) {
        timingLine.text = line
        timingLine.visibility = if (line.isBlank()) View.GONE else View.VISIBLE
    }

    fun showError(message: String) {
        errorText.text = message
        errorCard.visibility = View.VISIBLE
    }

    fun hideError() {
        errorCard.visibility = View.GONE
        cb.onTogglePlay()
    }

    fun setSpeed(value: Float) {
        speed = value
        speedChip.text = if (value == value.toInt().toFloat()) value.toInt().toString() + "x" else value.toString() + "x"
    }

    private fun rotate() {
        cb.onFullscreen()
    }

    private fun toggleQuality() {
        qualityOpen = !qualityOpen
        qualityPanel.visibility = if (qualityOpen) View.VISIBLE else View.GONE
    }

    private fun buildQualityRows(selected: Int) {
        qualityPanel.removeAllViews()
        qualities.forEachIndexed { index, label ->
            qualityPanel.addView(TextView(context).apply {
                text = label
                typeface = bold
                setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(12f))
                setTextColor(if (index == selected) 0xFFFFFFFF.toInt() else 0xFFE9EEF9.toInt())
                setPadding(dp(14), dp(7), dp(14), dp(7))
                if (index == selected) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        // White at 12sp sits on this chip: the darker red, 4.71:1.
                        setColor(0xFFE0223B.toInt())
                    }
                }
                setOnClickListener {
                    qualityOpen = false
                    qualityPanel.visibility = View.GONE
                    cb.onQuality(index)
                }
            })
        }
    }

    // ---- adaptive layout, per the spec's thresholds

    fun applyAdaptive(widthPx: Int, fullscreen: Boolean) {
        val widthDp = widthPx / density
        val tight = !fullscreen && widthDp < 235f
        rewind.visibility = if (tight) View.GONE else View.VISIBLE
        forward.visibility = if (tight) View.GONE else View.VISIBLE
        speedChip.visibility = if (tight || fullscreen) View.GONE else View.VISIBLE
        titleView.visibility = if (fullscreen || widthDp >= 300f) View.VISIBLE else View.INVISIBLE
        resize.visibility = if (fullscreen) View.GONE else View.VISIBLE
        rotate.visibility = if (fullscreen) View.VISIBLE else View.GONE
    }

    fun showControls(show: Boolean) {
        val target = if (show) View.VISIBLE else View.INVISIBLE
        topBar.visibility = target
        centreRow.visibility = target
        bottomBar.visibility = target
        if (!big) {
            speedChip.visibility = if (show && speedChip.visibility == View.VISIBLE) View.VISIBLE else View.GONE
            resize.visibility = if (show) View.VISIBLE else View.GONE
        }
        if (!show) {
            qualityOpen = false
            qualityPanel.visibility = View.GONE
        }
    }

    fun controlsVisible(): Boolean = topBar.visibility == View.VISIBLE

    private fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return (total / 60).toString() + ":" + (total % 60).toString().padStart(2, '0')
    }
}
