package com.youssef.barq

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screens as they are drawn, on the JVM.
 *
 * The interface is a placeholder, so this proves the frame and the type, not a design: it is here
 * so a screenshot can be taken of whatever is actually in the build without a phone.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {

    @get:Rule
    val rule = createComposeRule()

    @Composable
    private fun Frame(content: @Composable () -> Unit) {
        BarqTheme {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { content() }
        }
    }

    @Test
    fun theHomeScreenReady() {
        rule.setContent {
            Frame {
                HomeScreen(
                    state = HomeState(
                        link = "https://www.facebook.com/reel/682865820350105/",
                        phase = Phase.READY,
                        quality = "بلا بيانات",
                        recent = listOf(
                            RecentItem("682865820350105", "https://www.facebook.com/reel/682865820350105/", "ريل فيسبوك", 0L)
                        )
                    ),
                    onLink = {},
                    onPlay = {},
                    onRecent = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/01_home.png")
    }

    @Test
    fun thePlayerFrame() {
        rule.setContent {
            Frame {
                PlayerScreen(
                    state = PlayerState(title = "ريل فيسبوك", quality = "SD", zeroRated = true),
                    onBack = {},
                    video = { Box(Modifier.fillMaxSize().background(Color(0xFF101014))) }
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/02_player.png")
    }
}
