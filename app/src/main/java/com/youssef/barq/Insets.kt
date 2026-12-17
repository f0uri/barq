package com.youssef.barq

import android.content.res.Resources

/**
 * The bar heights an overlay window has to stay clear of.
 *
 * An overlay window is placed in display coordinates and receives no activity insets, so the
 * numbers are taken from two places and the larger wins: the window metrics' own inset (which a
 * service context can report as zero on some builds) and the platform's own dimension. The 24dp
 * floor is the last guard: on any device with a status bar the result is never zero.
 */
object Insets {

    private const val FLOOR_DP = 24

    fun statusBar(resources: Resources, metricsInsetPx: Int): Int =
        maxOf(metricsInsetPx, dimension(resources, "status_bar_height"), dp(resources, FLOOR_DP))

    fun navigationBar(resources: Resources, metricsInsetPx: Int): Int =
        maxOf(metricsInsetPx, dimension(resources, "navigation_bar_height"))

    private fun dimension(resources: Resources, name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun dp(resources: Resources, value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
