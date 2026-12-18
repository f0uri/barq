package com.youssef.barq

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A second share, while برق is already open, must replace the field.
 *
 * The activity is singleTop, so the second link arrives in onNewIntent; the field used to keep
 * the first reel because the composable remembered its first value.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class SecondShareTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theSecondSharedReelReplacesTheFirst() {
        var initial by mutableStateOf("https://www.facebook.com/reel/682865820350105")
        rule.setContent {
            BarqTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BarqApp(initial)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("facebook.com/r…65820350105").assertExists()

        // The same thing onNewIntent does: a new link arrives while the screen is already up.
        initial = "https://www.facebook.com/share/v/1MZseinjyU/"
        rule.waitForIdle()
        rule.onNodeWithText("facebook.com/s…1MZseinjyU/").assertExists()
    }
}
