package com.youssef.barq

/** Where a window goes, in display pixels. */
data class Frame(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * The one place a window's rectangle is computed.
 *
 * Every overlay window - the bubble, the panel, the floating player and the full-screen player -
 * goes through here, so no path can set its own height and land at y = 0. That was the bug: the
 * full-screen state used MATCH_PARENT at y = 0 and bypassed the clamp entirely, which is why the
 * player kept filling the screen from under the status bar.
 *
 * The rule is the same in both states: the top is the status bar inset, the bottom is the screen
 * minus the navigation bar inset, and the height is the space between them.
 */
object OverlayGeometry {

    /** The usable area: below the status bar, above the navigation bar. */
    fun contentHeight(screenH: Int, topInset: Int, bottomInset: Int): Int =
        (screenH - topInset - bottomInset).coerceAtLeast(1)

    /** Full screen: the whole width, and the height between the two bars. */
    fun fullscreen(screenW: Int, screenH: Int, topInset: Int, bottomInset: Int): Frame =
        Frame(0, topInset, screenW, contentHeight(screenH, topInset, bottomInset))

    /** The floating player: 16:9, dragged, kept inside the usable area with a dead zone below. */
    fun floating(
        screenW: Int,
        screenH: Int,
        width: Int,
        desiredX: Int,
        desiredY: Int,
        topInset: Int,
        bottomInset: Int,
        deadZone: Int
    ): Frame {
        val safeWidth = width.coerceIn(1, screenW)
        val height = safeWidth * 9 / 16
        val minY = topInset
        val maxY = (screenH - bottomInset - deadZone - height).coerceAtLeast(minY)
        val x = desiredX.coerceIn(0, (screenW - safeWidth).coerceAtLeast(0))
        return Frame(x, desiredY.coerceIn(minY, maxY), safeWidth, height)
    }

    /** The bubble: a square, kept inside the usable area with the same dead zone. */
    fun bubble(
        screenW: Int,
        screenH: Int,
        size: Int,
        desiredX: Int,
        desiredY: Int,
        topInset: Int,
        bottomInset: Int,
        deadZone: Int
    ): Frame {
        val minY = topInset
        val maxY = (screenH - bottomInset - deadZone - size).coerceAtLeast(minY)
        val x = desiredX.coerceIn(0, (screenW - size).coerceAtLeast(0))
        return Frame(x, desiredY.coerceIn(minY, maxY), size, size)
    }

    /** The input panel: full width, between the bars, so its card is never behind them. */
    fun panel(screenW: Int, screenH: Int, topInset: Int, bottomInset: Int): Frame =
        Frame(0, topInset, screenW, contentHeight(screenH, topInset, bottomInset))
}
