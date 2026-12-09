package com.lastwave.app.data.genre

import android.util.Log
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GenreResolver"
private const val CACHE_MAX = 300

/**
 * Faithful port of _resolveTrackGenre(): track.getInfo's top 2 tags
 * (excluding "seen live") joined with ", " -> iTunes primaryGenreName
 * fallback (rejecting the generic "Music" bucket). Session-scoped LRU
 * cache, 300 entries — used by every screen's track context menu to show
 * the "Genre: ..." row and gate the "Explore This Genre" action.
 */
@Singleton
class GenreResolver @Inject constructor(
    private val api: LastFmApiService,
    private val sessionPreferences: SessionPreferences,
    private val iTunesSearchClient: ITunesSearchClient,
    private val extraScrobblerPreferences: ExtraScrobblerPreferences,
    private val listenBrainzClient: ListenBrainzClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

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

        var result = ""

        // Step 1: iTunes primaryGenreName (always the primary source)
        val song = runCatching {
            // Only a result that names this song and artist; an unrelated top hit must not supply the genre.
            iTunesSearchClient.searchBestMatch(name, artist)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val genre = song?.primaryGenreName
        if (!genre.isNullOrBlank() && genre != "Music") {
            result = genre
        }

        // Step 2: ListenBrainz / MusicBrainz tags, only when iTunes has no genre
        if (result.isEmpty()) {
            val tags = runCatching {
                val account = extraScrobblerPreferences.current(ExtraService.LISTENBRAINZ)
                listenBrainzClient.artistTags(artist, account, trackName = name)
            }.getOrDefault(emptyList())
            if (tags.isNotEmpty()) {
                result = tags.take(2).joinToString(", ")
            }
        }

        // Step 3: Last.fm track.getInfo -> toptags, last resort
        if (result.isEmpty()) try {
            val session = sessionPreferences.awaitLoadedSession()
            if (session.apiKey.isNotBlank()) {
                val response = api.get(
                    mapOf(
                        "method" to "track.getInfo",
                        "track" to name,
                        "artist" to artist,
                        "autocorrect" to "1",
                        "api_key" to session.apiKey,
                        "format" to "json",
                    ),
                )
                val body = response.body()?.string()
                if (response.isSuccessful && !body.isNullOrBlank()) {
                    val parsed = json.parseToJsonElement(body).jsonObject
                    val tagsEl = parsed["track"]?.jsonObject?.get("toptags")?.jsonObject?.get("tag")
                    val names = com.lastwave.app.data.generate.GenerateJson.asObjectList(tagsEl)
                        .mapNotNull { (it["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        .filter { it.lowercase() != "seen live" }
                        .take(2)
                    if (names.isNotEmpty()) result = names.joinToString(", ")
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "track.getInfo toptags miss for $name / $artist", e)
        }

        synchronized(lock) { cache[key] = result }
        return result
    }
}
