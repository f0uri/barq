package com.youssef.barq

import java.net.URI

/** The addresses one page carries, before any of them has been tried. */
data class Found(
    val sd: String = "",
    val hd: String = "",
    val hls: String = "",
    val dash: String = ""
) {
    val empty: Boolean get() = sd.isBlank() && hd.isBlank() && hls.isBlank() && dash.isBlank()

    /** What to try, best first: the standard address is what starts playing soonest. */
    fun addresses(): List<String> = listOf(sd, hd, hls, dash).filter { it.isNotBlank() }.distinct()
}

/**
 * Reading the addresses out of a page.
 *
 * The page is JSON inside HTML, so every address arrives escaped: \u0025 for a percent sign, \/
 * for a slash. Nothing here trusts the order of the keys: the page carries different keys for a
 * reel, a video and a live post, so all of them are looked for, and the dash manifest is read for
 * its own BaseURL when no plain address is there. The last pass is deliberately blunt - any http
 * string that ends in a media extension or sits on Facebook's CDN - because a page that hides its
 * keys still cannot hide the address it is about to fetch.
 */
object Extract {

    private val SD_KEYS = listOf(
        "browser_native_sd_url",
        "playable_url_sd",
        "playable_url",
        "sd_src_no_ratelimit",
        "sd_src"
    )

    private val HD_KEYS = listOf(
        "browser_native_hd_url",
        "playable_url_quality_hd",
        "hd_src_no_ratelimit",
        "hd_src"
    )

    private val HLS_KEYS = listOf(
        "hls_playlist_url",
        "video_hls_playlist_url",
        "playlist_url",
        "manifest_url"
    )

    /** \uXXXX first, then the two escapes JSON puts in front of a slash and a quote. */
    fun unescape(raw: String): String {
        var text = raw
        if (text.contains("\\u")) {
            text = UNICODE.replace(text) { match ->
                val code = match.groupValues[1].toIntOrNull(16)
                if (code == null) match.value else code.toChar().toString()
            }
        }
        return text
            .replace("\\/", "/")
            .replace("\\\"", "\"")
            .replace("&amp;", "&")
    }

    private val UNICODE = Regex("""\\u([0-9a-fA-F]{4})""")

    /** The value of one key, unescaped, or null. */
    fun value(html: String, key: String): String? {
        val pattern = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"([^\"]+)\"")
        val match = pattern.find(html) ?: return null
        return unescape(match.groupValues[1]).takeIf { it.isNotBlank() }
    }

    /** The BaseURL inside dash_manifest_xml_string, which is where a dash-only page keeps it. */
    fun dashBase(html: String): String? {
        val raw = value(html, "dash_manifest_xml_string") ?: return null
        val base = Regex("""<BaseURL[^>]*>([^<]+)</BaseURL>""").find(raw)?.groupValues?.get(1)
        return base?.trim()?.let { unescape(it) }?.takeIf { it.isNotBlank() }
    }

    /** Any address on the page that looks like media, in page order. */
    fun loose(html: String): List<String> {
        val found = LinkedHashSet<String>()
        for (match in LOOSE.findAll(html)) {
            val url = unescape(match.value)
            val lower = url.lowercase()
            val media = lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains(".mpd")
            val cdn = (lower.contains("fbcdn.net") || lower.contains("fbsbx.com")) &&
                (lower.contains("/o1/v/") || lower.contains("/v/"))
            if (media || cdn) found.add(url)
        }
        return found.toList()
    }

    private val LOOSE = Regex("""https?://[^\s"'<>\\]+""")

    /** Everything the page offers, in one record. */
    fun parse(html: String): Found {
        if (html.isBlank()) return Found()
        val page = unescape(html)
        val sd = SD_KEYS.firstNotNullOfOrNull { value(page, it) }.orEmpty()
        val hd = HD_KEYS.firstNotNullOfOrNull { value(page, it) }.orEmpty()
        val hls = HLS_KEYS.firstNotNullOfOrNull { value(page, it) }.orEmpty()
        val dash = dashBase(page).orEmpty()
        if (sd.isNotBlank() || hd.isNotBlank() || hls.isNotBlank() || dash.isNotBlank()) {
            return Found(sd = sd, hd = hd, hls = hls, dash = dash)
        }
        // Nothing under a known key: take the page at its word and look at every address in it.
        val loose = loose(page)
        val mp4 = loose.filter { it.lowercase().contains(".mp4") }
        val stream = loose.firstOrNull { it.lowercase().contains(".m3u8") }
            ?: loose.firstOrNull { it.lowercase().contains(".mpd") }
        return Found(
            sd = mp4.firstOrNull().orEmpty(),
            hd = mp4.getOrNull(1).orEmpty(),
            hls = stream.orEmpty()
        )
    }

    /**
     * The zero-rated twin of an address.
     *
     * Moroccan carriers zero-rate Facebook's media through a second hostname: the same object,
     * same path, same signature, with z-m- in front of the video host. It costs the same bytes
     * and no data, so it is tried first and the normal host is the fallback.
     */
    fun twin(url: String): String? {
        val host = runCatching { URI(url).host }.getOrNull() ?: return null
        if (host.startsWith("z-m-")) return null
        val prefixed = when {
            host.startsWith("video.") || host.startsWith("video-") -> "z-m-" + host
            host.startsWith("scontent.") -> return null
            else -> return null
        }
        return url.replaceFirst(host, prefixed)
    }
}
