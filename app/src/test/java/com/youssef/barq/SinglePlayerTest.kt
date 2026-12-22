package com.youssef.barq

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One player at a time.
 *
 * The overlay and the full player each own an engine, and nothing coordinated them: a reel playing
 * in the floating window kept playing above the app while the full player started underneath it,
 * so two reels played at once. This guards the rule where the full player is opened, and the stop
 * action it relies on.
 */
class SinglePlayerTest {

    private val app = File("src/main/java/com/youssef/barq/BarqApp.kt").readText()
    private val service = File("src/main/java/com/youssef/barq/FloatService.kt").readText()

    private fun openPlayerBody(): String =
        app.substringAfter("fun openPlayer(").substringBefore("fun autoPlay(")

    @Test
    fun openingThePlayerStopsTheOverlayFirst() {
        val body = openPlayerBody()
        assertTrue("the overlay is stopped on the way in", body.contains("FloatService.ACTION_STOP"))
        assertTrue(
            "the stop comes before the activity starts",
            body.indexOf("ACTION_STOP") < body.indexOf("startActivity")
        )
    }

    @Test
    fun theStopIsGuardedSoItCannotStartTheService() {
        // Sending the intent unconditionally would start the service, and its onCreate shows the
        // icon: tapping watch would make an icon appear.
        assertTrue(
            "the stop only runs while the service is running",
            openPlayerBody().contains("if (FloatService.isRunning)")
        )
    }

    @Test
    fun theStopActionClosesBothWindowsAndKeepsTheIcon() {
        assertTrue("the action is wired", service.contains("ACTION_STOP -> closeAll()"))
        val closeAll = service.substringAfter("private fun closeAll()").substringBefore("// ----")
        assertTrue("the layer goes", closeAll.contains("remove(layer)"))
        assertTrue("the window goes", closeAll.contains("remove(window)"))
        assertTrue("the engine is released", closeAll.contains("engine?.release()"))
        assertTrue("the icon comes back", closeAll.contains("showBubble()"))
    }
}
