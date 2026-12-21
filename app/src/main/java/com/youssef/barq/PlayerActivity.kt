package com.youssef.barq

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

/**
 * The full-screen player: the same chrome as the floating window at the spec's larger numbers,
 * plus the rotate control.
 *
 * It is a plain activity with views built in code, because the chrome it shares with the overlay
 * is views, not composables. The engine is the same class the window uses.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_LINK = "link"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SD = "sd"
        const val EXTRA_HD = "hd"
        const val EXTRA_HLS = "hls"
        const val EXTRA_DASH = "dash"
        const val EXTRA_ZERO = "zero"
        const val EXTRA_ID = "id"
    }

    private var engine: PlayerEngine? = null
    private var chrome: Chrome? = null
    private var controlsShown = true
    private val handler = Handler(Looper.getMainLooper())
    private var hideTask: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val link = intent.getStringExtra(EXTRA_LINK).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { Recent.title(link) }
        val sd = intent.getStringExtra(EXTRA_SD).orEmpty()
        val hd = intent.getStringExtra(EXTRA_HD).orEmpty()
        val hls = intent.getStringExtra(EXTRA_HLS).orEmpty()
        val dash = intent.getStringExtra(EXTRA_DASH).orEmpty()

        val root = FrameLayout(this).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        val video = PlayerView(this)
        val built = Chrome(this, big = true, cb = callbacks())
        chrome = built
        root.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(built, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        val player = PlayerEngine(this, listener()).also { engine = it }
        player.attach(video)
        built.bind(title, emptyList(), 0)
        built.applyAdaptive(resources.displayMetrics.widthPixels, true)
        showControls(true)

        root.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) toggleControls()
            true
        }

        val prefetched = if (sd.isNotBlank() || hd.isNotBlank() || hls.isNotBlank() || dash.isNotBlank()) {
            Resolver.Ready(
                id = intent.getStringExtra(EXTRA_ID).orEmpty(),
                sd = sd,
                hd = hd,
                hls = hls,
                dash = dash,
                zeroRated = intent.getBooleanExtra(EXTRA_ZERO, false),
                at = System.currentTimeMillis()
            )
        } else null
        player.open(link, prefetched)
        applyBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyBars()
        chrome?.applyAdaptive(resources.displayMetrics.widthPixels, true)
    }

    private fun applyBars() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (landscape) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun callbacks(): Chrome.Callbacks = object : Chrome.Callbacks {
        override fun onBack() = finish()
        override fun onClose() = finish()
        override fun onFullscreen() {
            // The rotate control: sensor landscape in portrait, portrait in landscape.
            val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            showControls(true)
        }

        override fun onTogglePlay() {
            engine?.toggle()
            showControls(true)
        }

        override fun onSeek(position: Int, fromUser: Boolean) {
            if (fromUser) engine?.seekFraction(position / 1000f)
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
            chrome?.setSpeed(engine?.nextSpeed() ?: 1f)
            showControls(true)
        }

        override fun onQuality(index: Int) {
            engine?.selectQuality(index)
            showControls(true)
        }
    }

    private fun listener(): PlayerEngine.Listener = object : PlayerEngine.Listener {
        override fun onTick(playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long) {
            chrome?.setPlaying(playing)
            chrome?.setBuffering(buffering)
            chrome?.setProgress(positionMs, durationMs)
            if (playing) armHide() else showControls(true)
        }

        override fun onQualities(qualities: List<String>, selected: Int) {
            chrome?.bind(intent.getStringExtra(EXTRA_TITLE).orEmpty(), qualities, selected)
        }

        override fun onTiming(line: String) {
            chrome?.showTiming(line)
        }

        override fun onFailure(message: String) {
            chrome?.showError(message)
            showControls(true)
        }
    }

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

    override fun onStop() {
        super.onStop()
        engine?.player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        engine?.release()
        engine = null
    }
}
