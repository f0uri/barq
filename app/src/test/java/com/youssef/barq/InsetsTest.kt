package com.youssef.barq

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The number the overlay clamps against is never zero on a device with a status bar.
 *
 * This is the assertion that matters: an overlay window is placed in display coordinates, so a
 * zero here is exactly the bug where the player sat under the notification bar.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InsetsTest {

    @Test
    fun theStatusBarIsNeverZero() {
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        // Even when the metrics report nothing, the platform dimension and the floor stand.
        val withZeroMetrics = Insets.statusBar(resources, 0)
        println("statusBar(metrics=0) = " + withZeroMetrics + "px at density " + resources.displayMetrics.density)
        assertTrue(withZeroMetrics > 0)
        // And a real metrics inset is never reduced.
        assertTrue(Insets.statusBar(resources, 500) >= 500)
    }
}
