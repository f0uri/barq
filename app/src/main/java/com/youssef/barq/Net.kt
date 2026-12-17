package com.youssef.barq

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The connections the app keeps for its whole run.
 *
 * One pool behind every client: the page fetch, the probe of the zero-rated twin, the media
 * request the player makes. The page and the video sit on different hosts, so a socket cannot
 * literally travel between them; what the pool buys is that every repeat request to the same
 * host - the retries, the twin, the first media range - reuses the socket and the TLS session
 * instead of paying DNS and a handshake again.
 */
object Http {

    val pool = ConnectionPool(8, 5, TimeUnit.MINUTES)

    /** The page: 6 s to connect, 9 s to read, 11 s for the whole call, and no retry inside it. */
    val page: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(pool)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .callTimeout(11, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Media, for the player: no call ceiling, because a reel is longer than a page. */
    val media: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(pool)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** One byte, to ask a host whether it answers at all. */
    val probe: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(pool)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .callTimeout(2, TimeUnit.SECONDS)
        .build()
}

/** The page, asked exactly once per attempt. */
object Fetcher {

    /** The page as text, or null when the request failed or answered nothing usable. */
    fun page(link: String): String? {
        val request = Request.Builder()
            .url(link)
            .header("User-Agent", Ua.FB)
            .header("Accept", Ua.ACCEPT)
            .header("Accept-Language", Ua.LANGUAGE)
            .build()
        return try {
            Http.page.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        } catch (error: Exception) {
            null
        }
    }

    /** True when the address answers with a byte of media. */
    fun answers(url: String, userAgent: String = Ua.FB): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-1")
            .header("User-Agent", userAgent)
            .header("Referer", Ua.REFERER)
            .build()
        return try {
            Http.probe.newCall(request).execute().use { response ->
                val code = response.code
                response.body?.close()
                code == 200 || code == 206
            }
        } catch (error: Exception) {
            false
        }
    }
}
