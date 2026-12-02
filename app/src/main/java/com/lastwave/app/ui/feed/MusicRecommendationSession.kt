package com.lastwave.app.ui.feed

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Keeps discovery moving when Home contains playlists rather than song rows. */
internal class MusicRecommendationSession(
    private val api: InnerTubeMusicApi,
    private val chip: HomeChip,
    private val previouslyShown: Set<String>,
) {
    private var firstPage = true
    var requestCount = 0
        private set
    private var exhausted = false
    private var homeContinuation: String? = null
    private val playlists = ArrayDeque<String>()
    private val seeds = ArrayDeque<String>()
    private val queuedPlaylists = mutableSetOf<String>()
    private val queuedSeeds = mutableSetOf<String>()
    private val requestedTokens = mutableSetOf<String>()
    private val songKeys = mutableSetOf<String>()
    private val videoIds = mutableSetOf<String>()

    private val continuation: String?
        get() = if (!exhausted && (homeContinuation != null || playlists.isNotEmpty() || seeds.isNotEmpty())) {
            "lastwave:music:$requestCount"
        } else null

    suspend fun next(
        heardKeys: Set<String>,
        heardVideoIds: Set<String>,
        excludedKeys: Set<String>,
    ): HomePage {
        if (exhausted) return HomePage()
        val tracks = mutableListOf<YouTubeMusicTrack>()
        fun accept(track: YouTubeMusicTrack) {
            if (track.videoId.isBlank()) return
            if (seeds.size < 48 && queuedSeeds.add(track.videoId)) seeds.addLast(track.videoId)
            val key = GeneratedTrack(track.title, track.artist).key
            if (key in heardKeys || track.videoId in heardVideoIds || key in excludedKeys ||
                key in previouslyShown || key in songKeys || track.videoId in videoIds
            ) return
            songKeys += key
            videoIds += track.videoId
            tracks += track
        }
        fun acceptPage(page: HomePage) {
            homeContinuation = page.continuationToken?.takeUnless { it in requestedTokens }
            page.shelves.flatMap { it.items }.forEach { item ->
                when (item) {
                    is HomeShelfItem.Track -> accept(item.track)
                    is HomeShelfItem.Playlist -> {
                        if (item.playlist.id.isNotBlank() && queuedPlaylists.add(item.playlist.id)) {
                            playlists.addLast(item.playlist.id)
                        }
                        item.previewSongs.forEach(::accept)
                    }
                    else -> Unit
                }
            }
        }

        // Skip empty/fully-heard pages automatically, with bounded work per batch.
        repeat(6) {
            currentCoroutineContext().ensureActive()
            requestCount++
            when {
                firstPage -> {
                    firstPage = false
                    acceptPage(if (!chip.params.isNullOrBlank() || !chip.browseId.isNullOrBlank()) {
                        api.fetchHomeChip(chip)
                    } else api.fetchHomePage())
                }
                playlists.isNotEmpty() -> {
                    val id = playlists.removeFirst()
                    val songs = try {
                        api.fetchPlaylist(id, maxTracks = 80)?.tracks.orEmpty()
                    } catch (_: Exception) {
                        currentCoroutineContext().ensureActive()
                        emptyList()
                    }
                    songs.forEach(::accept)
                }
                homeContinuation != null -> {
                    val token = homeContinuation!!
                    requestedTokens += token
                    homeContinuation = null
                    acceptPage(api.fetchHomeContinuation(token))
                }
                seeds.isNotEmpty() -> {
                    val seed = seeds.removeFirst()
                    val songs = try {
                        api.fetchRelatedSongs(seed, limit = 40)
                    } catch (_: Exception) {
                        currentCoroutineContext().ensureActive()
                        emptyList()
                    }
                    songs.forEach(::accept)
                }
                else -> return HomePage()
            }
            if (tracks.isNotEmpty()) {
                return HomePage(
                    shelves = listOf(HomeShelf("Music", items = tracks.map { HomeShelfItem.Track(it) })),
                    continuationToken = continuation,
                )
            }
        }
        exhausted = true
        return HomePage()
    }
}
