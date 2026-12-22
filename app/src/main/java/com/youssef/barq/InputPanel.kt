package com.youssef.barq

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.min

/**
 * The input panel: the backdrop, the card, the field, the paste chip, the status line, the
 * spinner and the watch button.
 *
 * It is a view of its own so it can be built, filled and rendered without a service around it.
 *
 * Two rules it holds to, both from him: the paste chip must actually fill the field from the
 * clipboard and start the resolution, and the panel must not close itself - not on a tap outside,
 * not on focus loss. Only the X closes it, and the service closes it when a stream is ready.
 */
class InputPanel(
    context: Context,
    private val onClose: () -> Unit,
    private val onSubmit: (String) -> Unit,
    /** Started while he is still pasting, so the watch tap reads the resolver's five-minute cache. */
    private val onPrefetch: (String) -> Unit = {}
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Number): Int = (value.toFloat() * density).toInt()

    /**
     * The prefetch, debounced.
     *
     * The watcher fires on every keystroke once the text is a valid reel address, and the resolver
     * has no debounce of its own (the 600 ms in BarqApp belongs to the Compose path). Without this
     * a paste would be a burst of requests to Facebook. One address is prefetched once: the last
     * one is remembered, so a long paste does not resolve the same reel again on every character.
     */
    private val prefetchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingPrefetch = ""
    private var donePrefetch = ""

    private val prefetchJob = Runnable {
        val address = pendingPrefetch
        if (address.isNotBlank() && address != donePrefetch) {
            donePrefetch = address
            onPrefetch(address)
        }
    }

    private companion object {
        /** Long enough that a paste is one request, short enough to be done before the tap. */
        const val PREFETCH_DELAY_MS = 600L
    }

    private fun prefetch(address: String) {
        if (address.isBlank() || address == donePrefetch) return
        pendingPrefetch = address
        prefetchHandler.removeCallbacks(prefetchJob)
        prefetchHandler.postDelayed(prefetchJob, PREFETCH_DELAY_MS)
    }

    private val regular = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_regular)
    private val bold = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_bold)

    val field: EditText
    private val status: TextView
    private val spinner: ProgressBar
    private val watch: TextView
    private val card: LinearLayout

    init {
        setBackgroundColor(0xB3000000.toInt())
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        // A tap on the backdrop does nothing at all: the panel stays until the X is pressed.
        isClickable = true
        setOnClickListener { }

        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(0xFF141B2E.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            elevation = dp(12).toFloat()
            setPadding(dp(18), dp(14), dp(18), dp(18))
            isClickable = true
            setOnClickListener { }
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(GlyphView(context).apply {
            kind = "mark"
            tint = 0xFFFA2D48.toInt()
        }, LinearLayout.LayoutParams(dp(24), dp(24)))
        header.addView(TextView(context).apply {
            text = "مشاهدة فيديو"
            typeface = bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(0xFFE9EEF9.toInt())
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(FrameLayout(context).apply {
            addView(GlyphView(context).apply { kind = "close"; tint = 0xFF9AA7C2.toInt() },
                LayoutParams(dp(18), dp(18), Gravity.CENTER))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { onClose() }
        }, LinearLayout.LayoutParams(dp(32), dp(32)))
        card.addView(header)

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF1B2438.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            setPadding(dp(14), dp(2), dp(6), dp(2))
        }
        field = EditText(context).apply {
            hint = "رابط فيديو فيسبوك"
            // No theme underline inside the rounded field.
            background = null
            setPadding(0, dp(10), 0, dp(10))
            setHintTextColor(0xFF828FA9.toInt())
            setTextColor(0xFFE9EEF9.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            // A pasted link is longer than the field: show its middle, not a clipped tail.
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            // Without this a single-line EditText lays its text out at "very wide" and scrolls,
            // so a long pasted link is cut off mid-way instead of showing its middle.
            setHorizontallyScrolling(false)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            // A URL is left-to-right even inside a right-to-left panel: mixing the two draws
            // the text out of its own box.
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        inputRow.addView(field, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val paste = TextView(context).apply {
            text = "لصق"
            typeface = bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFE9EEF9.toInt())
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF1B2438.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            setOnClickListener { pasteFromClipboard() }
        }
        inputRow.addView(paste)
        card.addView(inputRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        status = TextView(context).apply {
            typeface = regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF9AA7C2.toInt())
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        card.addView(status)

        spinner = ProgressBar(context).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFFFA2D48.toInt())
            visibility = View.GONE
        }
        card.addView(spinner, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(10)
        })

        watch = TextView(context).apply {
            text = "مشاهدة"
            gravity = Gravity.CENTER
            typeface = bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            // The fill behind white text: the darker red, 4.71:1. The accent stays for the arc.
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(0xFFE0223B.toInt())
            }
            setOnClickListener { submit() }
        }
        card.addView(watch, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })

        addView(card, LayoutParams(
            min(resources.displayMetrics.widthPixels - dp(28), dp(440)),
            LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))

        field.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                if (full.isNotBlank()) {
                    field.setText(full)
                    field.setSelection(field.text.length)
                }
            } else if (full.isNotBlank()) {
                showShort()
            }
        }

        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }

        // Prefetch while he is still pasting: the tap on watch then reads the five-minute cache.
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (full.isNotBlank() && s?.toString() == middleEllipsis(full, 14, 11)) return
                val address = Links.extract(s?.toString().orEmpty()) ?: return
                if (Links.kind(address) == LinkKind.UNKNOWN) return
                prefetch(address)
            }
        })
    }


    /** The link as pasted, while the field shows its shortened form. */
    private var full: String = ""

    /**
     * Reads the clipboard, fills the field and starts the resolution.
     *
     * The window this sits in is focusable, which is what makes the clipboard readable at all on
     * Android 10 and later; a not-focusable window gets nothing back. If it is still empty, the
     * panel says so instead of doing nothing.
     */
    fun pasteFromClipboard() {
        prefetchHandler.removeCallbacks(prefetchJob)
        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clip?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val address = Links.extract(text)
        if (address == null) {
            setStatus("الحافظة فارغة أو لا تحمل رابطًا", error = true)
            return
        }
        fill(address)
        setStatus("", error = false)
        onSubmit(address)
    }

    /** Fills the field from a link, as a paste would. Used by the test and by a share. */
    fun fill(link: String) {
        full = link
        prefetch(link)
        if (field.hasFocus()) {
            field.setText(link)
        } else {
            showShort()
        }
        field.setSelection(field.text.length)
        field.scrollTo(0, 0)
    }

    /** The host at the start, the tail of the reel id at the end, the middle shortened. */
    private fun showShort() {
        if (full.isBlank()) return
        field.setText(middleEllipsis(full, 14, 11))
        field.setSelection(field.text.length)
        field.scrollTo(0, 0)
    }

    fun submit() {
        prefetchHandler.removeCallbacks(prefetchJob)
        val source = if (full.isNotBlank() && !field.hasFocus()) full else field.text.toString()
        val address = Links.extract(source)
        if (address == null || Links.kind(address) == LinkKind.UNKNOWN) {
            setStatus("هذا ليس رابط ريل", error = true)
            return
        }
        setStatus("", error = false)
        onSubmit(address)
    }

    fun busy(on: Boolean) {
        spinner.visibility = if (on) View.VISIBLE else View.GONE
        watch.text = if (on) "جاري التجهيز…" else "مشاهدة"
        watch.alpha = if (on) 0.5f else 1f
    }

    fun setStatus(text: String, error: Boolean) {
        status.text = text
        status.setTextColor(if (error) 0xFFFF8A80.toInt() else 0xFF9AA7C2.toInt())
        status.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }

    fun focusField() {
        field.requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
    }
}
