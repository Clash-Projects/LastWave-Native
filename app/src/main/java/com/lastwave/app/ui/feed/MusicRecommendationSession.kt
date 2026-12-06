package com.lastwave.app.ui.feed

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.TextMatch
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.util.cleanScrobbleMetadata
import com.lastwave.app.util.normalizedDiscoveryKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap

private val FAMILIARITY_SHELF_KEYWORDS = listOf(
    "listen again",
    "forgotten favorite",
    "from your library",
    "replay",
    "my supermix",
    "your mix",
    "mixed for you",
    "favorites",
)

private const val MAX_TRACKS_PER_ARTIST_IN_SESSION = 2

/** Keeps discovery moving when Home contains playlists rather than song rows. */
internal class MusicRecommendationSession(
    private val api: InnerTubeMusicApi,
    private val chip: HomeChip,
    private val previouslyShown: Set<String>,
    private val batchSize: Int = 12,
    personalSeeds: List<String> = emptyList(),
    private val initialHomePage: (suspend () -> HomePage)? = null,
) {
    private var firstPage = true
    var requestCount = 0
        private set
    @Volatile
    private var initialPageProvider: (suspend () -> HomePage)? = initialHomePage

    fun setInitialHomePage(provider: suspend () -> HomePage) {
        initialPageProvider = provider
    }
    private var exhausted = false
    private var homeContinuation: String? = null
    private val playlists = ArrayDeque<String>()
    private val seeds = ArrayDeque<String>()
    private val queuedPlaylists = mutableSetOf<String>()
    private val queuedSeeds = mutableSetOf<String>()
    private val requestedTokens = mutableSetOf<String>()
    private val songKeys = mutableSetOf<String>()
    private val videoIds = mutableSetOf<String>()
    private val artistCounts = mutableMapOf<String, Int>()
    private val metadataGate = Semaphore(24)
    private val verifiedMetadata = ConcurrentHashMap<String, Boolean>()
    private val candidates = ArrayDeque<Pair<YouTubeMusicTrack, Boolean>>()

    init {
        enqueueSeeds(personalSeeds)
    }

    fun enqueueSeeds(seedIds: Collection<String>) {
        seedIds.forEach { id ->
            if (id.isNotBlank() && seeds.size < 48 && queuedSeeds.add(id)) {
                seeds.addLast(id)
            }
        }
    }

    private suspend fun hasMatchingMetadata(track: YouTubeMusicTrack): Boolean {
        val (title, artist) = cleanScrobbleMetadata(track.title, track.artist)
        val identity = "${track.videoId}|$title|$artist"
        verifiedMetadata[identity]?.let { return it }
        if (title.isBlank() || artist.isBlank() || artist.equals("Unknown Artist", true) ||
            artist.equals("Various Artists", true) || title.equals("Unknown", true)
        ) return false
        val match = try {
            withTimeoutOrNull(2_200L) {
                metadataGate.withPermit {
                    api.findBestMatchOrNull(
                        title,
                        artist,
                        prefetchStreams = false,
                        expectedDurationMs = track.durationSeconds?.toLong()?.times(1_000L),
                    )
                }
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
        val valid = match != null && metadataAgrees(track, match)
        verifiedMetadata[identity] = valid
        return valid
    }

    private val continuation: String?
        get() = if (!exhausted && (candidates.isNotEmpty() || homeContinuation != null || playlists.isNotEmpty() || seeds.isNotEmpty())) {
            "lastwave:music:$requestCount"
        } else null

    suspend fun next(
        heardKeys: Set<String>,
        heardVideoIds: Set<String>,
        excludedKeys: Set<String>,
    ): HomePage {
        if (exhausted) return HomePage()
        val tracks = mutableListOf<YouTubeMusicTrack>()
        fun queueSeed(videoId: String) {
            if (videoId.isNotBlank() && seeds.size < 48 && queuedSeeds.add(videoId)) {
                seeds.addLast(videoId)
            }
        }
        fun accept(rawTrack: YouTubeMusicTrack, seedOnly: Boolean = false) {
            val (title, artist) = cleanScrobbleMetadata(rawTrack.title, rawTrack.artist)
            val track = rawTrack.copy(title = title, artist = artist)
            if (track.videoId.isBlank()) return
            queueSeed(track.videoId)
            if (seedOnly) return
            val key = GeneratedTrack(track.title, track.artist).key
            val normKey = normalizedDiscoveryKey(track.title, track.artist)
            if (key in heardKeys || normKey in heardKeys || track.videoId in heardVideoIds ||
                key in excludedKeys || normKey in excludedKeys ||
                key in previouslyShown || normKey in previouslyShown ||
                key in songKeys || normKey in songKeys || track.videoId in videoIds
            ) return
            val (_, cleanedArtist) = cleanScrobbleMetadata(track.title, track.artist)
            val primaryArtist = ArtistHelper.primaryArtist(cleanedArtist)
                .ifBlank { cleanedArtist }
                .trim()
                .lowercase()
            if (primaryArtist.isNotEmpty() && (artistCounts[primaryArtist] ?: 0) >= MAX_TRACKS_PER_ARTIST_IN_SESSION) return
            if (primaryArtist.isNotEmpty()) artistCounts[primaryArtist] = (artistCounts[primaryArtist] ?: 0) + 1
            songKeys += key
            songKeys += normKey
            videoIds += track.videoId
            tracks += track
        }
        fun acceptPage(page: HomePage) {
            homeContinuation = page.continuationToken?.takeUnless { it in requestedTokens }
            val perShelf = page.shelves.map { shelf ->
                val titleLower = shelf.title.trim().lowercase()
                val isFamiliarityShelf = FAMILIARITY_SHELF_KEYWORDS.any { titleLower.contains(it) }
                val tracksForShelf = mutableListOf<Pair<YouTubeMusicTrack, Boolean>>()
                shelf.items.forEach { item ->
                    when (item) {
                        is HomeShelfItem.Track -> tracksForShelf += item.track to isFamiliarityShelf
                        is HomeShelfItem.Playlist -> {
                            if (!isFamiliarityShelf && item.playlist.id.isNotBlank() && queuedPlaylists.add(item.playlist.id)) {
                                playlists.addLast(item.playlist.id)
                            }
                            item.previewSongs.forEach { tracksForShelf += it to isFamiliarityShelf }
                        }
                        else -> Unit
                    }
                }
                tracksForShelf
            }
            // Interleave round-robin across shelves so every batch blends diverse moods and charts
            // rather than emptying one shelf before reaching the next.
            val maxItems = perShelf.maxOfOrNull { it.size } ?: 0
            for (index in 0 until maxItems) {
                for (shelfItems in perShelf) {
                    if (index < shelfItems.size) {
                        candidates += shelfItems[index]
                    }
                }
            }
        }

        // Skip empty/fully-heard pages automatically, with bounded work per batch.
        val targetBatchSize = batchSize.coerceAtLeast(1)
        val maxChecks = maxOf(36, targetBatchSize * 3)
        repeat(6) {
            currentCoroutineContext().ensureActive()
            requestCount++
            when {
                candidates.isNotEmpty() -> Unit
                firstPage -> {
                    firstPage = false
                    val preloaded = initialPageProvider?.also { initialPageProvider = null }?.invoke()
                    acceptPage(
                        preloaded ?: if (!chip.params.isNullOrBlank() || !chip.browseId.isNullOrBlank()) {
                            api.fetchHomeChip(chip)
                        } else api.fetchHomePage(),
                    )
                }
                playlists.isNotEmpty() -> {
                    val playlistBatch = buildList {
                        while (playlists.isNotEmpty() && size < 2) add(playlists.removeFirst())
                    }
                    val expanded = coroutineScope {
                        playlistBatch.map { id ->
                            async {
                                try {
                                    api.fetchPlaylist(id, maxTracks = 80)?.tracks.orEmpty()
                                } catch (_: Exception) {
                                    currentCoroutineContext().ensureActive()
                                    emptyList()
                                }
                            }
                        }.awaitAll()
                    }
                    val maxSongs = expanded.maxOfOrNull { it.size } ?: 0
                    for (idx in 0 until maxSongs) {
                        for (list in expanded) {
                            if (idx < list.size) candidates += list[idx] to false
                        }
                    }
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
                    songs.forEach { candidates += it to false }
                }
                else -> return HomePage()
            }
            var checkedCount = 0
            while (candidates.isNotEmpty() && tracks.size < targetBatchSize && checkedCount < maxChecks) {
                val batch = mutableListOf<YouTubeMusicTrack>()
                val remaining = targetBatchSize - tracks.size
                val chunkCap = minOf(24, remaining)
                while (candidates.isNotEmpty() && batch.size < chunkCap) {
                    val (rawTrack, seedOnly) = candidates.removeFirst()
                    if (seedOnly) {
                        queueSeed(rawTrack.videoId)
                        continue
                    }
                    val (title, artist) = cleanScrobbleMetadata(rawTrack.title, rawTrack.artist)
                    val key = GeneratedTrack(title, artist).key
                    val normalized = normalizedDiscoveryKey(title, artist)
                    val primary = ArtistHelper.primaryArtist(artist).ifBlank { artist }.trim().lowercase()
                    if (rawTrack.videoId.isBlank() || key in heardKeys || normalized in heardKeys ||
                        rawTrack.videoId in heardVideoIds || key in excludedKeys || normalized in excludedKeys ||
                        key in previouslyShown || normalized in previouslyShown || key in songKeys || normalized in songKeys ||
                        rawTrack.videoId in videoIds || (artistCounts[primary] ?: 0) >= MAX_TRACKS_PER_ARTIST_IN_SESSION
                    ) {
                        queueSeed(rawTrack.videoId)
                        continue
                    }
                    if (batch.none { it.videoId == rawTrack.videoId }) batch += rawTrack
                }
                checkedCount += batch.size
                val checked = coroutineScope {
                    batch.map { track -> async { track to hasMatchingMetadata(track) } }.awaitAll()
                }
                checked.filter { it.second }.forEach { (track, _) -> accept(track) }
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

/** Search ranking alone can prefer a popular upload with unrelated metadata. */
internal fun metadataAgrees(track: YouTubeMusicTrack, catalog: YouTubeMusicTrack): Boolean {
    val (title, artist) = cleanScrobbleMetadata(track.title, track.artist)
    val (catalogTitle, catalogArtist) = cleanScrobbleMetadata(catalog.title, catalog.artist)
    val primary = ArtistHelper.primaryArtist(artist).ifBlank { artist }
    val catalogPrimary = ArtistHelper.primaryArtist(catalogArtist).ifBlank { catalogArtist }
    return TextMatch.normalize(TextMatch.baseTitle(title)).isNotBlank() &&
        TextMatch.normalize(TextMatch.baseTitle(title)) == TextMatch.normalize(TextMatch.baseTitle(catalogTitle)) &&
        TextMatch.normalize(primary).isNotBlank() && TextMatch.normalize(primary) == TextMatch.normalize(catalogPrimary) &&
        TextMatch.isSameTake(title, catalogTitle, artist, catalogArtist) &&
        !TextMatch.isSevereDurationMismatch(track.durationSeconds?.toLong()?.times(1_000L), catalog.durationSeconds)
}
