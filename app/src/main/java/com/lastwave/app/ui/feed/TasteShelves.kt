package com.lastwave.app.ui.feed

import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.TasteEngine
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** Feed shelves picked by what you actually listen to (see [TasteEngine]). */
@Singleton
class TasteShelves @Inject constructor(
    private val taste: TasteEngine,
    private val repository: JellyfinRepository,
) {
    val ready: Boolean get() = taste.ready

    private fun title(): String = when (LocalTime.now().hour) {
        in 5..10 -> "Your morning"
        in 11..16 -> "Your afternoon"
        in 17..21 -> "Your evening"
        else -> "Your late night"
    }

    /** Albums in the genres you play at this time of day. */
    suspend fun forNow(): FeedShelf? {
        val genres = taste.topGenresNow(4)
        if (genres.isEmpty()) return null
        val albums = repository.albumsByGenres(genres, 20)
        return albums.takeIf { it.size >= 3 }?.let { FeedShelf("time", title(), it, order = 10) }
    }

    /** One genre you haven't played much (or have stopped skipping), to try something new. */
    suspend fun somethingNew(): FeedShelf? {
        val genre = taste.explorationGenre() ?: return null
        val albums = repository.albumsByGenres(listOf(genre), 20)
        return albums.takeIf { it.size >= 3 }?.let { FeedShelf("try-new", "Try something new: $genre", it, order = 12) }
    }

    private val day = 86_400_000L

    private fun history(days: Int) = taste.plays(System.currentTimeMillis() - days * day, Long.MAX_VALUE)

    /** Your most played artists over the last month, as library artists. */
    private suspend fun recentArtists(limit: Int): List<JfItem> {
        val names = history(30).groupBy { PlayStats.mainArtist(it.artist) }.filterKeys { it.isNotBlank() }
            .mapValues { e -> e.value.sumOf { it.listenedMs } }.entries.sortedByDescending { it.value }.take(limit * 2).map { it.key }
        return names.mapNotNull { runCatching { repository.findArtist(it) }.getOrNull() }.take(limit)
    }

    /** "Your top artists this month". */
    suspend fun topArtists(): FeedShelf? {
        val artists = recentArtists(12)
        return artists.takeIf { it.size >= 3 }?.let { FeedShelf("top-artists", "Your top artists this month", it, artists = true, order = 11) }
    }

    /** Artists similar to the ones you've been playing, like the Last.fm "because" shelves but from your own history. */
    suspend fun becauseYouPlayed(): List<FeedShelf> {
        val out = ArrayList<FeedShelf>()
        for (artist in recentArtists(6).shuffled()) {
            if (out.size == 2) break
            val similar = runCatching { repository.similarArtists(artist.id) }.getOrNull().orEmpty()
            if (similar.size >= 3) out += FeedShelf("t-because-${artist.id}", "Because you've been playing ${artist.name}", similar, artists = true, order = 20 + out.size)
        }
        return out
    }

    /** Albums by artists you played a lot but haven't touched in over a month. */
    suspend fun rediscover(): FeedShelf? {
        val now = System.currentTimeMillis()
        val rows = history(365).groupBy { PlayStats.mainArtist(it.artist) }.filterKeys { it.isNotBlank() }
        val names = rows.filter { (_, r) -> r.size >= 3 && r.maxOf { it.ts } < now - 30 * day }
            .entries.sortedByDescending { e -> e.value.sumOf { it.listenedMs } }.take(10).map { it.key }.shuffled().take(4)
        val albums = names.mapNotNull { runCatching { repository.findArtist(it) }.getOrNull() }
            .flatMap { a -> runCatching { repository.artistAlbums(a.id).items }.getOrNull().orEmpty().take(3) }.distinctBy { it.id }
        return albums.takeIf { it.size >= 3 }?.let { FeedShelf("rediscover", "Rediscover", it.shuffled(), order = 14) }
    }
}
