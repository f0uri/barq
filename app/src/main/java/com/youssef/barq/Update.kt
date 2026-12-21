package com.youssef.barq

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The update check, against this repository's own releases.
 *
 * Silent when the app opens: a check that announces itself on every launch is noise. A newer tag
 * turns the row green with an install action, and the install happens from inside the app because
 * there is no store in the middle.
 */
object Update {

    private const val LATEST = "https://api.github.com/repos/f0uri/barq/releases/latest"

    data class Info(val version: String, val apkUrl: String)

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** An APK is about 10 MB; ten minutes still allows a slow line and ends a trickle. */
    private val downloadClient: OkHttpClient = client.newBuilder()
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    fun latest(): Info? = try {
        val request = Request.Builder()
            .url(LATEST)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val root = json.parseToJsonElement(body).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.content.orEmpty().removePrefix("v")
            val apk = root["assets"]?.jsonArray
                ?.mapNotNull { it.jsonObject["browser_download_url"]?.jsonPrimitive?.content }
                ?.firstOrNull { it.endsWith(".apk") }
                .orEmpty()
            if (tag.isEmpty() || apk.isEmpty()) null else Info(tag, apk)
        }
    } catch (error: Exception) {
        null
    }

    /** Compared number by number, so 1.0.10 is newer than 1.0.9. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.', '-').mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        val b = current.split('.', '-').mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    fun download(context: Context, url: String, onProgress: (Int) -> Unit): File? = try {
        val request = Request.Builder().url(url).build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val total = body.contentLength()
            val file = File(context.cacheDir, "barq-update.apk")
            var written = 0L
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var lastPercent = -1
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val percent = ((written * 100) / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
            // A stream that stops before the length the server announced is a dropped line, not a
            // smaller APK. Handing it to the installer gets "app not installed" and nothing to act
            // on; null says the download failed and he can tap again. The partial file goes too.
            if (!complete(written, total)) {
                file.delete()
                return null
            }
            file
        }
    } catch (error: Exception) {
        null
    }

    /**
     * Whether this app may hand an APK to the system installer.
     *
     * Barq never installed itself, so the permission is off by default and the very first tap on
     * the update row used to end on a blocked screen with no way forward. minSdk is 26, so this
     * check needs no version guard.
     */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system screen that grants it, opened on this app's own row. */
    fun openInstallPermission(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + context.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * True when the bytes on disk are the whole file the server announced.
     *
     * A server that sends no length (-1) is taken at its word: there is nothing to compare against.
     */
    internal fun complete(written: Long, total: Long): Boolean = total <= 0 || written == total

    fun install(context: Context, file: File) {
        // The permission can be taken away between the download and this call.
        if (!canInstall(context)) {
            openInstallPermission(context)
            return
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
