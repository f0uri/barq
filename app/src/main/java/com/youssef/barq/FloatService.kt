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
    private var panelView: InputPanel? = null
    private var layer: PlayerLayer? = null
    private var layerButtons: FrameLayout? = null
    private var layerFrame: Frame? = null
    private var layerParams: WindowManager.LayoutParams? = null
    private var focusProbe: View? = null
    private var layerShown = false
    private var lastAuto: String = ""
    private var window: FrameLayout? = null
    private var chrome: Chrome? = null
    private var playerView: PlayerView? = null
    private var engine: PlayerEngine? = null

    private var bubbleX = 0
    private var bubbleY = 0

    /**
     * The 180 ms snap to the nearest edge, while it runs.
     *
     * It used to be a local, so nothing could cancel it: grabbing the icon again inside those
     * 180 ms left the animation writing x while the finger wrote x, and the icon jumped toward the
     * old target under his thumb. Held here so the touch, a new snap and the service's own end can
     * all stop it.
     */
    private var snap: ValueAnimator? = null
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

    /**
     * The overlay's player view, inflated from a layout because the surface type is an XML
     * attribute: a TextureView, so the window is opaque and nothing shows through the picture.
     */
    private fun newPlayerView(): PlayerView =
        android.view.LayoutInflater.from(this).inflate(R.layout.view_player_overlay, null) as PlayerView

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
        // The window comes first. A sticky restart on Android 15 can arrive with no overlay at
        // all, and a foreground service started without one is torn down with the process: the
        // bubble is what this service is, so it exists before the service goes foreground.
        showBubble()
        // And if going foreground still fails (a restart the system refuses, a type it does not
        // accept), stop cleanly instead of letting the exception take the process down.
        if (runCatching { startForegroundCompat(buildNotification()) }.isFailure) {
            stopSelf()
            return
        }
        // Built once, controller off, black shutter: no controller inflation and no surface
        // flash on the play path.
        playerView = newPlayerView()
        engine = PlayerEngine(this, engineListener()).also { it.attach(playerView!!) }
        handler.postDelayed(watchdog, 2_000)
        runCatching {
            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .addPrimaryClipChangedListener(clipListener)
        }
        // The copy item in Facebook's share sheet: the accessibility service hears the click on
        // it, and that is the moment the clipboard is read. No polling, no stolen focus every
        // few seconds.
        ReelA11yService.onCopyClick = { copyTapped() }
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> engine?.toggle()
            ACTION_STOP -> closeAll()
            null -> if (bubble == null && panel == null && window == null) showBubble()
        }
        // Sticky: if the system kills the process, it starts the service again with a null intent,
        // and the icon comes back with it. The notification is the service's own sign of life.
        return START_STICKY
    }

    /**
     * The task was swiped away. The icon is not the activity's: it stays, and if the system took
     * the windows down with the process, the next start puts it back.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (bubble == null && panel == null && window == null) showBubble()
        super.onTaskRemoved(rootIntent)
    }

    /** Every two seconds: if nothing is attached and the service is alive, put the icon back. */
    /**
     * A copy in any app is the trigger: the service watches the clipboard while it runs, and the
     * first reel link that lands there opens the player by itself.
     *
     * Android 10 and later restrict the clipboard to the focused app, and an overlay is not a
     * guarantee. So this is not assumed to work: every read is logged with what it found, and the
     * log line is the proof of whether the system let it through on this phone.
     */
    private val clipListener = android.content.ClipboardManager.OnPrimaryClipChangedListener {
        val clip = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = clip?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val address = Links.extract(text)?.takeIf { CopyGate.isReelLink(it) }
        if (address == null) return@OnPrimaryClipChangedListener
        if (address == lastAuto) return@OnPrimaryClipChangedListener
        lastAuto = address
        handler.post {
            if (layer == null) showLayer(address) else startResolveInLayer(address)
        }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            // Not while the layer is open: the icon is meant to be gone then.
            if (bubble == null && panel == null && window == null && layer == null) showBubble()
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onDestroy() {
        runCatching {
            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .removePrimaryClipChangedListener(clipListener)
        }
        ReelA11yService.onCopyClick = null
        snap?.cancel()
        snap = null
        super.onDestroy()
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        removeBubble()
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
        // A layer is the video's own rectangle. Facebook lays out differently in landscape, so the
        // same fractions would land somewhere plausible and not over the reel: it closes instead.
        if (layer != null) closeLayer()
        // Unconditional, not fullscreen-only. The floating window kept its portrait x/y on a
        // landscape screen, which can put it off-screen entirely; applyWindowLayout() returns early
        // when there is no window and reclamps the floating case itself.
        applyWindowLayout()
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
                    // Before fromX: a snap still running means bubbleX is on its way somewhere.
                    snap?.cancel()
                    snap = null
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
                    if (moved) snapBubble(size) else showLayer()
                    true
                }
                else -> false
            }
        }
    }

    /** The nearest edge, 180ms, then the position is what the next start uses. */
    private fun snapBubble(size: Int) {
        snap?.cancel()
        val margin = dp(4)
        val target = if (bubbleX + size / 2 < screenW / 2) margin else screenW - size - margin
        val animator = ValueAnimator.ofInt(bubbleX, target).setDuration(180)
        snap = animator
        animator.addUpdateListener { value ->
            bubbleX = value.animatedValue as Int
            val view = bubble ?: return@addUpdateListener
            val params = view.layoutParams as WindowManager.LayoutParams
            params.x = bubbleX
            runCatching { windowManager.updateViewLayout(view, params) }
        }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false

            override fun onAnimationCancel(animation: android.animation.Animator) {
                cancelled = true
            }

            /**
             * Only a snap that reached the edge is the next start's position. cancel() sends
             * onAnimationEnd too, so the flag is what separates the two.
             */
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (snap === animation) snap = null
                if (cancelled) return
                prefs.edit().putInt("bx", bubbleX).putInt("by", bubbleY).apply()
            }
        })
        animator.start()
    }

    // ---------------------------------------------------------------- the layer over the reel

    /**
     * A tap on the icon: the layer opens over the reel's own rectangle.
     *
     * The window is focusable for the first moment only, because Android 10 and later hand the
     * clipboard to the focused window and to nobody else. The read happens, then the focus is
     * dropped so the app underneath keeps behaving. If the clipboard holds no reel link, the
     * manual panel opens instead, so a tap never does nothing.
     */
    private fun showLayer(auto: String? = null) {
        removeBubble()
        if (layer != null) return
        if (!canOverlay()) {
            showBubble()
            return
        }

        val view = PlayerLayer(
            context = this,
            onClose = { closeLayer() },
            onRetry = { readClipboardAndPlay() },
            onTapVideo = {
                engine?.toggle()
                layer?.flash(engine?.isPlaying() == true)
            },
            onSwipeDismiss = { closeLayer() }
        )
        view.fullBleed()
        view.showClose(false)
        view.guides(prefs.getBoolean("guides", true))

        // The reel's video rectangle: the usable area minus the strip its own buttons sit in.
        // The strip is left uncovered, so those buttons stay visible and tappable.
        // Measured off his 720x1612 reel screen: the tabs above the video, the caption and the
        // bar below it, and the strip the reel's own buttons sit in. All three are stored in dp
        // so they can be corrected without a rebuild.
        // The reel rectangle: the caption and the reel's own buttons stay uncovered below and to
        // the side, so they are still visible and still Facebook's.
        // His own numbers: the top and bottom pads are right as they are (they land at y=230 and
        // y=1440 on his phone), and the strip is gone, so the video reaches the left edge and
        // Facebook's buttons are covered too.
        val strip = dp(prefs.getInt("rail", 0))
        val padTop = dp(prefs.getInt("padTop", 88))
        // 124dp at the bottom: 104dp landed 40px too low on his phone, so the extra 20dp brings
        // the bottom edge to where he wants it, with the page's name and caption uncovered.
        val padBottom = dp(prefs.getInt("padBottom", 124))
        val frame = OverlayGeometry.videoArea(screenW, screenH, padTop, padBottom, strip)
        if (BuildConfig.DEBUG) {
            android.util.Log.i(
                "BarqGeom",
                "screen=" + screenW + "x" + screenH + " density=" + density +
                    " statusInset=" + topInset() + " navInset=" + bottomInset() +
                    " strip=" + strip + " frame=" + frame
            )
        }
        val params = baseParams(frame.width, frame.height).apply {
            x = frame.x
            y = frame.y
            // No touch at all: the very first swipe is Facebook's, not ours. The focus is still
            // there for the clipboard read on the tap path, and it is dropped right after.
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            // Opaque: a translucent window composites the surface with the window alpha, and the
            // picture came out dark. Nothing behind this window is meant to show through it.
            format = PixelFormat.OPAQUE
            // Absolute display coordinates: without this the window is inset by the status bar
            // and y=176 lands at 230 on screen, which is exactly what he measured.
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            // Invisible until the picture is there. The window has to exist for the surface to
            // produce a frame at all, so it is added with zero alpha instead of not at all: on
            // screen it shows nothing until onRenderedFirstFrame flips it to 1.
            alpha = 0f
        }
        // The window is built here but NOT put on screen yet: it goes up on the first drawn
        // frame, so there is never a black rectangle or a spinner over the reel. While it loads,
        // the floating icon is what shows the state.
        layer = view
        layerFrame = frame
        layerParams = params
        layerShown = false
        view.state("none")
        addLayerWindow()
        if (auto != null) {
            startResolveInLayer(auto)
        } else {
            borrowFocusAndRead()
        }
    }

    /**
     * The only part of the layer that takes a touch: two small circles at the top of the video.
     *
     * Pause and close live in their own window because the video window is deliberately
     * untouchable. The reel's own buttons and the caption are outside both windows.
     */
    private fun showLayerButtons(frame: Frame) {
        val row = layerButtons(
            context = this,
            onPause = { engine?.toggle() },
            onClose = { closeLayer() }
        )
        val width = dp(40) * 2 + dp(8)
        val params = baseParams(width, dp(40)).apply {
            x = (frame.x + frame.width - width - dp(10)).coerceAtLeast(0)
            y = frame.y + dp(10)
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }
        val holder = FrameLayout(this).apply { addView(row) }
        layerButtons = holder
        runCatching { windowManager.addView(holder, params) }
    }

    /**
     * A copy-link item was pressed in the app underneath.
     *
     * The clipboard is read the only way Android allows it: by a window that holds the focus. It
     * is taken for about 150ms, the link is read, and the focus goes straight back.
     */
    private fun copyTapped() {
        if (BuildConfig.DEBUG) {
            android.util.Log.i("BarqClip", "click in Facebook: testing the clipboard in 300ms, no focus")
        }
        handler.postDelayed({
            // Step one: read it without taking the focus. If this works, nothing else is needed.
            val plain = clipboardText()
            val plainLink = Links.extract(plain)?.takeIf { CopyGate.isReelLink(it) }
            if (plainLink != null) {
                if (plainLink == lastAuto) return@postDelayed
                if (layer != null && plainLink == currentLink) return@postDelayed
                lastAuto = plainLink
                if (layer == null) showLayer(plainLink) else startResolveInLayer(plainLink)
                return@postDelayed
            }
            // Step two: it came back empty, so borrow the focus for one read.
            if (layer == null) {
                showLayer()
            } else {
                grabLayerFocus()
                handler.postDelayed({
                    val withFocus = clipboardText()
                    val link = Links.extract(withFocus)?.takeIf { CopyGate.isReelLink(it) }
                    if (link != null && link != lastAuto) {
                        lastAuto = link
                        startResolveInLayer(link)
                    }
                    dropLayerFocus()
                }, 150)
            }
        }, 300)
    }

    /** The clipboard, as the system hands it over. */
    private fun clipboardText(): String {
        val clip = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        return clip?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
    }

    /** Focus, for the length of one clipboard read. */
    private fun grabLayerFocus() {
        val view = layer ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    /** Focus is only borrowed to read the clipboard; it goes straight back to the app below. */
    private fun dropLayerFocus() {
        val view = layer ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    /** The clipboard, the link, the resolve: the whole point of the tap. */
    private fun readClipboardAndPlay() {
        if (layer == null) return
        val clip = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = clip?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val address = Links.extract(text)?.takeIf { CopyGate.isReelLink(it) }
        if (address == null) {
            // Nothing to play from the clipboard: the manual panel, not a dead tap.
            closeLayer()
            showInput()
            return
        }
        startResolveInLayer(address)
    }

    /** Resolve, then play into the layer. The window is never reopened for a new link. */
    private fun startResolveInLayer(address: String) {
        currentLink = address
        currentTitle = Recent.title(address)
        Thread {
            val result = Resolver.resolve(address)
            handler.post {
                when (result) {
                    is Resolver.Result.Ok -> playInLayer(result.ready)
                    is Resolver.Result.Fail -> {
                        // No video: no window. The failure goes to the icon, not to a black box.
                        closeLayer()
                        notifyText(Resolver.line(result.reason))
                    }
                }
            }
        }.start()
    }

    /**
     * The first frame is on the surface: now the window goes up, and the icon goes away.
     *
     * This is the whole point of waiting - the rectangle appears with a picture in it, never
     * with a black screen or a spinner.
     */
    private fun addLayerWindow() {
        val view = layer ?: return
        val params = layerParams ?: return
        if (view.parent != null) return
        val added = runCatching { windowManager.addView(view, params) }.isSuccess
        if (!added) {
            closeLayer()
            return
        }
        view.post {
            val at = IntArray(2)
            view.getLocationOnScreen(at)
            if (BuildConfig.DEBUG) {
                android.util.Log.i(
                    "BarqGeom",
                    "layer on screen: x=" + at[0] + " y=" + at[1] + " w=" + view.width + " h=" + view.height +
                        " params x=" + (view.layoutParams as WindowManager.LayoutParams).x +
                        " y=" + (view.layoutParams as WindowManager.LayoutParams).y
                )
            }
        }
        removeBubble()
        layerFrame?.let { showLayerButtons(it) }
        // A scroll in the app underneath closes the layer: our window never sees the swipe.
        ReelA11yService.onScroll = { if (layer != null) closeLayer() }
    }

    /** The first frame is drawn: the window becomes visible in one step. */
    private fun revealLayer() {
        val view = layer ?: return
        if (layerShown) return
        layerShown = true
        val params = view.layoutParams as? WindowManager.LayoutParams
        if (params != null) {
            params.alpha = 1f
            runCatching { windowManager.updateViewLayout(view, params) }
        } else {
            view.alpha = 1f
        }
        if (BuildConfig.DEBUG) android.util.Log.i("BarqPlay", "first frame: layer visible")
    }

    /**
     * A 1x1 invisible window that holds the focus for one clipboard read.
     *
     * Android hands the clipboard to the focused window only. While the player is still loading
     * there is no player window to focus, and nothing should be on screen either, so this borrows
     * the focus without showing anything.
     */
    private fun borrowFocusAndRead() {
        if (!canOverlay()) {
            closeLayer()
            return
        }
        val probe = View(this)
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        focusProbe = probe
        runCatching { windowManager.addView(probe, params) }
        handler.postDelayed({
            readClipboardAndPlay()
            remove(focusProbe)
            focusProbe = null
        }, 180)
    }

    /** The player fills the layer, exactly the rectangle the layer was given. */
    private fun playInLayer(prefetched: Resolver.Ready?) {
        val view = layer ?: return
        val pv = playerView ?: newPlayerView().also { playerView = it }
        (pv.parent as? android.view.ViewGroup)?.removeView(pv)
        view.video.addView(
            pv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        // Center-crop: the video fills the rectangle it was given instead of letterboxing.
        pv.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        // No controller, so no scrim is ever painted over the picture.
        pv.useController = false
        pv.setShutterBackgroundColor(Color.BLACK)
        pv.setKeepContentOnPlayerReset(false)
        val engine = this.engine ?: PlayerEngine(this, engineListener()).also { this.engine = it }
        if (currentLink.isNotBlank()) engine.open(currentLink, prefetched)
        // The six seconds start here, when a source is set - not when the window was added. The
        // resolve happens in between, and on a slow line it takes longer than six seconds: the
        // layer used to close under the spinner, say the video could not play, and the reel that
        // arrived afterwards found no layer and never played.
        frameWatchdog?.let { handler.removeCallbacks(it) }
        val pending = Runnable {
            if (layer != null && layerShown.not()) {
                if (BuildConfig.DEBUG) android.util.Log.i("BarqPlay", "no first frame in 6s, dropping the layer")
                closeLayer()
                notifyText("ما قدرناش نشغلو الفيديو")
            }
        }
        frameWatchdog = pending
        handler.postDelayed(pending, 6_000)
    }

    /** The no-first-frame watchdog: posted when a source is set, cleared when the layer goes. */
    private var frameWatchdog: Runnable? = null

    /** X: the layer goes, the icon comes back. Nothing else is left running. */
    private fun closeLayer() {
        frameWatchdog?.let { handler.removeCallbacks(it) }
        frameWatchdog = null
        val view = layer ?: return
        ReelA11yService.onScroll = null
        remove(layerButtons)
        layerButtons = null
        engine?.pause()
        (playerView?.parent as? android.view.ViewGroup)?.removeView(playerView)
        remove(view)
        layer = null
        showBubble()
    }

    // ---------------------------------------------------------------- input panel

    /**
     * The panel, as its own view.
     *
     * The window is focusable on purpose. A not-focusable window cannot read the clipboard on
     * Android 10 and later and cannot show the keyboard, which is exactly why the paste chip did
     * nothing in 1.1.4. It is still not touch-modal, and a tap outside the card does nothing: the
     * panel stays until he presses the X.
     */
    private fun showInput() {
        removeBubble()
        if (panel != null) return

        val view = InputPanel(
            context = this,
            onClose = { closePanel() },
            onSubmit = { address -> startResolve(address) },
            // He is still looking at the panel: the resolve runs now, so the watch tap reads the
            // five-minute cache instead of paying for the page and the probes.
            onPrefetch = { address -> Thread { Resolver.resolve(address) }.start() }
        )
        panelView = view

        val frame = OverlayGeometry.panel(screenW, screenH, topInset(), bottomInset())
        val params = baseParams(frame.width, frame.height).apply {
            x = frame.x
            y = frame.y
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        panel = view
        if (!canOverlay()) {
            closePanel()
            return
        }
        runCatching { windowManager.addView(view, params) }
        view.focusField()

        handler.postDelayed({
            if (view.field.text.isNullOrBlank()) {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                val text = clip?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                if (text.contains("facebook.com") || text.contains("instagram.com")) {
                    val address = Links.extract(text)
                    if (address != null && Links.kind(address) != LinkKind.UNKNOWN) view.fill(address)
                }
            }
        }, 250)
    }

    /** Resolution, from the panel: the panel stays up with its spinner until the result. */
    private fun startResolve(address: String) {
        currentLink = address
        currentTitle = Recent.title(address)
        panelView?.busy(true)
        Thread {
            val result = Resolver.resolve(address)
            handler.post {
                panelView?.busy(false)
                when (result) {
                    is Resolver.Result.Ok -> {
                        remove(panel)
                        panel = null
                        panelView = null
                        showWindow(result.ready)
                    }
                    is Resolver.Result.Fail -> panelView?.setStatus(Resolver.line(result.reason), true)
                }
            }
        }.start()
    }

    private fun closePanel() {
        remove(panel)
        panel = null
        panelView = null
        showBubble()
    }

    // ---------------------------------------------------------------- floating player window

    private fun showWindow(prefetched: Resolver.Ready?) {
        removeBubble()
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
        val view = playerView ?: newPlayerView().also { playerView = it }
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

        override fun onFirstFrame() {
            handler.post { revealLayer() }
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
        remove(layer)
        layer = null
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
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * The one notification, text and all.
     *
     * There used to be two builders for the same id: this one with the tap and the two buttons,
     * used once from onCreate, and a second one inside [notifyText] without either. The first
     * playback tick rewrote 4107 with the second, so the buttons and the tap disappeared as soon
     * as a reel started, and the same happened on every failure path - exactly when the close
     * button matters most. One builder, so they cannot drift apart again.
     */
    private fun buildNotification(text: String = "الأيقونة العائمة"): Notification {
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
            .setContentText(text)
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
        if (!canNotify()) return
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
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

    /** Taking the icon down must also forget it, or showBubble() thinks it is still up. */
    private fun removeBubble() {
        remove(bubble)
        bubble = null
    }

    private fun remove(view: View?) {
        if (view == null) return
        runCatching { windowManager.removeView(view) }
    }
}
