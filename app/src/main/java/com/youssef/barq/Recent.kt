package com.youssef.barq

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What he played, kept on the phone.
 *
 * Eight entries at most, newest first, keyed by the reel id so playing the same reel twice moves
 * it up instead of adding a second row. Nothing here is an address: the addresses expire, the
 * links do not, so the list stores the link and resolves it again when it is tapped.
 */
@Serializable
data class RecentItem(
    val id: String,
    val link: String,
    val title: String,
    val at: Long
)

object Recent {

    private const val FILE = "recent"
    private const val KEY = "items"
    private const val LIMIT = 8

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun list(context: Context): List<RecentItem> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(RecentItem.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, item: RecentItem) {
        val current = list(context).filterNot { it.id == item.id }
        val next = (listOf(item) + current).take(LIMIT)
        save(context, next)
    }

    fun clear(context: Context) = save(context, emptyList())

    private fun save(context: Context, items: List<RecentItem>) {
        val raw = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(RecentItem.serializer()), items)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, raw).apply()
    }

    /** A title for the row: the reel's own id is not a title, so the app says what it is. */
    fun title(link: String): String = when (Links.kind(link)) {
        LinkKind.INSTAGRAM -> "ريل إنستغرام"
        LinkKind.FACEBOOK -> "ريل فيسبوك"
        LinkKind.UNKNOWN -> "رابط"
    }
}
