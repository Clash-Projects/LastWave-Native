package com.lastwave.app.ui.feed

import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST
import com.lastwave.app.data.jellyfin.download.JellyDownloads
import com.lastwave.app.data.jellyfin.download.JfCollectionEntity
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.TasteEngine
import kotlinx.coroutines.flow.first
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/** Feed shelves built only from the phone: downloaded albums and playlists ordered by your own listening history. */
@Singleton
class OfflineShelves @Inject constructor(
    private val downloads: JellyDownloads,
    private val taste: TasteEngine,
) {
    private class Col(val e: JfCollectionEntity, val artists: Set<String>)

    private fun JfCollectionEntity.item() = JfItem(
        id = id, name = name, albumArtist = subtitle,
        type = if (type == COLLECTION_PLAYLIST) "Playlist" else "MusicAlbum",
    )

    suspend fun build(): List<FeedShelf> {
        val cols = downloads.collections.first()
        if (cols.isEmpty()) return emptyList()
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val plays = taste.plays(0L, Long.MAX_VALUE)
        fun who(raw: String) = PlayStats.mainArtist(raw).lowercase()
        val withArtists = cols.map { c ->
            Col(c, downloads.tracksOf(c.id).map { who(it.artist) }.filter { it.isNotBlank() }.toSet())
        }
        val out = ArrayList<FeedShelf>()
        fun add(key: String, title: String, list: List<Col>, order: Int, min: Int = 2) {
            val items = list.distinctBy { it.e.id }.take(14).map { it.e.item() }
            if (items.size >= min) out += FeedShelf("off-$key", title, items, order = order)
        }
        fun score(c: Col, ms: Map<String, Long>) = c.artists.sumOf { ms[it] ?: 0L }

        val recent = plays.filter { it.ts > now - 30 * day }.groupBy { who(it.artist) }.mapValues { e -> e.value.sumOf { it.listenedMs } }
        add("top", "Your top picks, downloaded", withArtists.filter { score(it, recent) > 0 }.sortedByDescending { score(it, recent) }, 11)

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val cal = Calendar.getInstance()
        val nowMs = plays.filter {
            cal.timeInMillis = it.ts
            val d = Math.abs(cal.get(Calendar.HOUR_OF_DAY) - hour)
            minOf(d, 24 - d) <= 3
        }.groupBy { who(it.artist) }.mapValues { e -> e.value.sumOf { it.listenedMs } }
        val label = when (hour) { in 5..10 -> "Your morning"; in 11..16 -> "Your afternoon"; in 17..21 -> "Your evening"; else -> "Your late night" }
        add("now", label, withArtists.filter { score(it, nowMs) > 0 }.sortedByDescending { score(it, nowMs) }, 10)

        val byArtist = plays.groupBy { who(it.artist) }
        val lapsed = byArtist.filter { (k, r) -> k.isNotBlank() && r.size >= 3 && r.maxOf { it.ts } < now - 30 * day }.keys
        add("rediscover", "Rediscover", withArtists.filter { c -> c.artists.any { it in lapsed } }.shuffled(), 14)

        val heard = byArtist.keys
        add("new", "Downloaded, not played yet", withArtists.filter { c -> c.artists.none { it in heard } }.shuffled(), 12)

        add("recent", "Recently downloaded", withArtists, 30, min = 3)
        return out.sortedBy { it.order }
    }
}
