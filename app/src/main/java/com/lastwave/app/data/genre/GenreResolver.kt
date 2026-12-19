package com.lastwave.app.data.genre

import com.lastwave.app.data.network.ITunesSearchClient
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val CACHE_MAX = 300

/**
 * A song's genre from iTunes, or its artist's iTunes genre when the song isn't there.
 * Session-scoped LRU cache, 300 entries: used by every screen's track context
 * menu to show the "Genre: ..." row and gate the "Explore This Genre" action.
 */
@Singleton
class GenreResolver @Inject constructor(
    private val iTunesSearchClient: ITunesSearchClient,
) {
    // Simple LRU: LinkedHashMap with access order + manual eviction, guarded
    // by a lock since resolve() can be called concurrently from many rows.
    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > CACHE_MAX
    }
    private val lock = Any()

    /** Returns an already-cached genre string for ([name], [artist]) without performing network I/O. */
    fun peekCached(name: String, artist: String): String? {
        if (name.isBlank() || artist.isBlank()) return null
        val key = "$name|$artist".lowercase()
        return synchronized(lock) { cache[key]?.takeIf(String::isNotBlank) }
    }

    suspend fun resolve(name: String, artist: String): String {
        if (name.isBlank() || artist.isBlank()) return ""
        val key = "$name|$artist".lowercase()
        synchronized(lock) { cache[key]?.let { return it } }

        // Only a result that names this song and artist; an unrelated top hit must not supply the genre.
        val result = iTunesSearchClient.searchBestMatch(name, artist)?.primaryGenreName
            ?.takeIf { it.isNotBlank() && it != "Music" }
            ?: iTunesSearchClient.artistGenre(artist).orEmpty()

        synchronized(lock) { cache[key] = result }
        return result
    }
}
