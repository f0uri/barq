package com.youssef.barq

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * What the accessibility service leaves behind when the system takes it away.
 *
 * The two hooks are static: a listener left in place after the service is destroyed keeps the
 * floating service alive through it. Turning the service off is a normal thing to do, so this is
 * the state it has to leave.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReelA11yServiceLifecycleTest {

    @Test
    fun destroyingTheServiceUnhooksBothCallbacks() {
        ReelA11yService.onScroll = {}
        ReelA11yService.onCopyClick = {}

        Robolectric.buildService(ReelA11yService::class.java).create().destroy()

        assertNull("a scroll hook survived the service", ReelA11yService.onScroll)
        assertNull("a copy hook survived the service", ReelA11yService.onCopyClick)
    }
}
