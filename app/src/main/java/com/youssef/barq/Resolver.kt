package com.youssef.barq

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
     * twin probed with a one-byte range before it is trusted. If nothing works the answer says
     * why, and the screen says it in its own words.
     */
    fun resolve(link: String): Result {
        Timing.reset()
        val address = Links.extract(link) ?: return Result.Fail(Reason.NOT_A_REEL)
        if (Links.kind(address) == LinkKind.UNKNOWN) return Result.Fail(Reason.NOT_A_REEL)
        // A fb.watch link carries no id of its own; its address is the key, and the redirect
        // that the one GET follows is what turns it into a reel.
        val id = Links.id(address) ?: address
        cached(id)?.let { return Result.Ok(it) }
        var sawPage = false
        repeat(ATTEMPTS) { attempt ->
            val html = Fetcher.page(address)
            Timing.mark("page")
            if (html != null && html.isNotBlank()) {
                sawPage = true
                val found = Extract.parse(html)
                if (!found.empty) {
                    val ready = best(id, found)
                    if (ready != null) {
                        Timing.mark("ready")
                        Timing.log()
                        remember(ready)
                        return Result.Ok(ready)
                    }
                }
            }
            if (attempt < ATTEMPTS - 1) Thread.sleep(BETWEEN_MS)
        }

        // One last try, with the share link's own path segment rewritten from v to r. The reel
        // is the same; only the shape Facebook answers with its player changes.
        val rewritten = Links.shareRewrite(address)
        if (rewritten != null) {
            val html = Fetcher.page(rewritten)
            if (html != null && html.isNotBlank()) {
                sawPage = true
                val found = Extract.parse(html)
                if (!found.empty) {
                    val ready = best(id, found)
                    if (ready != null) {
                        Timing.mark("ready")
                        Timing.log()
                        remember(ready)
                        return Result.Ok(ready)
                    }
                }
            }
        }
        return Result.Fail(if (sawPage) Reason.NO_VIDEO else Reason.NETWORK)
    }

    /**
     * Which of the page's addresses to keep.
     *
     * The twin is tried first because it costs him no data; when it answers, both the standard and
     * the high address are moved onto it. When it does not, the normal host is kept as it came.
     * An address that does not answer a one-byte range is dropped rather than handed to the player
     * to fail on.
     */
    private fun best(id: String, found: Found): Ready? {
        // He wants the best picture, so the high address is what plays. Its zero-rated twin is
        // probed first, then the high address on the normal host, and the standard address only
        // when the high one does not answer at all. Two probes at most, two seconds each.
        val hdTwin = Extract.twin(found.hd)?.takeIf { Fetcher.answers(it) }
        Timing.mark("probe-hd-twin")
        val hd = when {
            hdTwin != null -> hdTwin
            found.hd.isNotBlank() && Fetcher.answers(found.hd) -> found.hd
            else -> ""
        }
        val sdTwin = if (hd.isBlank()) Extract.twin(found.sd)?.takeIf { Fetcher.answers(it) } else null
        val sd = when {
            sdTwin != null -> sdTwin
            hd.isNotBlank() -> found.sd
            found.sd.isNotBlank() && Fetcher.answers(found.sd) -> found.sd
            else -> ""
        }
        Timing.mark("probe")
        val hls = found.hls
        val dash = found.dash
        val first = hd.ifBlank { sd.ifBlank { hls.ifBlank { dash } } }
        if (first.isBlank()) return null
        return Ready(id = id, sd = sd, hd = hd, hls = hls, zeroRated = hdTwin != null || sdTwin != null, at = System.currentTimeMillis())
    }

    /** The line the screen shows for a refusal, in the app's own words. */
    fun line(reason: Reason): String = when (reason) {
        Reason.NOT_A_REEL -> "هذا ليس رابط ريل"
        Reason.NETWORK -> "تعذّر الوصول إلى الرابط"
        Reason.NO_VIDEO -> "لم نجد فيديو في هذا الرابط"
        Reason.REFUSED -> "رفض الخادم تشغيل هذا الفيديو"
    }
}
