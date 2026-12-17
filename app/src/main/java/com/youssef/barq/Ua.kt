package com.youssef.barq

/**
 * The client the page and the media are asked as.
 *
 * [FB] is Facebook's own in-app browser string, Arabic locale. A plain client gets a wall or an
 * empty shell; this one gets the page with the player's own addresses inside it, which is the
 * whole trick. The same string is used for the page, for the media request and for playback, so
 * all three look like one client to the server.
 */
object Ua {
    const val FB =
        "Mozilla/5.0 (Linux; Android 10; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/88.0.4324.93 Mobile Safari/537.36 " +
            "[FBAN/EMA;FBLC=ar_AR;FB_WAB/368.0.0.5.95]"

    const val DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/121.0.0.0 Safari/537.36"

    const val ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    const val LANGUAGE = "ar,fr;q=0.9,en;q=0.8"
    const val REFERER = "https://www.facebook.com/"
}
