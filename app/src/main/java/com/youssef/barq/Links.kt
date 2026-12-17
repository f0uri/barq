package com.youssef.barq

/** What kind of link he pasted. */
enum class LinkKind { FACEBOOK, INSTAGRAM, UNKNOWN }

/**
 * The link, as a phone hands it over.
 *
 * A share from Facebook or Instagram is rarely a bare address: it arrives with words around it,
 * a trailing full stop, or a tracking tail. Everything here reads the first address inside the
 * text and nothing else, so what the field holds and what the app fetches are the same thing.
 *
 * One rule matters more than the rest: what [kind] accepts and what [id] can read are the same
 * set, computed from the same patterns. They used to be two separate lists, and the day a real
 * link arrived in a shape the parser knew and the matcher did not, the app called a working reel
 * "not a reel" and he had to edit the link by hand.
 */
object Links {

    private val ADDRESS = Regex("""https?://[^\s<>"']+""")

    /** A share link: /share/v/<code>/ or /share/r/<code>/, the code is not a number. */
    private val SHARE_ID =
        Regex("""facebook\.com/share/[vr]/([A-Za-z0-9_-]{4,})""", RegexOption.IGNORE_CASE)

    private val INSTAGRAM_ID =
        Regex("""instagram\.com/(?:reels?|p|tv)/([A-Za-z0-9_-]{5,})""", RegexOption.IGNORE_CASE)

    private val FACEBOOK_ID = listOf(
        Regex("""facebook\.com/reels?/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/[^/\s]+/videos/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/videos/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/watch/?\?v=(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""[?&]v=(\d{8,})""")
    )

    /** The first address in what he pasted, without the punctuation a sentence puts after it. */
    fun extract(text: String): String? {
        val match = ADDRESS.find(text.trim()) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '}', '»', '…', '"', '\'', '،')
    }

    private fun isFacebook(address: String): Boolean =
        address.contains("facebook.com", ignoreCase = true) ||
            address.contains("fb.watch", ignoreCase = true) ||
            address.contains("fb.me", ignoreCase = true)

    private fun isInstagram(address: String): Boolean =
        address.contains("instagram.com", ignoreCase = true)

    fun kind(link: String): LinkKind {
        val address = extract(link) ?: return LinkKind.UNKNOWN
        return when {
            isInstagram(address) -> if (INSTAGRAM_ID.containsMatchIn(address)) LinkKind.INSTAGRAM else LinkKind.UNKNOWN
            // fb.watch carries no id until it redirects, and the redirect is the point.
            address.contains("fb.watch", ignoreCase = true) -> LinkKind.FACEBOOK
            isFacebook(address) -> if (id(address) != null) LinkKind.FACEBOOK else LinkKind.UNKNOWN
            else -> LinkKind.UNKNOWN
        }
    }

    /** A reel, not a profile or a photo. */
    fun isReel(link: String): Boolean = kind(link) != LinkKind.UNKNOWN

    /**
     * The id the address carries: a numeric id on Facebook, a shortcode on Instagram, an opaque
     * code on a share link.
     *
     * It is the cache key as well as the identity, so a link with a tracking tail and the same
     * link without one are the same reel.
     */
    fun id(link: String): String? {
        val address = extract(link) ?: return null
        if (isInstagram(address)) return INSTAGRAM_ID.find(address)?.groupValues?.get(1)
        // A share link carries an opaque code, not a numeric id, and it is the only id it has
        // until the page redirects: it is the cache key, and the redirect does the rest.
        SHARE_ID.find(address)?.let { return it.groupValues[1] }
        for (pattern in FACEBOOK_ID) {
            pattern.find(address)?.let { return it.groupValues[1] }
        }
        return null
    }

    /**
     * The same share link with the path segment rewritten from v to r.
     *
     * A /share/v/ link and a /share/r/ link point at the same reel. He should never have to make
     * that edit by hand, so the app makes it once, and only after the link as given came back
     * with nothing.
     */
    fun shareRewrite(link: String): String? {
        val address = extract(link) ?: return null
        if (!address.contains("/share/v/", ignoreCase = true)) return null
        return address.replaceFirst(
            Regex("""(/share/)v/""", RegexOption.IGNORE_CASE),
            "$1r/"
        )
    }
}
