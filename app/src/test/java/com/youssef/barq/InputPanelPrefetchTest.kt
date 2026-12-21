package com.youssef.barq

import android.app.Activity
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The prefetch the panel starts while he is still looking at it.
 *
 * It is invisible on screen - it only makes the tap on watch cheap - so this is the only place it
 * can be shown to happen at all: once per address, after the debounce, and never when the submit
 * is about to resolve the same address itself.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InputPanelPrefetchTest {

    private val link = "https://www.facebook.com/reel/682865820350105"

    private fun panel(started: MutableList<String>, submitted: MutableList<String> = mutableListOf()) =
        InputPanel(
            Robolectric.buildActivity(Activity::class.java).setup().get(),
            onClose = {},
            onSubmit = { submitted += it },
            onPrefetch = { started += it }
        )

    @Test
    fun fillPrefetchesOnceAfterTheDebounce() {
        val started = mutableListOf<String>()
        val view = panel(started)

        view.fill(link)
        // Nothing yet: the debounce is still running.
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the prefetch must wait for the debounce", started.isEmpty())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertEquals(listOf(Links.extract(link)), started)

        // The same address again is already prefetched: no second request.
        view.fill(link)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertEquals(1, started.size)
    }

    @Test
    fun aKeystrokeBurstIsOnePrefetchOfTheLastAddress() {
        val started = mutableListOf<String>()
        val view = panel(started)
        val field = view.field

        field.setText("https://www.facebook.com/reel/682865820")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        field.setText(link)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertEquals(listOf(Links.extract(link)), started)
    }

    @Test
    fun submitDoesNotPrefetchWhatItResolvesItself() {
        val started = mutableListOf<String>()
        val submitted = mutableListOf<String>()
        val view = panel(started, submitted)

        view.fill(link)
        view.submit()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertEquals(listOf(Links.extract(link)), submitted)
        assertTrue("a submit cancels the prefetch it is about to do itself", started.isEmpty())
    }
}
