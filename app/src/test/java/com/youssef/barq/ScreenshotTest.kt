package com.youssef.barq

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
 * The home screen as it is drawn, on the JVM, in both states of the floating icon.
 *
 * This exists because a control was reported as present while the binary never drew it. A render
 * of the changed screen is the evidence; a compile is not.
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
    fun theHomeScreenWithTheIconOn() {
        rule.setContent {
            Frame {
                HomeScreen(
                    state = HomeState(
                        link = "https://www.facebook.com/share/v/1MZseinjyU/",
                        phase = Phase.READY,
                        quality = "بلا بيانات"
                    ),
                    onLink = {},
                    onPlay = {},
                    bubbleOn = true,
                    bubbleNote = "",
                    onBubble = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/10_home_icon_on.png")
    }

    @Test
    fun theHomeScreenWhenThePermissionWasRefused() {
        rule.setContent {
            Frame {
                HomeScreen(
                    state = HomeState(link = "", phase = Phase.IDLE),
                    onLink = {},
                    onPlay = {},
                    bubbleOn = false,
                    bubbleNote = "لم يُمنح الإذن، والأيقونة لن تظهر. يمكنك منحه من إعدادات التطبيق.",
                    onBubble = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/11_home_icon_refused.png")
    }
}
