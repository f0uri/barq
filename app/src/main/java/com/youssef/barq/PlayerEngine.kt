package com.youssef.barq

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The player both the floating window and the full-screen activity use.
 *
 * One instance owns the ExoPlayer, the address chain, the SD to HD switch and the retry, so the
 * two surfaces cannot drift apart. The window and the activity only draw what this reports.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerEngine(
    private val context: Context,
    private val listener: Listener
) {

    interface Listener {
        fun onTick(playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long)
        fun onQualities(qualities: List<String>, selected: Int)
        fun onFailure(message: String)

        /** The numbers, when the first frame took long enough to explain itself. */
        fun onTiming(line: String)

        /** The picture is actually on screen: the first frame has been drawn. */
        fun onFirstFrame() {}
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())

    private var sd = ""
    private var hd = ""
    private var hls = ""
    private var dash = ""
    private var id = ""
    private var link = ""
    private var refetched = false
    private var qualities: List<String> = emptyList()
    // The addresses to walk when one fails: the high group first, the standard group next.
    private var chain: List<String> = emptyList()
    private var chainIndex = 0
    private var selected = 0
    private var ticker: Runnable? = null

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                OkHttpDataSource.Factory(Http.media)
                    .setDefaultRequestProperties(mapOf("User-Agent" to Ua.FB, "Referer" to Ua.REFERER))
            )
        )
        // A reel is media: it takes the audio focus from whatever was playing, pauses for a call,
        // and stops instead of shouting out of the speaker when the headphones come out.
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                // No automatic SD to HD swap. It replaced the media source mid-reel, and the
                // player restarted from zero in front of him: a visible restart is worse than a
                // softer picture. HD is a control he chooses, and that switch keeps its position.
                if (state == Player.STATE_READY && qualities.isEmpty()) buildQualities()
            }

            override fun onRenderedFirstFrame() {
                // The picture is on screen now, so the sound starts with it and not before.
                player.volume = 1f
                listener.onFirstFrame()
                Timing.mark("frame")
                Timing.log()
                val total = Timing.between("start", "frame")
                if (total > 2_000) {
                    listener.onTiming(
                        "التجهيز " + seconds(Timing.between("resolve-start", "resolve-end")) +
                            " · أول صورة " + seconds(total)
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                retryOnce(error)
            }
        })
        startTicker()
    }

    /** Attaches the surface, once per window. */
    fun attach(view: PlayerView) {
        view.player = player
        view.useController = false
        view.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        view.setShutterBackgroundColor(android.graphics.Color.BLACK)
    }

    /**
     * Opens a link: a prefetched address plays at once, otherwise the resolution starts here and
     * the caller shows its spinner. The player object is never replaced, so removing and re-adding
     * the window resumes instead of restarting.
     */
    fun open(link: String, prefetched: Resolver.Ready?) {
        this.link = link
        id = Links.id(link) ?: link
        refetched = false
        qualities = emptyList()
        selected = 0
        if (prefetched != null) {
            adopt(prefetched)
            return
        }
        val hit = Resolver.cached(id)
        if (hit != null) {
            adopt(hit)
            return
        }
        listener.onTick(false, true, 0, 0)
        scope.launch {
            Timing.reset()
            Timing.mark("resolve-start")
            val result = Resolver.resolve(link)
            Timing.mark("resolve-end")
            withContext(Dispatchers.Main) {
                when (result) {
                    is Resolver.Result.Ok -> adopt(result.ready)
                    is Resolver.Result.Fail -> listener.onFailure(Resolver.line(result.reason) + " · " + Timing.summary())
                }
            }
        }
    }

    private fun adopt(ready: Resolver.Ready) {
        sd = ready.sd
        hd = ready.hd
        hls = ready.hls
        dash = ready.dash
        buildQualities()
        // SD plays first: it is the address that starts fastest, and the picture is on screen
        // while the rest is still being decided. HD and its zero-rated twin come next, HLS last.
        // Every step is walked one address at a time when the one before it fails.
        val standard = listOf(sd).filter { it.isNotBlank() }
        val high = listOf(hd, hd.let { Extract.twin(it) ?: "" }).filter { it.isNotBlank() }.distinct()
        // HLS and DASH go last, and they are always in the chain: they used to be a fallback for
        // the case where sd and hd were both absent, never for the case where both were refused,
        // which is the realistic one now that the MP4 addresses are signed and short-lived.
        // ExoPlayer builds an HlsMediaSource and a DashMediaSource from the extension by itself.
        chain = (standard + high + listOf(hls, dash)).filter { it.isNotBlank() }.distinct()
        chainIndex = 0
        val first = chain.firstOrNull().orEmpty()
        if (first.isBlank()) {
            listener.onFailure("لم نجد فيديو في هذا الرابط")
            return
        }
        play(first, 0)
    }

    private fun buildQualities() {
        val list = ArrayList<String>()
        if (sd.isNotBlank()) list.add("SD")
        if (hd.isNotBlank()) list.add("HD")
        if (list.isEmpty() && hls.isNotBlank()) list.add("HLS")
        qualities = list
        selected = 0
        listener.onQualities(qualities, selected)
    }

    private fun seconds(ms: Long): String =
        if (ms < 0) "—" else String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)

    private fun play(address: String, from: Long) {
        // Silent until the first frame is drawn: the sound must not run ahead of the picture.
        player.volume = 0f
        Timing.mark("source")
        player.setMediaItem(MediaItem.fromUri(address), from)
        player.prepare()
        player.playWhenReady = true
    }

    /** One refetch, then the error is the caller's to show. */
    private fun retryOnce(error: PlaybackException) {
        // A dead address is dropped, then the next one in the same group plays: no dialog, no tap.
        if (id.isNotBlank()) Resolver.drop(id)
        if (chainIndex + 1 < chain.size) {
            chainIndex++
            val next = chain[chainIndex]
            val at = player.currentPosition.coerceAtLeast(0)
            play(next, at)
            return
        }
        if (refetched) {
            listener.onFailure("تعذّر تشغيل هذا الفيديو · " + Timing.summary())
            return
        }
        refetched = true
        listener.onTick(false, true, 0, 0)
        scope.launch {
            Timing.reset()
            Timing.mark("resolve-start")
            val result = Resolver.resolve(link)
            Timing.mark("resolve-end")
            withContext(Dispatchers.Main) {
                when (result) {
                    is Resolver.Result.Ok -> {
                        adopt(result.ready)
                    }
                    is Resolver.Result.Fail -> listener.onFailure(Resolver.line(result.reason) + " · " + Timing.summary())
                }
            }
        }
    }

    /** X on the layer: the sound stops with the window. */
    fun pause() {
        if (player.isPlaying) player.pause()
    }

    fun toggle() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
    }

    fun seekFraction(fraction: Float) {
        val duration = player.duration
        if (duration > 0) player.seekTo((duration * fraction).toLong())
    }

    fun rewind() = seekTo((player.currentPosition - 10_000).coerceAtLeast(0))

    fun forward() = seekTo(player.currentPosition + 10_000)

    fun setSpeed(value: Float) {
        player.setPlaybackSpeed(value)
    }

    fun nextSpeed(): Float {
        val steps = listOf(1f, 1.25f, 1.5f, 2f, 0.75f, 0.5f)
        val current = player.playbackParameters.speed
        val index = steps.indexOfFirst { it == current }
        val next = steps[(index + 1).mod(steps.size)]
        player.setPlaybackSpeed(next)
        return next
    }

    fun selectQuality(index: Int) {
        val name = qualities.getOrNull(index) ?: return
        val address = when (name) {
            "HD" -> hd
            "SD" -> sd
            else -> hls
        }
        if (address.isBlank()) return
        selected = index
        val at = player.currentPosition
        play(address, at)
        listener.onQualities(qualities, selected)
    }

    fun isPlaying(): Boolean = player.isPlaying

    private fun startTicker() {
        val runnable = object : Runnable {
            override fun run() {
                listener.onTick(
                    player.isPlaying,
                    player.playbackState == Player.STATE_BUFFERING,
                    player.currentPosition.coerceAtLeast(0),
                    player.duration.coerceAtLeast(0)
                )
                handler.postDelayed(this, 500)
            }
        }
        ticker = runnable
        handler.post(runnable)
    }

    fun release() {
        ticker?.let { handler.removeCallbacks(it) }
        player.release()
    }
}
