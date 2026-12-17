package com.youssef.barq

/**
 * A name for a link, and nothing else.
 *
 * There is no history, no archive and no list of what was played: برق is a field and a player.
 * This is only what the player calls the reel it is showing.
 */
object Recent {
    fun title(link: String): String = when (Links.kind(link)) {
        LinkKind.INSTAGRAM -> "ريل إنستغرام"
        LinkKind.FACEBOOK -> "ريل فيسبوك"
        LinkKind.UNKNOWN -> "رابط"
    }
}
