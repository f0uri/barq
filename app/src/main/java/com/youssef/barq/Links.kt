package com.youssef.barq

/** What kind of link he pasted. */
enum class LinkKind { FACEBOOK, INSTAGRAM, UNKNOWN }

/**
 * The link, as a phone hands it over.
 *
 * A share from Facebook or Instagram is rarely a bare address: it arrives with words around it,
 * a trailing full stop, or a tracking tail. Everything here reads the first address inside the
 * text and nothing else, so what the field holds and what the app fetches are the same thing.
 */
object Links {

    private val ADDRESS = Regex("""https?://[^\s<>"']+""")

    private val FACEBOOK_ID = listOf(
        Regex("""facebook\.com/reels?/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/[^/\s]+/videos/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/videos/(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/watch/?\?v=(\d{8,})""", RegexOption.IGNORE_CASE),
        Regex("""[?&]v=(\d{8,})""")
    )

    private val INSTAGRAM_ID =
        Regex("""instagram\.com/(?:reels?|p|tv)/([A-Za-z0-9_-]{5,})""", RegexOption.IGNORE_CASE)

    /** The first address in what he pasted, without the punctuation a sentence puts after it. */
    fun extract(text: String): String? {
        val match = ADDRESS.find(text.trim()) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '}', '»', '…', '"', '\'', '،')
    }

    fun kind(link: String): LinkKind {
        val address = extract(link)?.lowercase() ?: return LinkKind.UNKNOWN
        return when {
            address.contains("instagram.com") && isReelShape(address) -> LinkKind.INSTAGRAM
            address.contains("facebook.com") || address.contains("fb.watch") ||
                address.contains("fb.me") -> if (isReelShape(address)) LinkKind.FACEBOOK else LinkKind.UNKNOWN
            else -> LinkKind.UNKNOWN
        }
    }

    /** A reel, not a profile or a photo. */
    fun isReel(link: String): Boolean = kind(link) != LinkKind.UNKNOWN

    private fun isReelShape(address: String): Boolean =
        address.contains("/reel/") || address.contains("/reels/") || address.contains("/share/r/") ||
            address.contains("fb.watch/") || address.contains("/p/") || address.contains("/tv/")

    /**
     * The id the address carries: a numeric id on Facebook, a shortcode on Instagram.
     *
     * It is the cache key as well as the identity, so a link with a tracking tail and the same
     * link without one are the same reel.
     */
    fun id(link: String): String? {
        val address = extract(link) ?: return null
        if (address.contains("instagram.com", ignoreCase = true)) {
            return INSTAGRAM_ID.find(address)?.groupValues?.get(1)
        }
        for (pattern in FACEBOOK_ID) {
            pattern.find(address)?.let { return it.groupValues[1] }
        }
        return null
    }
}
