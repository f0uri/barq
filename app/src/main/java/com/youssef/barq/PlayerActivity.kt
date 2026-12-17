package com.youssef.barq

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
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
 * The player.
 *
 * The standard address starts first, because the first frame arrives with the first bytes, and the
 * high address replaces it once playback is steady: the same video, a better picture, no wait in
 * front of it. Every request carries the page's own user agent and Facebook's referer, because the
 * media host refuses a request without them.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_LINK = "link"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SD = "sd"
        const val EXTRA_HD = "hd"
        const val EXTRA_HLS = "hls"
        const val EXTRA_ZERO = "zero"
    }

    private var player: ExoPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.getStringExtra(EXTRA_LINK).orEmpty()
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { Recent.title(link) }
        var sd = intent.getStringExtra(EXTRA_SD).orEmpty()
        var hd = intent.getStringExtra(EXTRA_HD).orEmpty()
        val hls = intent.getStringExtra(EXTRA_HLS).orEmpty()
        val zeroRated = intent.getBooleanExtra(EXTRA_ZERO, false)

        var quality by mutableStateOf(if (sd.isNotBlank()) "SD" else "HD")
        var failure by mutableStateOf("")
        // The player opens first and works out the address second: the wait he perceives is the
        // player appearing, not the video arriving.
        var loading by mutableStateOf(sd.isBlank() && hd.isBlank() && hls.isBlank())
        var switched = false
        var refetched = false

        val source = OkHttpDataSource.Factory(Http.media)
            .setDefaultRequestProperties(
                mapOf(
                    "User-Agent" to Ua.FB,
                    "Referer" to Ua.REFERER
                )
            )

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(source))
            .build()
        player = exo

        val handler = Handler(Looper.getMainLooper())

        fun start(address: String, from: Long = 0L) {
            if (address.isBlank()) {
                failure = "لا يوجد عنوان للتشغيل"
                return
            }
            exo.setMediaItem(MediaItem.fromUri(address), from)
            exo.prepare()
            exo.playWhenReady = true
        }

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state != Player.STATE_READY || switched || hd.isBlank()) return
                // Steady, not merely prepared: a second of real playback before the switch.
                handler.postDelayed({
                    if (switched || hd.isBlank()) return@postDelayed
                    if (!exo.isPlaying || exo.currentPosition < 900) return@postDelayed
                    val at = exo.currentPosition
                    switched = true
                    quality = "HD"
                    exo.setMediaItem(MediaItem.fromUri(hd), at)
                    exo.prepare()
                    exo.playWhenReady = true
                }, 1_200L)
            }

            override fun onPlayerError(error: PlaybackException) {
                failure = "تعذّر تشغيل هذا العنوان"
                // A refused address is dropped from the cache, and the page is read once more:
                // these addresses are signed, so the same one can be dead while the reel is not.
                if (id.isNotBlank()) Resolver.drop(id)
                if (refetched || link.isBlank()) return
                refetched = true
                scope.launch {
                    val result = Resolver.resolve(link)
                    if (result is Resolver.Result.Ok) {
                        sd = result.ready.sd
                        hd = result.ready.hd
                        switched = false
                        withContext(Dispatchers.Main) {
                            failure = ""
                            quality = "SD"
                            start(sd.ifBlank { hd.ifBlank { result.ready.hls } })
                        }
                    }
                }
            }
        })

        fun begin() {
            val ready = sd.ifBlank { hd.ifBlank { hls } }
            if (ready.isNotBlank()) {
                loading = false
                start(ready)
                return
            }
            loading = true
            if (link.isBlank()) {
                loading = false
                failure = "لا يوجد رابط"
                return
            }
            scope.launch {
                val result = Resolver.resolve(link)
                withContext(Dispatchers.Main) {
                    loading = false
                    when (result) {
                        is Resolver.Result.Ok -> {
                            sd = result.ready.sd
                            hd = result.ready.hd
                            switched = false
                            quality = "SD"
                            start(sd.ifBlank { hd.ifBlank { result.ready.hls } })
                        }
                        is Resolver.Result.Fail -> failure = Resolver.line(result.reason)
                    }
                }
            }
        }

        begin()

        setContent {
            BarqTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    PlayerScreen(
                        state = PlayerState(
                            title = title,
                            quality = quality,
                            zeroRated = zeroRated,
                            failure = failure,
                            loading = loading
                        ),
                        onBack = { finish() },
                        video = {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { context ->
                                    PlayerView(context).apply {
                                        player = exo
                                        useController = true
                                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                                    }
                                }
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
    }
}
