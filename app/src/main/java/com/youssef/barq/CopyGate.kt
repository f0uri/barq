package com.youssef.barq

/**
 * The rules that decide whether the accessibility service is allowed to act.
 *
 * The service can see clicks across the whole phone, so it is kept on a short leash: it only acts
 * while the floating icon is armed, only for Facebook, only on a copy item, and only when what was
 * copied is a real Facebook reel link. Everything else is ignored, silently.
 */
object CopyGate {

    /** The only package whose copy item may trigger anything. */
    const val FACEBOOK_PACKAGE = "com.facebook.katana"

    private val COPY_WORDS = listOf("نسخ الرابط", "نسخ", "copy link", "copy")

    /** The label of the node that was pressed. Nothing else is read from the screen. */
    fun isCopyLabel(label: String?): Boolean {
        if (label.isNullOrBlank()) return false
        val lower = label.lowercase()
        return COPY_WORDS.any { lower.contains(it) }
    }

    /**
     * Armed and Facebook. The label is not matched here on purpose: a click anywhere in Facebook
     * is the trigger, and what decides is the clipboard itself, checked afterwards. Matching text
     * meant guessing at Facebook's wording, and it guessed wrong on his phone.
     */
    fun shouldAct(packageName: String?, armed: Boolean): Boolean =
        armed && packageName == FACEBOOK_PACKAGE

    /**
     * The clipboard has to hold a Facebook link, and the test is the one the paste path already
     * uses: [Links.kind]. It used to be a second, narrower list of path shapes, and the shapes it
     * did not know - an fb.watch short link, a /share/r/ code, the two forms a share from the
     * Facebook app most often produces - were dropped here while the very same link pasted by
     * hand played fine. One rule, computed in one place: what can be pasted can be copied.
     *
     * A copied phone number, a message, a shop link, a profile: [Links.kind] says UNKNOWN and
     * nothing opens.
     */
    fun isReelLink(text: String?): Boolean {
        val address = Links.extract(text.orEmpty()) ?: return false
        return Links.kind(address) == LinkKind.FACEBOOK
    }

    /** A scroll only closes something that is open. */
    fun scrollCloses(armed: Boolean, layerOpen: Boolean): Boolean = armed && layerOpen
}
