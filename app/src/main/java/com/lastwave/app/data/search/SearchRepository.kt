package com.lastwave.app.data.search

import com.lastwave.app.data.artwork.awaitSuccessfulBodyOrNull
import androidx.compose.runtime.Immutable
import com.lastwave.app.data.generate.GenerateJson
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.searchTracks
import com.lastwave.app.data.repository.RelatedGraphRepository
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import com.lastwave.app.data.music.YOUTUBE_WEB_USER_AGENT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

enum class SearchTab { TRACKS, VIDEOS, LOCAL, PODCASTS, ARTISTS, ALBUMS, PLAYLISTS }

internal data class SearchPage(val results: List<SearchResultItem>, val continuation: String? = null)

@Immutable
data class SearchResultItem(
    val name: String,
    val artist: String? = null,
    val url: String = "",
    val listeners: String? = null,
    val artworkUrl: String? = null,
    val subtitle: String? = null,
    val videoId: String? = null,
    val entityId: String? = null,
    val durationMs: Long? = null,
    val showId: String? = null,
    val trackNumber: Int? = null,
    val isExplicit: Boolean = false,
    val isVideo: Boolean = false,
)

internal fun YouTubeMusicTrack.toSearchResult(isVideo: Boolean = false) = SearchResultItem(
    name = title,
    artist = artist,
    url = if (isVideo) "https://music.youtube.com/watch?v=$videoId" else "",
    artworkUrl = artworkUrl,
    subtitle = album,
    videoId = videoId,
    entityId = videoId,
    durationMs = durationSeconds?.takeIf { it > 0 }?.times(1_000L),
    isExplicit = isExplicit,
    isVideo = isVideo,
)

/**
 * Account-free YouTube Music search for songs, videos, artists, albums and playlists,
 * plus instant offline search across indexed device audio and offline playlists.
 */
