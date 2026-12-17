package com.youssef.barq

import android.util.Log

/**
 * Where the time went, in order, in milliseconds.
 *
 * He reported about forty seconds before anything appeared, so this is not a guess: the resolve
 * start, the page response, each probe, the moment the source is set and the first rendered frame
 * are all stamped here, and the same numbers are shown on the panel and in an error card.
 */
object Timing {

    private const val TAG = "BarqTiming"
    private val marks = LinkedHashMap<String, Long>()

    @Synchronized
    fun reset() {
        marks.clear()
        marks["start"] = System.nanoTime()
    }

    @Synchronized
    fun mark(name: String) {
        marks[name] = System.nanoTime()
    }

    /** "start 0 · page 812 · twin 96 · ready 1204 · source 1210 · frame 1610". */
    @Synchronized
    fun summary(): String {
        val first = marks["start"] ?: return ""
        val parts = ArrayList<String>()
        for ((name, at) in marks) {
            parts.add(name + " " + ((at - first) / 1_000_000))
        }
        return parts.joinToString(" · ")
    }

    @Synchronized
    fun log() {
        // A plain JVM test has no android.util.Log; a missing log line is never a crash.
        runCatching { Log.i(TAG, summary()) }
    }

    /** Milliseconds between two marks, or -1 when one is missing. */
    @Synchronized
    fun between(from: String, to: String): Long {
        val a = marks[from] ?: return -1
        val b = marks[to] ?: return -1
        return (b - a) / 1_000_000
    }
}
