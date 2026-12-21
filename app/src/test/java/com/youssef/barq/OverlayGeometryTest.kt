package com.youssef.barq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No window can be placed at y = 0 under a status bar.
 *
 * The bug this guards: the full-screen state used MATCH_PARENT at y = 0 and bypassed the clamp,
 * so the player filled the screen from under the status bar while the floating window was fine.
 * Every state now goes through [OverlayGeometry], and these assertions are about the numbers it
 * returns, not about a screenshot.
 */
class OverlayGeometryTest {

    private val screenW = 1080
    private val screenH = 2400
    private val top = 72      // a real status bar at density 3
    private val bottom = 126  // a real navigation bar at density 3

    @Test
    fun fullscreenStartsBelowTheStatusBar() {
        val frame = OverlayGeometry.fullscreen(screenW, screenH, top, bottom)
        assertEquals("the top of the full-screen window is the status bar height", top, frame.y)
        assertTrue(frame.y > 0)
        assertEquals("the height is the space between the bars", screenH - top - bottom, frame.height)
        assertEquals(screenW, frame.width)
    }

    @Test
    fun theHeightBetweenTheBarsNeverMatchesTheWholeScreen() {
        val frame = OverlayGeometry.fullscreen(screenW, screenH, top, bottom)
        assertTrue("a full-screen window must not be the full display height", frame.height < screenH)
    }

    @Test
    fun everyStateKeepsItsTopBelowTheBar() {
        val floating = OverlayGeometry.floating(screenW, screenH, 700, 40, 0, top, bottom, 72)
        val bubble = OverlayGeometry.bubble(screenW, screenH, 162, 900, 0, top, bottom, 72)
        val panel = OverlayGeometry.panel(screenW, screenH, top, bottom)
        for ((name, y) in listOf("floating" to floating.y, "bubble" to bubble.y, "panel" to panel.y)) {
            assertEquals("$name starts at the status bar", top, y)
            assertTrue("$name is not at zero", y > 0)
        }
    }

    @Test
    fun theFloatingWindowStaysInsideTheUsableArea() {
        val frame = OverlayGeometry.floating(screenW, screenH, 700, 40, 100_000, top, bottom, 72)
        assertTrue(frame.y + frame.height <= screenH - bottom - 72)
        assertEquals(700, frame.width)
        assertEquals(700 * 9 / 16, frame.height)
    }

    @Test
    fun aPortraitPlacementReclampsInsideALandscapeScreen() {
        // The window does not rotate with the screen: its saved x/y are portrait numbers. On the
        // landscape display they are clamped into the usable area instead of hanging off the edge.
        val landscapeW = 2400
        val landscapeH = 1080
        val frame = OverlayGeometry.floating(landscapeW, landscapeH, 700, 1800, 1900, top, bottom, 72)
        assertTrue("x stays on the screen", frame.x >= 0 && frame.x + frame.width <= landscapeW)
        assertTrue("y stays on the screen", frame.y >= top && frame.y + frame.height <= landscapeH - bottom - 72)
    }

    @Test
    fun rotationRelaysOutEveryWindowItOwns() {
        // The bug this guards: onConfigurationChanged re-laid-out the window only when it was
        // fullscreen, so a floating window kept its portrait rectangle, and an open layer was not
        // touched at all.
        val raw = File("src/main/java/com/youssef/barq/FloatService.kt").readText()
        // Only the method: the rest of the file contains closeLayer() calls that would make this
        // assertion pass without the rotation path doing anything.
        val block = raw.substringAfter("override fun onConfigurationChanged").substringBefore("// ----")
        assertFalse(
            "the window must be re-laid-out in both states",
            block.contains("if (fullscreen) applyWindowLayout()")
        )
        assertTrue("applyWindowLayout() runs on every rotation", block.contains("applyWindowLayout()"))
        assertTrue("an open layer closes on rotation", block.contains("closeLayer()"))
    }

    @Test
    fun noWindowInTheServiceIsBuiltWithZeroYAndMatchParentHeight() {
        // The guard the brief asked for: the source itself may not hand a window the whole screen.
        val raw = File("src/main/java/com/youssef/barq/FloatService.kt").readText()
        // Comments talk about the bug; only code counts.
        val source = raw.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        val zeroY = Regex("""y\s*=\s*0\b""").findAll(source).toList()
        assertEquals("no window sets y = 0: " + zeroY.map { it.value }, 0, zeroY.size)
        val matchParentWindows = Regex("""baseParams\(\s*WindowManager\.LayoutParams\.MATCH_PARENT""")
            .findAll(source).toList()
        assertEquals("no window is built MATCH_PARENT by baseParams", 0, matchParentWindows.size)
        // And every window path goes through the geometry that clamps it.
        assertTrue(source.contains("OverlayGeometry.fullscreen("))
        assertTrue(source.contains("OverlayGeometry.floating("))
        assertTrue(source.contains("OverlayGeometry.bubble("))
        assertTrue(source.contains("OverlayGeometry.panel("))
    }
}
