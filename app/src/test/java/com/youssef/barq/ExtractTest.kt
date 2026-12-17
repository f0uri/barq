package com.youssef.barq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The string scan, on pages shaped like the ones Facebook answers.
 *
 * The real page is 170 KB of JSON inside HTML; these are the same keys, cut down, so the rules
 * that decide what to play are tested without a network.
 */
class ExtractTest {

    private val reelPage = """
        {"require":[["RelayPrefetchedStreamCache",{"result":{"data":{"video":{
        "browser_native_sd_url":"https:\/\/video.ams1-1.fna.fbcdn.net\/o1\/v\/t39.2466-1\/sd.mp4?_nc_cat=1\u0026oe=6941A0B2\u0026oh=abc",
        "browser_native_hd_url":"https:\/\/video.ams1-1.fna.fbcdn.net\/o1\/v\/t39.2466-1\/hd.mp4?_nc_cat=1\u0026oe=6941A0B2\u0026oh=def",
        "playable_url":"https:\/\/video.ams1-1.fna.fbcdn.net\/o1\/v\/t39.2466-1\/play.mp4?oe=6941A0B2"
        }}}}]]}
    """.trimIndent()

    @Test
    fun theEscapesAreUndone() {
        val raw = """https:\/\/video.xx.fbcdn.net\/o1\/v\/a.mp4?a=1\u0026b=2\u003D3"""
        assertEquals("https://video.xx.fbcdn.net/o1/v/a.mp4?a=1&b=2=3", Extract.unescape(raw))
    }

    @Test
    fun aReelPageGivesItsStandardAndHighAddress() {
        val found = Extract.parse(reelPage)
        assertTrue(found.sd.contains("sd.mp4"))
        assertTrue(found.hd.contains("hd.mp4"))
        assertTrue(found.sd.startsWith("https://video.ams1-1.fna.fbcdn.net/"))
        assertTrue(found.sd.contains("oe=6941A0B2"))
    }

    @Test
    fun theDashManifestKeepsItsOwnBaseUrl() {
        val page = """{"dash_manifest_xml_string":"\u003CMPD\u003E\u003CBaseURL\u003Ehttps:\/\/video.xx.fbcdn.net\/o1\/v\/dash.mpd\u003C\/BaseURL\u003E\u003C\/MPD\u003E"}"""
        assertEquals("https://video.xx.fbcdn.net/o1/v/dash.mpd", Extract.dashBase(page))
    }

    @Test
    fun aPageWithNoKnownKeyStillGivesUpItsAddress() {
        val page = """<html><script>var v = "https:\/\/scontent.xx.fbcdn.net\/o1\/v\/clip.mp4?oe=1";</script></html>"""
        val found = Extract.parse(page)
        assertTrue(found.addresses().any { it.contains("clip.mp4") })
    }

    @Test
    fun theZeroRatedTwinIsTheSameAddressOnThePrefixedHost() {
        val url = "https://video.ams1-1.fna.fbcdn.net/o1/v/t39/hd.mp4?oe=6941A0B2&oh=x"
        assertEquals(
            "https://z-m-video.ams1-1.fna.fbcdn.net/o1/v/t39/hd.mp4?oe=6941A0B2&oh=x",
            Extract.twin(url)
        )
    }

    @Test
    fun aHostWithNoTwinIsLeftAlone() {
        assertNull(Extract.twin("https://scontent.xx.fbcdn.net/o1/v/a.jpg"))
        assertNull(Extract.twin("https://z-m-video.ams1-1.fna.fbcdn.net/o1/v/hd.mp4"))
        assertNull(Extract.twin("https://www.instagram.com/reel/Cx1aB2cD3eF/"))
    }
}