@Singleton
class SearchRepository @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val relatedGraph: RelatedGraphRepository,
    private val http: OkHttpClient,
    private val playlistRepository: PlaylistRepository,
    private val localOfflineRepository: LocalOfflineRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val searchCache = object : LinkedHashMap<String, Pair<Long, List<SearchResultItem>>>(80, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<SearchResultItem>>>?): Boolean {
            return size > 80
        }
    }
    private val cacheLock = Any()

    suspend fun getSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val urls = listOf(
            "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=${URLEncoder.encode(trimmed, "UTF-8")}",
            "https://suggestqueries-clients6.youtube.com/complete/search?client=firefox&ds=yt&q=${URLEncoder.encode(trimmed, "UTF-8")}",
        )
        for (url in urls) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", YOUTUBE_WEB_USER_AGENT)
                .build()
            // Cancellable: each keystroke cancels the previous lookup, and a blocking
            // execute() kept that request running (and then tried the next endpoint).
            val body = http.newCall(request).awaitSuccessfulBodyOrNull() ?: continue
            val parsed = runCatching {
                ((json.parseToJsonElement(body) as? JsonArray)?.getOrNull(1) as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.content }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return@withContext parsed
        }
        emptyList()
    }

    suspend fun search(tab: SearchTab, query: String): List<SearchResultItem> = searchPage(tab, query).results

    internal suspend fun searchPage(tab: SearchTab, query: String, continuation: String? = null): SearchPage {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return SearchPage(emptyList())
        val cacheKey = "${tab.name}:${trimmed.lowercase()}"
        if (tab != SearchTab.LOCAL && tab != SearchTab.VIDEOS) {
            synchronized(cacheLock) {
                searchCache[cacheKey]
                    ?.takeIf { (savedAt, _) -> System.currentTimeMillis() - savedAt in 0..SEARCH_CACHE_TTL_MS }
                    ?.let { (_, cached) -> return SearchPage(cached) }
            }
        }

        val results = when (tab) {
            SearchTab.TRACKS -> innerTube.searchTracks(trimmed)
                .filter { it.videoId.isNotBlank() }
                .map { it.toSearchResult() }
            SearchTab.VIDEOS -> {
                // The list-only cache cannot restore a search continuation.
                val (tracks, next) = innerTube.searchVideoPage(trimmed, continuation)
                return SearchPage(
                    tracks.filter { it.videoId.isNotBlank() }.map { it.toSearchResult(isVideo = true) },
                    next,
                )
            }
            SearchTab.LOCAL -> searchLocal(trimmed)
            SearchTab.ARTISTS -> innerTube.searchArtists(trimmed).map { artist ->
                SearchResultItem(
                    name = artist.name,
                    artworkUrl = artist.artworkUrl,
                    subtitle = artist.subtitle,
                    entityId = artist.browseId,
                )
            }
            SearchTab.ALBUMS -> {
                val albums = innerTube.searchAlbums(trimmed)
                val finalAlbums = if (albums.isEmpty() && !trimmed.lowercase().contains("album")) {
                    innerTube.searchAlbums("$trimmed album")
                } else albums
                finalAlbums.map { album ->
                    SearchResultItem(
                        name = album.name,
                        artist = album.artist,
                        artworkUrl = album.artworkUrl,
                        subtitle = album.subtitle,
                        entityId = album.browseId,
                    )
                }
            }
            SearchTab.PLAYLISTS -> innerTube.searchPlaylists(trimmed).map { playlist ->
                SearchResultItem(
                    name = playlist.title,
                    artist = playlist.author,
                    artworkUrl = playlist.artworkUrl,
                    subtitle = playlist.author?.takeIf(String::isNotBlank) ?: "YouTube Music playlist",
                    entityId = playlist.id,
                )
            }
            SearchTab.PODCASTS -> innerTube.searchPodcasts(trimmed)
                .filter { it.videoId.isNotBlank() }
                .map { episode ->
                SearchResultItem(
                    name = episode.title,
                    artist = episode.showTitle ?: "Podcast",
                    artworkUrl = episode.artworkUrl,
                    subtitle = listOfNotNull(episode.showTitle, episode.publishedLabel)
                        .filter(String::isNotBlank)
                        .joinToString(" • ")
                        .ifBlank { "Podcast" },
                    videoId = episode.videoId,
                    entityId = episode.videoId,
                    durationMs = episode.durationMs,
                    showId = episode.showId,
                )
            }
        }.filter { it.name.isNotBlank() }

        if (tab != SearchTab.LOCAL && results.isNotEmpty()) {
            synchronized(cacheLock) {
                searchCache[cacheKey] = System.currentTimeMillis() to results
            }
        }
        return SearchPage(results)
    }

    private suspend fun searchLocal(query: String): List<SearchResultItem> {
        val localTracks = playlistRepository.getLocalSongs()?.tracks.orEmpty()
        val offlinePlaylists = localOfflineRepository.playlists.value
        val artByUrl = localTracks.associateBy({ it.url }, { it.artworkUrl })

        val matchingTracks = localTracks
            .filter { track ->
                track.name.contains(query, ignoreCase = true) ||
                    track.artist.contains(query, ignoreCase = true) ||
                    track.album.orEmpty().contains(query, ignoreCase = true) ||
                    track.albumArtist.orEmpty().contains(query, ignoreCase = true)
            }
            .sortedBy { track ->
                when {
                    track.name.startsWith(query, ignoreCase = true) -> 0
                    track.name.contains(query, ignoreCase = true) -> 1
                    track.artist.startsWith(query, ignoreCase = true) -> 2
                    else -> 3
                }
            }
            .take(60)
            .map { track ->
                val ext = LocalAudioFormats.extensionOf(track.url).uppercase().takeIf { it.isNotBlank() }
                SearchResultItem(
                    name = track.name,
                    artist = track.artist,
                    url = track.url,
                    artworkUrl = track.artworkUrl,
                    subtitle = listOfNotNull(track.album?.takeIf { it.isNotBlank() }, ext).joinToString(" • "),
                    entityId = track.url,
                    durationMs = track.durationMs,
                    trackNumber = track.trackNumber,
                )
            }

        val matchingPlaylists = offlinePlaylists
            .filter { pl -> pl.name.contains(query, ignoreCase = true) }
            .take(15)
            .map { pl ->
                val art = pl.trackUrls.firstNotNullOfOrNull { artByUrl[it] }
                SearchResultItem(
                    name = pl.name,
                    artist = "Offline playlist",
                    artworkUrl = art,
                    subtitle = "${pl.trackUrls.size} tracks",
                    entityId = "offline_playlist:${pl.id}",
                )
            }

        return matchingTracks + matchingPlaylists
    }

    suspend fun localTracksForOfflinePlaylist(playlistId: String): List<GeneratedTrack> {
        val pl = localOfflineRepository.playlists.value.firstOrNull { it.id == playlistId } ?: return emptyList()
        val tracksByUrl = playlistRepository.getLocalSongs()?.tracks.orEmpty().associateBy { it.url }
        return pl.trackUrls.mapNotNull { url -> tracksByUrl[url] }
    }

    /** Returns the native-playable tracks behind a YT Music artist/album result. */
    suspend fun songsFor(item: SearchResultItem): List<YouTubeMusicTrack> =
        item.entityId?.takeIf(String::isNotBlank)?.let { innerTube.browseSongs(it) }.orEmpty()

    /**
     * Builds playback continuation for a selected search result without
     * changing the visible search results. Similar tracks come from YouTube
     * Music's radio for the song (found by search when it has no video id).
     * Titles are deliberately unique so covers/remakes of the searched song
     * cannot fill the queue.
     */
    suspend fun similarSongsFor(item: SearchResultItem, limit: Int = 25): List<GeneratedTrack> =
        withContext(Dispatchers.IO) {
            val seedTitle = item.name.trim()
            val seedArtist = item.artist.orEmpty().trim()
            if (seedTitle.isBlank()) return@withContext emptyList()
            val videoId = item.videoId?.takeIf(String::isNotBlank) ?: runCatching {
                innerTube.searchSongs("$seedTitle $seedArtist".trim()).firstOrNull()?.videoId
            }.getOrNull()

            val related = if (!videoId.isNullOrBlank()) {
                try {
                    relatedGraph.relatedFor(videoId, limit = limit * 2, prefetchStreams = false, forceNetwork = true)
                } catch (_: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }

            val candidates = related.map { track ->
                GeneratedTrack(
                    name = track.title,
                    artist = track.artist,
                    artworkUrl = track.artworkUrl,
                    album = track.album,
                    url = "https://music.youtube.com/watch?v=${track.videoId}",
                    isExplicit = track.isExplicit,
                )
            }

            val seedTitleKey = queueTitleKey(seedTitle)
            val seedTitleLower = seedTitle.lowercase()
            val seenTitles = mutableSetOf(seedTitleKey)
            val artistCounts = mutableMapOf<String, Int>()

            candidates.filter { candidate ->
                val title = candidate.name.trim()
                val titleLower = title.lowercase()
                val titleKey = queueTitleKey(title)
                val artistKey = candidate.artist.trim().lowercase()
                val artistCount = artistCounts[artistKey] ?: 0

                val isDisallowed = titleLower.contains("mashup") || titleLower.contains("jukebox") ||
                    titleLower.contains("megamix") || titleLower.contains("all songs") ||
                    titleLower.contains("nonstop") || titleLower.contains("slowed") ||
                    titleLower.contains("compilation")
                val isSameSong = titleKey == seedTitleKey || titleLower == seedTitleLower

                val keep = !isDisallowed && !isSameSong &&
                    titleKey.isNotBlank() &&
                    candidate.artist.isNotBlank() &&
                    artistCount < 3 &&
                    seenTitles.add(titleKey)

                if (keep) artistCounts[artistKey] = artistCount + 1
                keep
            }.take(limit)
        }

    private fun queueTitleKey(title: String): String = title
        .lowercase()
        .replace(TITLE_VARIANT, " ")
        .replace(NON_TITLE_CHARACTER, "")

    private companion object {
        /** The process can live for days, and a song released meanwhile must still show up. */
        const val SEARCH_CACHE_TTL_MS = 10 * 60_000L

        // Compiled on first use: eager ICU regex compiles ran inside Hilt injection of the
        // playback service on the main thread, stalling low-end phones.
        val TITLE_VARIANT by lazy(LazyThreadSafetyMode.PUBLICATION) {
            Regex(
                """\s*[\[(][^)\]]*\b(?:official|video|audio|lyrics?|cover|karaoke|remaster(?:ed)?|live|version|edit|mix|slowed|reverb)[^)\]]*[])]""",
                RegexOption.IGNORE_CASE,
            )
        }
        val NON_TITLE_CHARACTER by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("[^\\p{L}\\p{N}]+") }
    }
}
