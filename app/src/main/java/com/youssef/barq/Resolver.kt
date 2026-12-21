package com.youssef.barq

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A link becomes a playable address here.
 *
 * The order is the whole point: the zero-rated twin is tried first, the standard address is what
 * the player starts on, and a failure is a sentence rather than a spinner. Nothing is written to
 * disk: the addresses are signed and short-lived, so they live in memory for five minutes and
 * are dropped the moment one of them is refused.
 */
object Resolver {

    /** A resolved reel: the addresses, and when they were read. */
    data class Ready(
        val id: String,
        val sd: String,
        val hd: String,
        val hls: String,
        val zeroRated: Boolean,
        val at: Long
    ) {
        val first: String get() = sd.ifBlank { hd.ifBlank { hls } }
        fun playable(): Boolean = first.isNotBlank()
    }

    sealed interface Result {
        data class Ok(val ready: Ready) : Result
        data class Fail(val reason: Reason) : Result
    }

    enum class Reason {
        NOT_A_REEL,
        NETWORK,
        NO_VIDEO,
        REFUSED
    }

    /** Five minutes, in memory, keyed by the reel's own id. */
    private const val TTL_MS = 5 * 60 * 1000L
    private const val ATTEMPTS = 3
    private const val BETWEEN_MS = 600L

    private val cache = HashMap<String, Ready>()

    fun cached(id: String, now: Long = System.currentTimeMillis()): Ready? {
        val hit = synchronized(cache) { cache[id] } ?: return null
        if (now - hit.at > TTL_MS) {
            synchronized(cache) { cache.remove(id) }
            return null
        }
        return hit
    }

    fun drop(id: String) {
        synchronized(cache) { cache.remove(id) }
    }

    fun remember(ready: Ready) {
        synchronized(cache) { cache[ready.id] = ready }
    }

    /**
     * Blocking: call it off the main thread.
     *
     * Three attempts at most, 600 ms apart, each one a single GET with an 11 s ceiling, and the
     * addresses probed with a one-byte range before they are trusted. A 4xx ends it on the spot:
     * the server answered, and asking again does not change its mind. If nothing works the answer
     * says why, and the screen says it in its own words.
     */
    fun resolve(link: String): Result {
        val address = Links.extract(link) ?: return Result.Fail(Reason.NOT_A_REEL)
        if (Links.kind(address) == LinkKind.UNKNOWN) return Result.Fail(Reason.NOT_A_REEL)
        // A fb.watch link carries no id of its own; its address is the key, and the redirect
        // that the one GET follows is what turns it into a reel.
        val id = Links.id(address) ?: address
        cached(id)?.let { return Result.Ok(it) }
        var sawPage = false
        repeat(ATTEMPTS) { attempt ->
            when (val page = Fetcher.page(address)) {
                // A refusal is the answer: no retry, no rewritten link, no spinner left running.
                is Fetcher.Page.Denied -> return Result.Fail(Reason.REFUSED)
                is Fetcher.Page.Body -> {
                    sawPage = true
                    val found = Extract.parse(page.html)
                    if (!found.empty) {
                        val ready = best(id, found)
                        if (ready != null) {
                            remember(ready)
                            return Result.Ok(ready)
                        }
                    }
                }
                Fetcher.Page.Failed -> Unit
            }
            if (attempt < ATTEMPTS - 1) Thread.sleep(BETWEEN_MS)
        }

        // One last try, with the share link's own path segment rewritten from v to r. The reel
        // is the same; only the shape Facebook answers with its player changes.
        val rewritten = Links.shareRewrite(address)
        if (rewritten != null) {
            when (val page = Fetcher.page(rewritten)) {
                is Fetcher.Page.Denied -> return Result.Fail(Reason.REFUSED)
                is Fetcher.Page.Body -> {
                    sawPage = true
                    val found = Extract.parse(page.html)
                    if (!found.empty) {
                        val ready = best(id, found)
                        if (ready != null) {
                            remember(ready)
                            return Result.Ok(ready)
                        }
                    }
                }
                Fetcher.Page.Failed -> Unit
            }
        }
        return Result.Fail(if (sawPage) Reason.NO_VIDEO else Reason.NETWORK)
    }

    /**
     * Which of the page's addresses to keep.
     *
     * The twin is preferred because it costs him no data; when it answers, both the standard and
     * the high address are moved onto it. When it does not, the normal host is kept as it came.
     * An address that does not answer a one-byte range is dropped rather than handed to the player
     * to fail on.
     */
    private fun best(id: String, found: Found): Ready? {
        val sdTwin = Extract.twin(found.sd)
        val hdTwin = Extract.twin(found.hd)
        // Every probe the answer depends on runs at once. They used to run one after another
        // before Ready was emitted, so the high pair - which the player never opens unless sd
        // fails - sat between his tap and the first frame for nothing.
        val answered = probe(
            listOfNotNull(
                sdTwin,
                hdTwin,
                found.sd.takeIf { it.isNotBlank() },
                found.hd.takeIf { it.isNotBlank() }
            )
        )
        val sdTwinOk = sdTwin?.takeIf { it in answered }
        val hdTwinOk = hdTwin?.takeIf { it in answered }
        val zeroRated = sdTwinOk != null || hdTwinOk != null

        val sd = sdTwinOk ?: found.sd.takeIf { it.isNotBlank() && it in answered }.orEmpty()
        val hd = hdTwinOk ?: found.hd.takeIf { it.isNotBlank() && it in answered }.orEmpty()
        val hls = found.hls.takeIf { it.isNotBlank() }.orEmpty()
        val dash = found.dash.takeIf { it.isNotBlank() }.orEmpty()

        val first = sd.ifBlank { hd.ifBlank { hls.ifBlank { dash } } }
        if (first.isBlank()) return null
        return Ready(id = id, sd = sd, hd = hd, hls = hls, zeroRated = zeroRated, at = System.currentTimeMillis())
    }

    /** The probes, all at once: the answer is a set of addresses, not a queue. */
    private fun probe(addresses: List<String>): Set<String> {
        val distinct = addresses.distinct()
        if (distinct.isEmpty()) return emptySet()
        val futures = distinct.map { address ->
            CompletableFuture.supplyAsync({ Fetcher.answers(address) }, probes)
        }
        return distinct.filterIndexed { index, _ ->
            runCatching { futures[index].get(PROBE_WAIT_S, TimeUnit.SECONDS) }.getOrDefault(false)
        }.toSet()
    }

    /** Probes run on their own threads: four of them, each with its own 4 s call ceiling. */
    private val probes: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "barq-probe").apply { isDaemon = true }
    }

    /** Longer than a probe's own ceiling, so this wait never decides the answer. */
    private const val PROBE_WAIT_S = 12L

    /** The line the screen shows for a refusal, in the app's own words. */
    fun line(reason: Reason): String = when (reason) {
        Reason.NOT_A_REEL -> "هذا ليس رابط ريل"
        Reason.NETWORK -> "تعذّر الوصول إلى الرابط"
        Reason.NO_VIDEO -> "لم نجد فيديو في هذا الرابط"
        Reason.REFUSED -> "رفض الخادم تشغيل هذا الفيديو"
    }
}
