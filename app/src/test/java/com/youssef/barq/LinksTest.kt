package com.youssef.barq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The link shapes a phone actually hands over. No network, no device. */
class LinksTest {

    @Test
    fun aFacebookReelCarriesItsId() {
        assertEquals("682865820350105", Links.id("https://www.facebook.com/reel/682865820350105/"))
        assertEquals("682865820350105", Links.id("https://www.facebook.com/reels/682865820350105"))
        assertEquals("123456789012345", Links.id("https://www.facebook.com/someone/videos/123456789012345/"))
        assertEquals("10153231379946729", Links.id("https://www.facebook.com/watch/?v=10153231379946729"))
    }

    @Test
    fun anInstagramReelCarriesItsShortcode() {
        assertEquals("Cx1aB2cD3eF", Links.id("https://www.instagram.com/reel/Cx1aB2cD3eF/?igsh=abc"))
        assertEquals("Cx1aB2cD3eF", Links.id("https://www.instagram.com/reels/Cx1aB2cD3eF/"))
        assertEquals("Cx1aB2cD3eF", Links.id("https://instagram.com/p/Cx1aB2cD3eF/"))
    }

    @Test
    fun aSharedLinkWithWordsAroundItIsStillRead() {
        val shared = "شوف هاد الريل https://www.facebook.com/reel/682865820350105/?s=copy، عجبني"
        assertEquals("https://www.facebook.com/reel/682865820350105/?s=copy", Links.extract(shared))
        assertEquals("682865820350105", Links.id(shared))
        assertTrue(Links.isReel(shared))
    }

    @Test
    fun aTrailingFullStopIsNotPartOfTheAddress() {
        assertEquals("https://www.instagram.com/reel/Cx1aB2cD3eF/", Links.extract("https://www.instagram.com/reel/Cx1aB2cD3eF/."))
    }

    @Test
    fun aProfileIsNotAReel() {
        assertEquals(LinkKind.UNKNOWN, Links.kind("https://www.facebook.com/zuck"))
        assertEquals(LinkKind.UNKNOWN, Links.kind("https://www.instagram.com/nasa/"))
        assertEquals(LinkKind.UNKNOWN, Links.kind("https://example.com/reel/1234567890"))
    }

    @Test
    fun fbWatchIsAcceptedWithoutAnId() {
        assertEquals(LinkKind.FACEBOOK, Links.kind("https://fb.watch/rAbCdEfGhI/"))
        assertNull(Links.id("https://fb.watch/rAbCdEfGhI/"))
    }
}
