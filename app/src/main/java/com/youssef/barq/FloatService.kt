package com.youssef.barq

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * The floating icon, the input panel and the floating player, as the spec lays them out.
 *
 * One foreground service owns every overlay window, which is what keeps them on screen when the
 * app is in the background. The windows are plain views in a WindowManager: a bubble, then the
 * panel, then the player, never two of them at once. The player object outlives the window, so
 * closing and re-opening the window resumes instead of restarting.
 *
 * The dock (the audio-only edge strip) is not built yet: it is the one piece that was held back.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class FloatService : Service() {

    companion object {
        const val CHANNEL = "barq_float"
        const val NOTIFICATION_ID = 4107
        const val ACTION_TOGGLE = "com.youssef.barq.TOGGLE"
        const val ACTION_STOP = "com.youssef.barq.STOP"

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, FloatService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatService::class.java))
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private var bubble: FrameLayout? = null
    private var panel: FrameLayout? = null
    private var window: FrameLayout? = null
    private var chrome: Chrome? = null
    private var playerView: PlayerView? = null
    private var engine: PlayerEngine? = null

    private var bubbleX = 0
    private var bubbleY = 0
    private var windowX = 0
    private var windowY = 0
    private var windowWidth = 0
    private var fullscreen = false
    private var currentTitle = ""
    private var currentLink = ""
    private var failure = ""
    private var controlsShown = true
    private var hideTask: Runnable? = null
    private var startWidth = 0
    private var startX = 0
    private var startY = 0

    private val density get() = resources.displayMetrics.density
    private fun dp(value: Number): Int = (value.toFloat() * density).toInt()

    /** The overlay permission, checked before every window is added. */
    private fun canOverlay(): Boolean = Settings.canDrawOverlays(this)

    /** Notifications need POST_NOTIFICATIONS from API 33; a missing grant is silent, not fatal. */
    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * How far the status bar reaches down, so no window is drawn under it.
     *
     * An overlay window is placed in display coordinates: it gets no activity insets, and on some
     * builds the metrics' own inset comes back as zero for a service context. So both sources are
     * read and the larger wins: the window metrics' status bar inset, and the platform's own
     * status_bar_height dimension. On a device with a status bar the second one is never zero.
     */
    private fun topInset(): Int {
        val fromMetrics = if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                windowManager.currentWindowMetrics.windowInsets
                    .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            }.getOrDefault(0)
        } else 0
        val fromResources = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }
            ?.let { resources.getDimensionPixelSize(it) }
            ?: 0
        return Insets.statusBar(resources, fromMetrics)
    }

    /** The same for the navigation bar, with no floor: a device may have none. */
    private fun bottomInset(): Int {
        val fromMetrics = if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                windowManager.currentWindowMetrics.windowInsets
                    .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
            }.getOrDefault(0)
        } else 0
        val fromResources = resources.getIdentifier("navigation_bar_height", "dimen", "android")
            .takeIf { it > 0 }
            ?.let { resources.getDimensionPixelSize(it) }
            ?: 0
        return Insets.navigationBar(resources, fromMetrics)
    }

    private fun clampY(y: Int, height: Int): Int {
        val min = topInset() + dp(4)
        val max = (screenH - height - bottomInset() - dp(24)).coerceAtLeast(min)
        return y.coerceIn(min, max)
    }

    private val screenW: Int get() = resources.displayMetrics.widthPixels
    private val screenH: Int get() = resources.displayMetrics.heightPixels

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("barq_float", Context.MODE_PRIVATE)
        startForegroundCompat(buildNotification())
        // Built once, controller off, black shutter: no controller inflation and no surface
        // flash on the play path.
        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
        }
        engine = PlayerEngine(this, engineListener()).also { it.attach(playerView!!) }
        showBubble()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> engine?.toggle()
            ACTION_STOP -> closeAll()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        remove(bubble)
        remove(panel)
        remove(window)
        engine?.release()
        engine = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The windows do not rotate with the screen: their numbers are recomputed and re-clamped.
        bubble?.let {
            bubbleX = bubbleX.coerceIn(0, (screenW - dp(54)).coerceAtLeast(0))
            bubbleY = clampY(bubbleY, dp(54))
            it.layoutParams = (it.layoutParams as WindowManager.LayoutParams).apply { x = bubbleX; y = bubbleY }
            runCatching { windowManager.updateViewLayout(it, it.layoutParams) }
        }
        if (fullscreen) applyWindowLayout()
        chrome?.applyAdaptive(if (fullscreen) screenW else windowWidth, fullscreen)
    }

    // ---------------------------------------------------------------- bubble

    private fun showBubble() {
        remove(panel)
        remove(window)
        if (bubble != null) return

        val size = dp(54)
        val view = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFA2D48.toInt())
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(6).toFloat()
            alpha = 0.95f
            addView(GlyphView(this@FloatService).apply {
                kind = "play"
                tint = Color.WHITE
            }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        }

        bubbleX = prefs.getInt("bx", screenW - size - dp(4))
        bubbleY = prefs.getInt("by", screenH / 3)
        bubbleX = bubbleX.coerceIn(0, (screenW - size).coerceAtLeast(0))
        bubbleY = clampY(bubbleY, size)

        val frame = OverlayGeometry.bubble(screenW, screenH, size, bubbleX, bubbleY, topInset(), bottomInset(), dp(24))
        bubbleX = frame.x
        bubbleY = frame.y
        val params = baseParams(frame.width, frame.height).apply { x = frame.x; y = frame.y }
        view.setOnTouchListener(bubbleTouch(size))
        bubble = view
        if (!canOverlay()) {
            // Visible even when notifications are not granted: a toast needs no permission.
            android.widget.Toast.makeText(
                this,
                "برق يحتاج إذن الظهور فوق التطبيقات لعرض الأيقونة",
                android.widget.Toast.LENGTH_LONG
            ).show()
            notifyText("تعذّر عرض الأيقونة: تحقّق من إذن الظهور فوق التطبيقات")
            stopSelf()
            return
        }
        runCatching { windowManager.addView(view, params) }.onFailure {
            notifyText("تعذّر عرض الأيقونة: تحقّق من إذن الظهور فوق التطبيقات")
            stopSelf()
        }
    }

    private fun bubbleTouch(size: Int): View.OnTouchListener {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var fromX = 0
        var fromY = 0
        var moved = false
        return View.OnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    fromX = bubbleX
                    fromY = bubbleY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && hypot(dx.toDouble(), dy.toDouble()) > slop) moved = true
                    if (moved) {
                        bubbleX = (fromX + dx.toInt()).coerceIn(0, (screenW - size).coerceAtLeast(0))
                        bubbleY = clampY(fromY + dy.toInt(), size)
                        val params = view.layoutParams as WindowManager.LayoutParams
                        params.x = bubbleX
                        params.y = bubbleY
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) snapBubble(size) else showInput()
                    true
                }
                else -> false
            }
        }
    }

    /** The nearest edge, 180ms, then the position is what the next start uses. */
    private fun snapBubble(size: Int) {
        val margin = dp(4)
        val target = if (bubbleX + size / 2 < screenW / 2) margin else screenW - size - margin
        val animator = ValueAnimator.ofInt(bubbleX, target).setDuration(180)
        animator.addUpdateListener { value ->
            bubbleX = value.animatedValue as Int
            val view = bubble ?: return@addUpdateListener
            val params = view.layoutParams as WindowManager.LayoutParams
            params.x = bubbleX
            runCatching { windowManager.updateViewLayout(view, params) }
        }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                prefs.edit().putInt("bx", bubbleX).putInt("by", bubbleY).apply()
            }
        })
        animator.start()
    }

    // ---------------------------------------------------------------- input panel

    private fun showInput() {
        remove(bubble)
        if (panel != null) return

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xB3000000.toInt())
            setOnClickListener { closePanel() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(0xFF141B2E.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            elevation = dp(12).toFloat()
            setPadding(dp(18), dp(14), dp(18), dp(18))
            setOnClickListener { }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(GlyphView(this).apply {
            kind = "mark"
            tint = 0xFFFA2D48.toInt()
        }, LinearLayout.LayoutParams(dp(24), dp(24)))
        header.addView(TextView(this).apply {
            text = "مشاهدة فيديو"
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(0xFFE9EEF9.toInt())
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(FrameLayout(this).apply {
            addView(GlyphView(this@FloatService).apply { kind = "close"; tint = 0xFF9AA7C2.toInt() },
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { closePanel() }
        }, LinearLayout.LayoutParams(dp(32), dp(32)))
        card.addView(header)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF1B2438.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            setPadding(dp(14), dp(2), dp(6), dp(2))
        }
        val field = EditText(this).apply {
            hint = "رابط فيديو فيسبوك"
            setHintTextColor(0xFF6E7B96.toInt())
            setTextColor(0xFFE9EEF9.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_LTR
            setText(currentLink)
        }
        inputRow.addView(field, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val paste = TextView(this).apply {
            text = "لصق"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFE9EEF9.toInt())
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF1B2438.toInt())
                setStroke(dp(1), 0xFF26314A.toInt())
            }
            setOnClickListener {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val text = clip.primaryClip?.getItemAt(0)?.coerceToText(this@FloatService)?.toString().orEmpty()
                if (text.isNotBlank()) field.setText(text)
            }
        }
        inputRow.addView(paste)
        card.addView(inputRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

        val status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF9AA7C2.toInt())
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        card.addView(status)

        val spinner = ProgressBar(this).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFFFA2D48.toInt())
            visibility = View.GONE
        }
        card.addView(spinner, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(10)
        })

        val watch = TextView(this).apply {
            text = "مشاهدة"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(0xFFFA2D48.toInt())
            }
        }
        card.addView(watch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })

        fun resolve(text: String) {
            val address = Links.extract(text)
            if (address == null || Links.kind(address) == LinkKind.UNKNOWN) {
                status.text = "هذا ليس رابط ريل"
                status.setTextColor(0xFFFF8A80.toInt())
                status.visibility = View.VISIBLE
                return
            }
            status.visibility = View.GONE
            spinner.visibility = View.VISIBLE
            watch.text = "جاري التجهيز…"
            watch.alpha = 0.5f
            currentLink = address
            currentTitle = Recent.title(address)
            Thread {
                val result = Resolver.resolve(address)
                handler.post {
                    spinner.visibility = View.GONE
                    watch.text = "مشاهدة"
                    watch.alpha = 1f
                    when (result) {
                        is Resolver.Result.Ok -> {
                            remove(panel)
                            panel = null
                            showWindow(result.ready)
                        }
                        is Resolver.Result.Fail -> {
                            status.text = Resolver.line(result.reason)
                            status.setTextColor(0xFFFF8A80.toInt())
                            status.visibility = View.VISIBLE
                        }
                    }
                }
            }.start()
        }

        // Prefetch while he is still pasting: the resolution starts as soon as the field holds a
        // link he could mean, and the tap then reads the five-minute cache instead of the network.
        var prefetch: Runnable? = null
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                prefetch?.let { handler.removeCallbacks(it) }
                val address = Links.extract(s?.toString().orEmpty()) ?: return
                if (Links.kind(address) == LinkKind.UNKNOWN) return
                val task = Runnable {
                    Thread { Resolver.resolve(address) }.start()
                }
                prefetch = task
                handler.postDelayed(task, 350)
            }
        })

        watch.setOnClickListener { resolve(field.text.toString()) }
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                resolve(field.text.toString())
                true
            } else false
        }

        root.addView(card, FrameLayout.LayoutParams(
            min(screenW - dp(28), dp(440)),
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        val panelFrame = OverlayGeometry.panel(screenW, screenH, topInset(), bottomInset())
        val params = baseParams(panelFrame.width, panelFrame.height).apply {
            x = panelFrame.x
            y = panelFrame.y
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
        panel = root
        if (!canOverlay()) {
            closePanel()
            return
        }
        runCatching { windowManager.addView(root, params) }

        field.requestFocus()
        handler.postDelayed({
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = clip.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (field.text.isNullOrBlank() && text.contains("facebook.com")) field.setText(text)
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }, 250)
    }

    private fun closePanel() {
        remove(panel)
        panel = null
        showBubble()
    }

    // ---------------------------------------------------------------- floating player window

    private fun showWindow(prefetched: Resolver.Ready?) {
        remove(bubble)
        remove(panel)
        if (window != null) return

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.BLACK)
            }
            elevation = dp(10).toFloat()
            clipToOutline = true
        }
        val built = Chrome(this, big = false, cb = chromeCallbacks())
        chrome = built
        val view = playerView ?: PlayerView(this).also { playerView = it }
        container.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        container.addView(built, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val engine = this.engine ?: PlayerEngine(this, engineListener()).also { this.engine = it }
        built.bind(currentTitle, emptyList(), 0)
        built.applyAdaptive(windowWidth, false)

        windowWidth = prefs.getInt("ww", min(dp(290), screenW - dp(24))).coerceIn(dp(170), screenW)
        windowX = prefs.getInt("wx", dp(12))
        windowY = prefs.getInt("wy", dp(120))
        window = container
        applyWindowLayout()
        container.setOnTouchListener(windowTouch(container))
        built.resizeHandle.setOnTouchListener(resizeTouch(container))
        showControls(true)
        if (currentLink.isNotBlank()) engine.open(currentLink, prefetched)
    }

    /**
     * The player window's rectangle, in both states.
     *
     * Full screen is not MATCH_PARENT at y = 0 any more: it is the space between the status bar
     * and the navigation bar, from the same function the floating state uses. Nothing in this
     * class sets a height of its own.
     */
    private fun applyWindowLayout() {
        val view = window ?: return
        val frame = if (fullscreen) {
            OverlayGeometry.fullscreen(screenW, screenH, topInset(), bottomInset())
        } else {
            OverlayGeometry.floating(
                screenW, screenH, windowWidth, windowX, windowY, topInset(), bottomInset(), dp(24)
            )
        }
        windowX = frame.x
        windowY = frame.y
        if (!fullscreen) windowWidth = frame.width

        val params = (view.layoutParams as? WindowManager.LayoutParams)
            ?: baseParams(frame.width, frame.height)
        params.width = frame.width
        params.height = frame.height
        params.x = frame.x
        params.y = frame.y

        (view.background as? GradientDrawable)?.cornerRadius =
            if (fullscreen) 0f else dp(14).toFloat()
        view.elevation = if (fullscreen) 0f else dp(10).toFloat()

        if (view.isAttachedToWindow) {
            runCatching { windowManager.updateViewLayout(view, params) }
        } else if (canOverlay()) {
            runCatching { windowManager.addView(view, params) }
        }
        chrome?.applyAdaptive(if (fullscreen) frame.width else windowWidth, fullscreen)
    }

    private fun windowTouch(container: FrameLayout): View.OnTouchListener {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val scaler = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (fullscreen) return false
                val target = (windowWidth * detector.scaleFactor).toInt().coerceIn(dp(170), screenW)
                resizeCentred(target)
                return true
            }
        })
        var downX = 0f
        var downY = 0f
        var fromX = 0
        var fromY = 0
        var moved = false
        var pointers = 0
        return View.OnTouchListener { view, event ->
            scaler.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                pointers = event.pointerCount
                moved = true
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = event.rawX
                downY = event.rawY
                fromX = windowX
                fromY = windowY
                moved = false
                pointers = 1
            }
            if (event.actionMasked == MotionEvent.ACTION_MOVE && pointers <= 1 && !fullscreen) {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!moved && hypot(dx.toDouble(), dy.toDouble()) > slop) moved = true
                if (moved) {
                    windowX = (fromX + dx.toInt()).coerceIn(0, (screenW - windowWidth).coerceAtLeast(0))
                    windowY = OverlayGeometry.floating(
                        screenW, screenH, windowWidth, windowX, fromY + dy.toInt(), topInset(), bottomInset(), dp(24)
                    ).y
                    val params = view.layoutParams as WindowManager.LayoutParams
                    params.x = windowX
                    params.y = windowY
                    runCatching { windowManager.updateViewLayout(view, params) }
                }
            }
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                if (!moved) toggleControls()
                else if (!fullscreen) prefs.edit().putInt("wx", windowX).putInt("wy", windowY).apply()
            }
            true
        }
    }

    /** width = start + ((16/9) * dy + dx) / 2, per the spec, clamped and saved. */
    private fun resizeTouch(container: FrameLayout): View.OnTouchListener {
        var downX = 0f
        var downY = 0f
        return View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startWidth = windowWidth
                    startX = windowX
                    startY = windowY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val delta = ((16f / 9f) * dy + dx) / 2f
                    val target = (startWidth + delta).toInt().coerceIn(dp(170), screenW)
                    resizeFromCorner(target)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("ww", windowWidth).putInt("wx", windowX).putInt("wy", windowY).apply()
                    true
                }
                else -> false
            }
        }
    }

    private fun resizeCentred(target: Int) {
        val delta = target - windowWidth
        windowWidth = target
        windowX = (windowX - delta / 2).coerceIn(0, (screenW - windowWidth).coerceAtLeast(0))
        windowY = OverlayGeometry.floating(
            screenW, screenH, windowWidth, windowX, windowY - (delta * 9 / 16) / 2, topInset(), bottomInset(), dp(24)
        ).y
        applyWindowLayout()
    }

    private fun resizeFromCorner(target: Int) {
        windowWidth = target
        applyWindowLayout()
    }

    private fun chromeCallbacks(): Chrome.Callbacks = object : Chrome.Callbacks {
        override fun onBack() {
            remove(window)
            window = null
            fullscreen = false
            showBubble()
        }

        override fun onClose() = closeAll()

        override fun onFullscreen() {
            fullscreen = !fullscreen
            applyWindowLayout()
            showControls(true)
        }

        override fun onTogglePlay() {
            engine?.toggle()
            showControls(true)
        }

        override fun onSeek(position: Int, fromUser: Boolean) {
            if (!fromUser) return
            engine?.seekFraction(position / 1000f)
            showControls(true)
        }

        override fun onRewind() {
            engine?.rewind()
            showControls(true)
        }

        override fun onForward() {
            engine?.forward()
            showControls(true)
        }

        override fun onSpeed() {
            val next = engine?.nextSpeed() ?: 1f
            chrome?.setSpeed(next)
            showControls(true)
        }

        override fun onQuality(index: Int) {
            engine?.selectQuality(index)
            showControls(true)
        }
    }

    private fun engineListener(): PlayerEngine.Listener = object : PlayerEngine.Listener {
        override fun onTick(playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long) {
            chrome?.setPlaying(playing)
            chrome?.setBuffering(buffering)
            chrome?.setProgress(positionMs, durationMs)
            if (!buffering) chrome?.setBuffering(false)
            notifyText(if (playing) "قيد التشغيل" else if (positionMs > 0) "متوقف مؤقتا" else "الأيقونة العائمة")
            if (playing) armHide() else showControls(true)
        }

        override fun onQualities(qualities: List<String>, selected: Int) {
            chrome?.bind(currentTitle, qualities, selected)
        }

        override fun onTiming(line: String) {
            chrome?.showTiming(line)
        }

        override fun onFailure(message: String) {
            failure = message
            chrome?.showError(message)
            showControls(true)
        }
    }

    // ---------------------------------------------------------------- controls, auto-hide

    private fun showControls(show: Boolean) {
        controlsShown = show
        chrome?.showControls(show)
        if (show && engine?.isPlaying() == true) armHide()
    }

    private fun toggleControls() = showControls(!controlsShown)

    private fun armHide() {
        hideTask?.let { handler.removeCallbacks(it) }
        val task = Runnable { if (engine?.isPlaying() == true) showControls(false) }
        hideTask = task
        handler.postDelayed(task, 3_500)
    }

    private fun closeAll() {
        remove(window)
        window = null
        chrome = null
        playerView = null
        fullscreen = false
        engine?.release()
        engine = null
        failure = ""
        currentLink = ""
        showBubble()
        notifyText("الأيقونة العائمة")
    }

    // ---------------------------------------------------------------- notification

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "الأيقونة العائمة", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, FloatService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, FloatService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this, 3, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentTitle.ifBlank { "برق" })
            .setContentText("الأيقونة العائمة")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .addAction(0, "تشغيل/إيقاف", toggle)
            .addAction(0, "إغلاق", stop)
            .build()
    }

    private var lastNotice = ""

    // The guard above is the real check; lint's checker only recognises an inline one.
    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyText(text: String) {
        if (text == lastNotice) return
        lastNotice = text
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentTitle.ifBlank { "برق" })
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (!canNotify()) return
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        }
    }

    // ---------------------------------------------------------------- windows, one at a time

    private fun baseParams(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

    private fun remove(view: View?) {
        if (view == null) return
        runCatching { windowManager.removeView(view) }
    }
}
