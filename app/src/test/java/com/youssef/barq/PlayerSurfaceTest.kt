package com.youssef.barq

import android.content.Context
import android.view.LayoutInflater
import android.view.TextureView
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The overlay's surface is a TextureView.
 *
 * A SurfaceView inside an overlay window punches a hole in it: the picture came out transparent
 * and the sound ran ahead while the surface was being set up. A TextureView is drawn with the
 * window, so it cannot do either.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PlayerSurfaceTest {

    @Test
    fun theOverlayPlayerIsATextureView() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = LayoutInflater.from(context)
            .inflate(R.layout.view_player_overlay, null) as PlayerView
        assertTrue(
            "the overlay's player must draw into a TextureView, not a SurfaceView",
            view.videoSurfaceView is TextureView
        )
    }
}
