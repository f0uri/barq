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
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()
}

/** The page, asked exactly once per attempt. */
object Fetcher {

    /**
     * What a page request came back with.
     *
     * It used to be a nullable string, which made "the server said 403" and "the phone has no
     * network" the same answer - so the resolver asked a server that had already refused three
     * more times, and once more with the rewritten share link.
     */
    sealed interface Page {
        data class Body(val html: String) : Page

        /** 4xx: the server answered and refused. Asking again does not change its mind. */
        data class Denied(val code: Int) : Page

        data object Failed : Page
    }

    /** The page, or which kind of no it was. */
    fun page(link: String): Page {
        val request = Request.Builder()
            .url(link)
            .header("User-Agent", Ua.FB)
            .header("Accept", Ua.ACCEPT)
            .header("Accept-Language", Ua.LANGUAGE)
            .build()
        return try {
            Http.page.newCall(request).execute().use { response ->
                val code = response.code
                if (code in 400..499) {
                    response.body?.close()
                    return Page.Denied(code)
                }
                if (!response.isSuccessful) {
                    response.body?.close()
                    return Page.Failed
                }
                val body = response.body?.string()
                if (body.isNullOrBlank()) Page.Failed else Page.Body(body)
            }
        } catch (error: Exception) {
            Page.Failed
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
