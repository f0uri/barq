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

    /**
     * The reel's video, minus the strip its own action buttons live in.
     *
     * The window is the video and nothing else, so the strip is not ours at all: Facebook's own
     * like/comment/share buttons stay uncovered, visible and tappable. In Arabic the reel puts
     * that strip on the left, which is the end side, so it is cut from the left edge.
     *
     * The top and bottom pads are the reel's own chrome above and below the video - the tabs at
     * the top, the caption and the bar at the bottom - measured off a 720x1612 reel screen and
     * stored in dp so they can be corrected without a rebuild.
     */
    /**
     * The same rectangle, but as a share of the real screen height.
     *
     * dp values came out at 230 and 1440 on his phone where 176 and 1404 were asked for: the
     * display does not report the density the layout assumed. A fraction of the actual screen
     * height cannot drift that way - 170 of 1612 is 10.55%, and 212 is 13.15%, on any phone.
     */
    fun videoAreaByFraction(
        screenW: Int,
        screenH: Int,
        topFraction: Float,
        bottomFraction: Float,
        strip: Int
    ): Frame {
        val top = (screenH * topFraction).toInt().coerceIn(0, (screenH / 2).coerceAtLeast(0))
        val bottom = (screenH * bottomFraction).toInt().coerceIn(0, (screenH - top - 1).coerceAtLeast(0))
        return videoArea(screenW, screenH, top, bottom, strip)
    }

    fun videoArea(
        screenW: Int,
        screenH: Int,
        padTop: Int,
        padBottom: Int,
        strip: Int
    ): Frame {
        val safeStrip = strip.coerceIn(0, (screenW / 2).coerceAtLeast(0))
        val top = padTop.coerceIn(0, (screenH / 2).coerceAtLeast(0))
        val bottom = padBottom.coerceIn(0, (screenH - top - 1).coerceAtLeast(0))
        return Frame(
            x = safeStrip,
            y = top,
            width = (screenW - safeStrip).coerceAtLeast(1),
            height = (screenH - top - bottom).coerceAtLeast(1)
        )
    }

    /** The input panel: full width, between the bars, so its card is never behind them. */
    fun panel(screenW: Int, screenH: Int, topInset: Int, bottomInset: Int): Frame =
        Frame(0, topInset, screenW, contentHeight(screenH, topInset, bottomInset))
}
