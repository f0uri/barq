package com.youssef.barq

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The contrast floor, computed from the colours the code actually uses.
 *
 * White text on the brand red measured 3.79:1 and the quiet text measured under 4.5:1 on every
 * surface it sits on. Both are below the floor for text this size, and both are easy to
 * reintroduce, so the numbers are computed here from the hex in the source rather than trusted to
 * a comment.
 */
class ContrastTest {

    private val design = File("src/main/java/com/youssef/barq/Design.kt").readText()

    private fun token(name: String): String {
        val found = Regex("val $name = Color\\(0xFF([0-9A-Fa-f]{6})\\)").find(design)
            ?: error("no $name token in Design.kt")
        return found.groupValues[1]
    }

    private fun channel(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    private fun luminance(hex: String): Double {
        val r = channel(hex.substring(0, 2).toInt(16))
        val g = channel(hex.substring(2, 4).toInt(16))
        val b = channel(hex.substring(4, 6).toInt(16))
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun whiteTextOnTheFillMeetsTheFloor() {
        val ratio = contrast("FFFFFF", token("AccentFill"))
        assertTrue("white on the fill measures $ratio, under 4.5:1", ratio >= 4.5)
    }

    @Test
    fun theBrandRedIsNotUsableBehindWhiteText() {
        // Why AccentFill exists: the accent is for strokes, tints, progress and icons, not text.
        val ratio = contrast("FFFFFF", token("Accent"))
        assertTrue("if this now passes, the fill token can go", ratio < 4.5)
    }

    @Test
    fun theQuietTextMeetsTheFloorOnEverySurface() {
        val text = token("Text3")
        for (surface in listOf("Surface2", "Surface", "Ground")) {
            val ratio = contrast(text, token(surface))
            assertTrue("Text3 on $surface measures $ratio, under 4.5:1", ratio >= 4.5)
        }
    }

    @Test
    fun theAccentAsTextMeetsTheFloorOnEverySurface() {
        // The accent itself fails on Surface2 (4.08:1), so a text use needs the lighter red.
        val accentText = token("AccentText")
        for (surface in listOf("Surface2", "Surface", "Ground")) {
            val ratio = contrast(accentText, token(surface))
            assertTrue("accent text on $surface measures $ratio, under 4.5:1", ratio >= 4.5)
        }
        assertTrue(
            "the accent as text on Surface2 is why AccentText exists",
            contrast(token("Accent"), token("Surface2")) < 4.5
        )
        val screens = File("src/main/java/com/youssef/barq/Screens.kt").readText()
        assertTrue("the state label uses the text red", screens.contains("Tokens.AccentText"))
    }

    @Test
    fun everyFillBehindWhiteTextUsesTheDarkerRed() {
        val screens = File("src/main/java/com/youssef/barq/Screens.kt").readText()
        val panel = File("src/main/java/com/youssef/barq/InputPanel.kt").readText()
        val chrome = File("src/main/java/com/youssef/barq/Chrome.kt").readText()

        val layer = File("src/main/java/com/youssef/barq/PlayerLayer.kt").readText()

        assertTrue("the home screen's watch button", screens.contains("Tokens.AccentFill"))
        assertTrue("the panel's watch button", panel.contains("0xFFE0223B"))
        assertTrue("the panel's placeholder", panel.contains("0xFF828FA9"))
        assertFalse("the old placeholder colour is gone", panel.contains("0xFF6E7B96"))
        // Two more fills carry small text than the report named: the quality chip in the player's
        // chrome (white at 12sp) and the retry label in the floating layer (#E9EEF9 at 13sp).
        assertTrue("the quality chip", chrome.contains("0xFFE0223B"))
        assertTrue("the layer's retry button", layer.contains("0xFFE0223B"))
        // #E9EEF9 on that fill measures 4.05:1, so the label had to become white.
        val retry = layer.substringAfter("text = \"حاول مرة أخرى\"").substringBefore("setOnClickListener")
        assertTrue("the retry label is white", retry.contains("0xFFFFFFFF.toInt()"))
    }
}
