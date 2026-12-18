package com.youssef.barq

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four rules that keep the accessibility service on a short leash.
 *
 * Armed only, Facebook only, a Facebook link the paste path accepts only, and a scroll only closes
 * something that is already open.
 */
class CopyGateTest {

    @Test
    fun nothingHappensWhileTheIconIsOff() {
        assertFalse(CopyGate.shouldAct(CopyGate.FACEBOOK_PACKAGE, armed = false))
        assertFalse(CopyGate.scrollCloses(armed = false, layerOpen = true))
    }

    @Test
    fun anotherAppIsIgnoredEvenWithTheRightLabel() {
        assertFalse(CopyGate.shouldAct("com.whatsapp", armed = true))
        assertFalse(CopyGate.shouldAct("com.android.chrome", armed = true))
        assertFalse(CopyGate.shouldAct(null, armed = true))
        assertTrue(CopyGate.shouldAct(CopyGate.FACEBOOK_PACKAGE, armed = true))
    }

    @Test
    fun onlyAFacebookLinkIsAccepted() {
        assertTrue(CopyGate.isReelLink("https://www.facebook.com/reel/682865820350105"))
        assertTrue(CopyGate.isReelLink("https://www.facebook.com/reels/682865820350105/"))
        assertTrue(CopyGate.isReelLink("https://www.facebook.com/share/v/1MZseinjyU/"))
        // The two shapes a share from the Facebook app most often hands over, and a video.
        // All three play when pasted, so all three have to pass here too.
        assertTrue(CopyGate.isReelLink("https://www.facebook.com/share/r/1MZseinjyU/"))
        assertTrue(CopyGate.isReelLink("https://fb.watch/x1y2z3AbC/"))
        assertTrue(CopyGate.isReelLink("https://www.facebook.com/videos/123456789"))
        // Everything else: a message, another site, Instagram, a profile, nothing at all.
        assertFalse(CopyGate.isReelLink("hello"))
        assertFalse(CopyGate.isReelLink(""))
        assertFalse(CopyGate.isReelLink(null))
        assertFalse(CopyGate.isReelLink("https://www.instagram.com/reel/Cabc123/"))
        assertFalse(CopyGate.isReelLink("https://www.facebook.com/profile.php?id=100012345678901"))
        assertFalse(CopyGate.isReelLink("https://example.com/reel/682865820350105"))
    }

    @Test
    fun aScrollOnlyClosesAnOpenLayer() {
        assertTrue(CopyGate.scrollCloses(armed = true, layerOpen = true))
        assertFalse(CopyGate.scrollCloses(armed = true, layerOpen = false))
    }
}
