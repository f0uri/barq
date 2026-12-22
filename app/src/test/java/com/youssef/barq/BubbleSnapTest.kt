package com.youssef.barq

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The icon's snap to the edge, and everything that has to be able to stop it.
 *
 * The animator used to be a local: nothing held it, so grabbing the icon again inside its 180 ms
 * left it writing x while the finger wrote x, and the icon jumped toward the old target under his
 * thumb. These assertions are about the wiring, which is where the bug was.
 */
class BubbleSnapTest {

    private val raw = File("src/main/java/com/youssef/barq/FloatService.kt").readText()

    private fun snapBubble(): String =
        raw.substringAfter("private fun snapBubble(").substringBefore("// ----")

    @Test
    fun theSnapIsHeldSomewhereItCanBeCancelled() {
        assertTrue("the animator is a field", raw.contains("private var snap: ValueAnimator?"))
    }

    @Test
    fun touchingTheIconStopsTheSnapBeforeItReadsThePosition() {
        val down = raw.substringAfter("MotionEvent.ACTION_DOWN ->").substringBefore("MotionEvent.ACTION_MOVE")
        assertTrue("the touch cancels a running snap", down.contains("snap?.cancel()"))
        assertTrue(
            "and before fromX is read, or the drag starts from a moving number",
            down.indexOf("snap?.cancel()") < down.indexOf("fromX = bubbleX")
        )
    }

    @Test
    fun aNewSnapStopsTheOldOne() {
        val body = snapBubble()
        assertTrue("the previous snap is cancelled", body.contains("snap?.cancel()"))
        assertTrue(
            "before the new one is built",
            body.indexOf("snap?.cancel()") < body.indexOf("ValueAnimator.ofInt")
        )
        assertTrue("and kept", body.contains("snap = animator"))
    }

    @Test
    fun theServiceCancelsItOnTheWayOut() {
        val destroy = raw.substringAfter("override fun onDestroy()")
            .substringBefore("override fun onConfigurationChanged")
        assertTrue("onDestroy cancels the snap", destroy.contains("snap?.cancel()"))
    }

    @Test
    fun onlyAFinishedSnapSavesThePosition() {
        // cancel() sends onAnimationEnd as well as onAnimationCancel, so the save cannot rely on
        // the end callback alone: the flag is what separates a finished snap from a cancelled one.
        val body = snapBubble()
        assertTrue("the cancel is noticed", body.contains("onAnimationCancel"))
        val end = body.substringAfter("override fun onAnimationEnd")
        val flag = end.indexOf("cancelled")
        assertTrue("the end callback checks the flag", flag >= 0)
        assertTrue("before it saves", flag < end.indexOf("prefs.edit()"))
    }
}
