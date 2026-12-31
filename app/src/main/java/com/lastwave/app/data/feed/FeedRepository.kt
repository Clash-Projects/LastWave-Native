package com.lastwave.app.data.feed

import androidx.compose.runtime.Immutable
import android.content.Context
import com.lastwave.app.data.artwork.ArtworkNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import com.lastwave.app.util.ArtistHelper
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.isLocalAudioPath
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.model.ArtistRef
import com.lastwave.app.data.model.ImageDto
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.model.RecentTrack
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.podcast.PodcastRepository
import com.lastwave.app.data.podcast.PodcastShelf
import com.lastwave.app.data.podcast.PodcastShow
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.playback.PureRadioQueue.normalizedSongKey
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
@kotlinx.serialization.Serializable
data class FeedQuickTile(
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val actionVideoId: String? = null,
    val playlistId: String? = null,
    val localPlaylistId: Long? = null,
    val isLiked: Boolean = false,
    val collection: String? = null,
)

@Immutable
@kotlinx.serialization.Serializable
data class FeedMix(val title: String, val seed: YouTubeMusicTrack)

@Immutable
@kotlinx.serialization.Serializable
data class FeedSectionData<T>(
    val title: String,
    val subtitle: String? = null,
    val items: List<T>,
)

@Immutable
@kotlinx.serialization.Serializable
data class FeedArtist(
    val name: String,
    val browseId: String? = null,
    val artworkUrl: String? = null,
)

@Immutable
@kotlinx.serialization.Serializable
data class FeedAlbum(
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val browseId: String? = null,
)

@Immutable
@kotlinx.serialization.Serializable
data class FeedSpotlight(
    val artistName: String,
    val artworkUrl: String? = null,
    val browseId: String? = null,
    val description: String? = null,
    val topTrackTitle: String? = null,
    /** Further spotlight artists for the pager; empty means a single card. */
    val more: List<FeedSpotlight> = emptyList(),
)

@Immutable
@kotlinx.serialization.Serializable
data class FeedData(
    val isYtConnected: Boolean = false,
    val ytAccountName: String? = null,
    val ytAccountScopeKey: String? = null,
    val ytHistoryError: String? = null,
    val ytLikedError: String? = null,
    val ytAuthExpired: Boolean = false,
    val userName: String? = null,
    val hasYtRecommendations: Boolean = false,
    val hasYtMixes: Boolean = false,
    val hasPersonalContent: Boolean = false,
    val nativeShelves: List<HomeShelf> = emptyList(),
    val homeChips: List<HomeChip> = emptyList(),
    val homeContinuationToken: String? = null,
    val ytSuggestedPlaylists: List<YouTubePlaylistSummary> = emptyList(),
    val spotlight: FeedSpotlight? = null,
    val quickTiles: List<FeedQuickTile> = emptyList(),
    val quickPicks: List<YouTubeMusicTrack> = emptyList(),
    val newReleases: List<YouTubePlaylistSummary> = emptyList(),
    val charts: List<YouTubeMusicTrack> = emptyList(),
    val mixes: List<FeedMix> = emptyList(),
    val jumpBackIn: List<RecentTrack> = emptyList(),
    val recentAlbums: List<FeedAlbum> = emptyList(),
    val topArtists: List<FeedArtist> = emptyList(),
    val heavyRotation: List<GeneratedTrack> = emptyList(),
    val ytLikedSongs: List<YouTubeMusicTrack> = emptyList(),
    val ytRecentSongs: List<YouTubeMusicTrack> = emptyList(),
    val becauseYouListenTo: FeedSectionData<YouTubeMusicTrack>? = null,
    val freshFinds: List<YouTubeMusicTrack> = emptyList(),
    val podcastShows: List<PodcastShow> = emptyList(),
    val podcastShelfTitle: String? = null,
    val lastUpdatedMillis: Long = 0L,
) {
    val hasContent: Boolean get() =
        nativeShelves.any { it.items.isNotEmpty() } ||
            quickTiles.isNotEmpty() || mixes.isNotEmpty() || topArtists.isNotEmpty() ||
            quickPicks.isNotEmpty() || jumpBackIn.isNotEmpty() || recentAlbums.isNotEmpty() ||
            heavyRotation.isNotEmpty() || ytLikedSongs.isNotEmpty() || ytRecentSongs.isNotEmpty() ||
            (becauseYouListenTo?.items?.isNotEmpty() == true) || freshFinds.isNotEmpty() ||
            spotlight != null || charts.isNotEmpty() || newReleases.isNotEmpty() ||
            podcastShows.isNotEmpty()
}

@Singleton
class FeedRepository @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val recommendationRepository: RecommendationRepository,
    private val homeRepository: HomeRepository,
    private val tasteProfileProvider: TasteProfileProvider,
    private val ytAuth: YtMusicAuthManager,
    private val playlistRepository: PlaylistRepository,
    private val podcastRepository: PodcastRepository,
    private val settingsPreferences: SettingsPreferences,
    @ApplicationContext context: Context,
    private val offlineLibrary: LocalOfflineRepository,
    private val songPlayStatsDao: SongPlayStatsDao,
) {
    internal fun quickDialLibrary(): Flow<QuickDialLibrary> = combine(
        playlistRepository.changes.onSubscription { emit(Unit) }.map {
            try {
                playlistRepository.getLikedSongs()?.tracks.orEmpty().take(QUICK_DIAL_LIMIT * 2) to
                    playlistRepository.getLocalSongs()?.tracks.orEmpty()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                emptyList<GeneratedTrack>() to emptyList<GeneratedTrack>()
            }
        },
        offlineLibrary.likedUrls,
    ) { (likes, local), likedUrls ->
        QuickDialLibrary(
            likes = likes,
            localByKey = local.associateBy { it.key },
            offlineLikes = local.asSequence()
                .filter { LocalOfflineRepository.normalizeUrl(it.url) in likedUrls }
                .take(QUICK_DIAL_LIMIT * 2)
                .toList(),
        )
    }

    @Volatile private var cached: Pair<String, FeedData>? = null
    private val artistEntityCache = ConcurrentHashMap<String, FeedArtist>()
    private val diskFile = File(context.filesDir, "home_feed.json")

    @kotlinx.serialization.Serializable
    private class DiskFeed(val account: String, val feed: FeedData, val cacheKey: String = "")

    // The disk key leaves out cookies: they must not be written to a file, and they rotate.
    private fun diskAccount(username: String?, connection: YtConnection) =
        "${username.orEmpty()}|${connection.accountScopeKey()}"

    fun getCachedFeed(): FeedData? =
        cached?.takeIf { it.second.ytAccountScopeKey == ytAuth.connection.value.accountScopeKey() }?.second

    fun cachedFeedTimestamp(): Long = diskFile.lastModified()

    fun clearAccountCache() {
        cached = null
        runCatching { diskFile.delete() }
    }

    /** Returns cached feed data matching the connected YouTube account/channel regardless of Last.fm username. */
    suspend fun getCachedFeedForYtAccount(connection: YtConnection): FeedData? {
        if (!connection.isConnected) return null
        val scopeKey = connection.accountScopeKey()
        cached?.takeIf { it.second.ytAccountScopeKey == scopeKey }?.second?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { diskJson.decodeFromString(DiskFeed.serializer(), diskFile.readText()) }.getOrNull()
                ?.takeIf { it.feed.ytAccountScopeKey == scopeKey && it.account.endsWith("|$scopeKey") }?.feed
        }
    }

    /** Shelves from the pages loaded while scrolling Home, by the playlist they open; [cached] has only the first page. */
    private val pagedShelves = ConcurrentHashMap<String, HomeShelf>()

    fun rememberPagedShelves(shelves: List<HomeShelf>) {
        shelves.forEach { shelf -> shelf.moreBrowseId?.let { pagedShelves[it.removePrefix("VL")] = shelf } }
    }

    /** The Home shelf whose "more" button opens [playlistId]. */
    fun shelfFor(playlistId: String): HomeShelf? =
        cached?.second?.nativeShelves?.firstOrNull { it.moreBrowseId?.removePrefix("VL") == playlistId }
            ?: pagedShelves[playlistId]

    /**
     * The in-memory feed, else the last one saved to disk. Without the disk copy every cold
     * start showed skeletons until the whole Home load finished (20-35 s on a weak connection).
     */
    suspend fun getCachedFeed(username: String?, connection: YtConnection): FeedData? {
        val settings = settingsPreferences.settings.first()
        val key = "${username.orEmpty()}|${connection.accountScopeKey()}|podcasts=${settings.podcastsEnabled}|rec=${settings.recommendationSource.id}"
        cached?.takeIf { it.first == key }?.second?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { diskJson.decodeFromString(DiskFeed.serializer(), diskFile.readText()) }.getOrNull()
                ?.takeIf { it.account == diskAccount(username, connection) && it.cacheKey == key }
                ?.feed?.also { cached = key to it }
        }
    }

    suspend fun loadFeed(
        username: String?,
        onUpdate: (FeedData) -> Unit = {},
    ): FeedData = withContext(Dispatchers.Default) {
        val connectionPre = ytAuth.awaitLoadedConnection()
        val settingsSnapshot = settingsPreferences.settings.first()
        val podcastsEnabled = settingsSnapshot.podcastsEnabled
        val accountScopeKey = connectionPre.accountScopeKey()
        val cacheKey = "${username.orEmpty()}|$accountScopeKey|podcasts=$podcastsEnabled|rec=${settingsSnapshot.recommendationSource.id}"
        val previous = cached?.takeIf { it.first == cacheKey }?.second
        val random = kotlin.random.Random(System.nanoTime())
        val connection = connectionPre
        val isYtConnected = connection.isConnected

        val newReleasesDef = async(Dispatchers.IO) { runCatching { innerTube.fetchNewReleases() }.getOrDefault(emptyList()) }
        val chartsDef = async(Dispatchers.IO) { runCatching { innerTube.fetchCharts() }.getOrDefault(emptyList()) }
        val homeMixesDef = async(Dispatchers.IO) { runCatching { innerTube.fetchHomeMixes() }.getOrDefault(emptyList()) }
        val homeSongsDef = async(Dispatchers.IO) {
            runCatching { innerTube.fetchHomeSongs() }.getOrDefault(emptyList())
        }
        val homePageDef = async(Dispatchers.IO) {
            runCatching { innerTube.fetchHomePage() }.getOrDefault(HomePage())
        }
        // Podcast shelf rides along with the rest of the feed. Loaded from
        // YouTube Music Podcasts chip page 1 ("Shows for you" shelf) with a random sample of ~10 shows.
        val podcastShelfDef = async(Dispatchers.IO) {
            if (!podcastsEnabled) return@async null
            runCatching {
                val homePage = homePageDef.await()
                val podcastChip = homePage.chips.firstOrNull { it.title.equals("Podcasts", ignoreCase = true) }
                    ?: HomeChip(title = "Podcasts", params = "ggMPOg1mZWVkX3BvZGNhc3Rz")
                val chipPage = innerTube.fetchHomeChip(podcastChip)
                val showsShelf = chipPage.shelves.firstOrNull { shelf ->
                    shelf.items.any { it is HomeShelfItem.PodcastShow }
                } ?: chipPage.shelves.firstOrNull()

                val rawShows = showsShelf?.items?.filterIsInstance<HomeShelfItem.PodcastShow>().orEmpty()
                if (rawShows.isEmpty()) null
                else {
                    val sampled = rawShows.shuffled(random).take(10).map { show ->
                        PodcastShow(
                            showId = show.browseId,
                            title = show.title,
                            publisher = show.author,
                            artworkUrl = show.artworkUrl,
                        )
                    }
                    val shelfTitle = showsShelf?.title?.takeIf { it.isNotBlank() } ?: "Popular shows"
                    PodcastShelf(
                        title = shelfTitle,
                        shows = sampled,
                    )
                }
            }.getOrNull()
        }

        // Home comes in short pages, and YTM's own picks are usually on the second one: the first
        // is "Listen again" and other songs heard before. Pages already in survive a slow one.
        val morePages = java.util.concurrent.CopyOnWriteArrayList<HomePage>()
        val morePagesDef = async(Dispatchers.IO) {
            var token = homePageDef.await().continuationToken
            repeat(EXTRA_HOME_PAGES) {
                val page = try {
                    innerTube.fetchHomeContinuation(token ?: return@async)
                } catch (_: Exception) {
                    ensureActive()
                    return@async
                }
                if (page.shelves.isEmpty()) return@async
                morePages += page
                token = page.continuationToken
            }
        }

        val ytTasteDef = async(Dispatchers.IO) {
            if (isYtConnected) {
                runCatching { innerTube.fetchTasteSignals(recentLimit = 40, likedLimit = 40, feedLimit = 60) }.getOrNull()
            } else null
        }

        val recentTracksDef = async(Dispatchers.IO) {
            if (!username.isNullOrBlank()) {
                runCatching {
                    homeRepository.fetchRecentTracks(page = 1, limit = 30, username = username).getOrNull()?.tracks.orEmpty()
                }.getOrDefault(emptyList())
            } else emptyList()
        }
        val tasteProfileDef = async(Dispatchers.IO) {
            runCatching { tasteProfileProvider.get() }.getOrNull()
        }
        val likedSongsIdDef = async(Dispatchers.IO) {
            runCatching { playlistRepository.ensureLikedSongs().id }.getOrNull()
        }
        val playStatsDef = async(Dispatchers.IO) {
            runCatching { songPlayStatsDao.getSummaries() }.getOrElse {
                currentCoroutineContext().ensureActive()
                emptyList()
            }
        }
        // Local-first fallback for guest/disconnected: liked songs + saved
        // playlist tracks from Room (on-device history proxy). Never throws.
        val localLibraryDef = async(Dispatchers.IO) {
            runCatching {
                val liked = playlistRepository.getLikedSongs()?.tracks.orEmpty()
                val saved = playlistRepository.getAll().flatMap { it.tracks }
                (liked + saved).filter { it.name.isNotBlank() && it.artist.isNotBlank() }
                    .distinctBy { it.key }
            }.getOrDefault(emptyList())
        }

        val homePage = homePageDef.await()
        if (homePage.shelves.any { it.items.isNotEmpty() }) {
            onUpdate((previous ?: FeedData()).copy(
                isYtConnected = isYtConnected,
                ytAccountName = connection.accountName.takeIf { isYtConnected },
                userName = username,
                nativeShelves = homePage.shelves,
                homeChips = homePage.chips.ifEmpty { previous?.homeChips.orEmpty() },
                homeContinuationToken = homePage.continuationToken ?: previous?.homeContinuationToken,
            ))
        }

        val releaseCandidates = newReleasesDef.await()
        val charts = chartsDef.await()
        val homePlaylists = homeMixesDef.await().filter {
            it.id.startsWith("PL") || it.id.startsWith("RD") || it.id.startsWith("OLAK") || it.id == "LM"
        }
        val homeSongs = homeSongsDef.await()
        val firstShelves = homePage.shelves.ifEmpty {
            runCatching { innerTube.fetchHomeShelves() }.getOrDefault(emptyList())
        }
        val homeChips = homePage.chips
        val recentTracks = recentTracksDef.await()
        val tasteProfile = tasteProfileDef.await()
        val ytTaste = ytTasteDef.await()
        val likedSongsId = likedSongsIdDef.await()
        val playStats = playStatsDef.await()

        val localLibrary = localLibraryDef.await()
        val localQuickPicks = localLibrary.map {
            YouTubeMusicTrack(it.youtubeVideoIdOrNull().orEmpty(), it.name, it.artist, it.album, it.artworkUrl, isExplicit = it.isExplicit)
        }

        // Connected: personal mixes + taste signals + related artists lead.
        // Guest/disconnected: local-first â€” liked + saved Room tracks plus
        // accountless public trending (homeSongs/charts). Account-only
        // shelves (ytLikedSongs) stay empty so the UI suppresses them.
        val ytLikedSongs = ytTaste?.likedTracks.orEmpty()
            .takeIf { isYtConnected } .orEmpty()
        val ytRecentSongs = ytTaste?.recentTracks.orEmpty()
            .takeIf { isYtConnected } .orEmpty()
        val affinity = tasteProfile?.artistAffinity.orEmpty()
        fun <T> diversify(
            items: List<T>,
            artistOf: (T) -> String,
            maxPerArtist: Int = 2,
        ): List<T> {
            val counts = mutableMapOf<String, Int>()
            val out = ArrayList<T>(items.size)
            val deferred = ArrayList<T>()
            for (item in items) {
                val key = ArtistHelper.splitArtists(artistOf(item)).firstOrNull()?.trim()?.lowercase()
                    ?: artistOf(item).trim().lowercase()
                if ((counts[key] ?: 0) < maxPerArtist) {
                    counts[key] = (counts[key] ?: 0) + 1
                    out.add(item)
                } else deferred.add(item)
            }
            // Second pass fills remaining slots so shelves never look short.
            for (item in deferred) {
                val key = ArtistHelper.splitArtists(artistOf(item)).firstOrNull()?.trim()?.lowercase()
                    ?: artistOf(item).trim().lowercase()
                if ((counts[key] ?: 0) < maxPerArtist + 1) {
                    counts[key] = (counts[key] ?: 0) + 1
                    out.add(item)
                }
            }
            return out
        }

        fun <T> blend(first: List<T>, second: List<T>): List<T> = buildList {
            repeat(maxOf(first.size, second.size)) { index ->
                first.getOrNull(index)?.let { add(it) }
                second.getOrNull(index)?.let { add(it) }
            }
        }

        // A song played once says little: counting it as a favourite kept it on Home for days.
        val regularTracks = tasteProfile?.topTracksRaw.orEmpty().filter { it.playcount != 1L }
        val regularPicks = regularTracks.map {
            YouTubeMusicTrack(it.youtubeVideoIdOrNull().orEmpty(), it.name, it.artist, it.album, it.artworkUrl, isExplicit = it.isExplicit)
        }

        val historyArtists = (ytLikedSongs + ytRecentSongs)
            .groupingBy { ArtistHelper.primaryArtist(it.artist).lowercase() }.eachCount()
        val returningSongs = ytRecentSongs.filter {
            historyArtists.getValue(ArtistHelper.primaryArtist(it.artist).lowercase()) > 1
        }
        // YTM's own likes and history lead; the device's plays stand in without an account.
        val discoverySeeds = (ytLikedSongs + returningSongs)
            .ifEmpty { ytRecentSongs }.ifEmpty { regularPicks + localQuickPicks }
            .filter { it.videoId.isNotBlank() }
            .shuffled(random)
            .distinctBy { ArtistHelper.primaryArtist(it.artist).lowercase() }
            .take(3)
        val discoveryDef = async(Dispatchers.IO) {
            discoverySeeds.map { seed ->
                async {
                    try {
                        recommendationRepository.relatedFor(
                            seedVideoId = seed.videoId,
                            title = seed.title,
                            artist = seed.artist,
                            limit = 30,
                            durationSeconds = seed.durationSeconds,
                            // This row is dropped when it takes over 3 seconds.
                            maxWaitMs = 2_000L,
                            totalWaitMs = 2_750L,
                        )
                    } catch (_: Exception) {
                        ensureActive()
                        emptyList()
                    }
                }
            }.awaitAll()
        }

        fun shelf(
            nativeShelves: List<HomeShelf>,
            continuation: String?,
            quickPicks: List<YouTubeMusicTrack>,
        ): FeedData = (previous ?: FeedData()).copy(
            isYtConnected = isYtConnected,
            ytAccountName = connection.accountName.takeIf { isYtConnected },
            userName = username,
            hasYtRecommendations = ytTaste?.feedTracks?.isNotEmpty() == true,
            hasPersonalContent = tasteProfile?.hasPersonalSignals == true || ytLikedSongs.isNotEmpty() || ytRecentSongs.isNotEmpty(),
            nativeShelves = nativeShelves.ifEmpty { previous?.nativeShelves.orEmpty() },
            homeChips = homeChips.ifEmpty { previous?.homeChips.orEmpty() },
            homeContinuationToken = continuation,
            quickPicks = quickPicks,
            ytLikedSongs = ytLikedSongs,
            ytRecentSongs = ytRecentSongs,
        )

        // First paint needs no network beyond the batch above. The related-songs round-trips and
        // the later Home pages are the slowest calls, and waiting on them left the feed blank.
        onUpdate(shelf(firstShelves, homePage.continuationToken, ytmQuickPicksShelf(firstShelves)?.tracks()
            ?: previous?.quickPicks.orEmpty()))

        // Discovery feeds Fresh Finds / Mixes below.
        val discoveryBatches = withTimeoutOrNull(3000L) { discoveryDef.await() } ?: run {
            discoveryDef.cancel()
            emptyList()
        }
        val discoveryResults = discoverySeeds.zip(
            if (discoveryBatches.size == discoverySeeds.size) discoveryBatches else List(discoverySeeds.size) { emptyList<YouTubeMusicTrack>() }
        )
        val discoveryTracks = discoveryBatches.flatten().distinctBy { it.videoId }

        withTimeoutOrNull(HOME_PAGES_WAIT_MS) { morePagesDef.await() } ?: morePagesDef.cancel()
        val laterPages = morePages.toList()
        val nativeShelves = (firstShelves + laterPages.flatMap { it.shelves })
            .distinctBy { it.title.trim().lowercase() to it.items.firstOrNull() }
        val homeContinuationToken = (laterPages.lastOrNull() ?: homePage).continuationToken

        // Quick Picks are YTM's, in YTM's order. Scoring them against play history put the
        // same known songs on top at every load.
        val familiarIds = (ytLikedSongs + ytRecentSongs + regularPicks).mapTo(mutableSetOf()) { it.videoId }
        val quickPicks = ytmQuickPicksShelf(nativeShelves)?.tracks().orEmpty()
            .ifEmpty { homeSongs.filter { it.videoId !in familiarIds } }
            .ifEmpty { charts }
            .ifEmpty { localQuickPicks }
            .distinctBy { normalizedSongKey(it.title, it.artist) }
            .take(QUICK_PICKS)

        onUpdate(shelf(nativeShelves, homeContinuationToken, quickPicks))

        val knownArtists = buildSet {
            addAll(affinity.keys)
            addAll((ytLikedSongs + ytRecentSongs).flatMap { ArtistHelper.splitArtists(it.artist) }.map { it.trim().lowercase() })
        }

        val artistSignalTracks = ytRecentSongs + ytLikedSongs + homeSongs + charts
        val ytArtistNames = (ytRecentSongs + ytLikedSongs + if (isYtConnected) homeSongs else emptyList())
            .flatMap { ArtistHelper.splitArtists(it.artist) }
            .filter { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
            .groupBy { it.trim().lowercase() }
            .values.sortedByDescending { it.size }
            .map { it.first().trim() }
        val listeningArtists = tasteProfile?.topArtistsRaw.orEmpty().flatMap(ArtistHelper::splitArtists)
        val tasteArtists = (blend(ytArtistNames, listeningArtists) +
            regularPicks.flatMap { ArtistHelper.splitArtists(it.artist) })
            .filter { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
            .map { it.lowercase() }.distinct()
        val artistRanks = tasteArtists.withIndex().associate { it.value to it.index }
        val matchedReleases = if (artistRanks.isEmpty()) releaseCandidates else releaseCandidates
            .mapNotNull { release ->
                val rank = ArtistHelper.splitArtists(release.author).mapNotNull { artistRanks[it.lowercase()] }.minOrNull()
                rank?.let { release to it }
            }.sortedBy { it.second }.map { it.first }.distinctBy { it.id }.take(15)
        val topArtistNames = buildList {
            repeat(maxOf(ytArtistNames.size, listeningArtists.size).coerceAtMost(8)) { index ->
                ytArtistNames.getOrNull(index)?.let { add(it) }
                listeningArtists.getOrNull(index)?.let { add(it) }
            }
            if (isEmpty()) addAll(artistSignalTracks.map(YouTubeMusicTrack::artist))
        }
            .flatMap(ArtistHelper::splitArtists)
            .filter { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(8)
            .shuffled(random)

        val topArtists = topArtistNames.map { name ->
            async(Dispatchers.IO) {
                val cached = artistEntityCache[name.lowercase()]
                if (cached != null) return@async cached
                val trackArtwork = artistSignalTracks
                    .firstOrNull { ArtistHelper.splitArtists(it.artist).any { artist -> artist.equals(name, ignoreCase = true) } }
                    ?.artworkUrl
                previous?.topArtists?.firstOrNull { it.name.equals(name, ignoreCase = true) && it.browseId != null }
                    ?.let {
                        artistEntityCache[name.lowercase()] = it
                        return@async it
                    }
                val entity = runCatching {
                    innerTube.searchArtists(name, limit = 3)
                        .firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
                }.getOrNull()
                val feedArtist = FeedArtist(
                    name = name,
                    browseId = entity?.browseId,
                    artworkUrl = entity?.artworkUrl?.takeIf(ArtworkNormalizer::isRealImage) ?: trackArtwork,
                )
                artistEntityCache[name.lowercase()] = feedArtist
                feedArtist
            }
        }.awaitAll()

        val newReleases = (matchedReleases.ifEmpty { releaseCandidates })
            .distinctBy { it.id }.take(15)

        // LastWave's own rows leave out what YTM's rows, or a row above, already show.
        val shownKeys = (nativeShelves.flatMap { it.tracks() } + quickPicks)
            .mapTo(HashSet()) { normalizedSongKey(it.title, it.artist) }
        // homeSongs is mostly "Listen again", so it only fills in when nothing newer arrived.
        val freshPool = (discoveryTracks + charts).ifEmpty { homeSongs }
            .filter { it.videoId.isNotBlank() && it.videoId !in familiarIds }
            .withoutShown(shownKeys) { normalizedSongKey(it.title, it.artist) }
            .distinctBy { it.videoId }.shuffled(random)
        val previousFreshIds = previous?.freshFinds.orEmpty().mapTo(mutableSetOf()) { it.videoId }
        val freshFinds = diversify(
            freshPool.sortedWith(compareBy<YouTubeMusicTrack> { it.videoId in previousFreshIds }
                .thenBy { track -> ArtistHelper.splitArtists(track.artist).any { it.trim().lowercase() in knownArtists } }),
            YouTubeMusicTrack::artist,
            maxPerArtist = 1,
        ).take(12)
        freshFinds.mapTo(shownKeys) { normalizedSongKey(it.title, it.artist) }
        val previousMixIds = previous?.mixes.orEmpty().mapTo(mutableSetOf()) { it.seed.videoId }
        val mixes = (quickPicks + ytLikedSongs + discoveryTracks)
            .filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }.shuffled(random)
            .sortedBy { it.videoId in previousMixIds }
            .distinctBy { ArtistHelper.primaryArtist(it.artist).trim().lowercase() }.take(8)
            .map { FeedMix(title = "${ArtistHelper.primaryArtist(it.artist)} mix", seed = it) }

        // Heavy rotation: connected blends long-term taste + liked signals;
        // guest/disconnected builds it from local Room listening history
        // (liked + saved) so "Heavy Rotation" never empties.
        // Taste-weighted rotation: affinity dominates (40/35-point arms), but a
        // ±20 jitter reorders within taste bands and last load's picks sink 20,
        // so Heavy Rotation feels fresh every load without going generic.
        val previousHeavyKeys = previous?.heavyRotation.orEmpty().mapTo(mutableSetOf()) { it.key }
        fun rotationJitter(t: GeneratedTrack): Double =
            random.nextDouble() * 20.0 - (if (t.key in previousHeavyKeys) 20.0 else 0.0)
        val heavyCandidates = buildList {
            regularTracks.forEachIndexed { i, t ->
                val aff = ArtistHelper.splitArtists(t.artist).maxOfOrNull { affinity[it.trim().lowercase()] ?: 0.0 } ?: 0.0
                add(t to (aff * 40 + 20.0 / (1 + i / 6.0) + rotationJitter(t)))
            }
            // Not the YTM history: one listen there is no rotation.
            ytLikedSongs
                .distinctBy { it.artist.trim().lowercase() to it.title.trim().lowercase() }
                .forEachIndexed { i, it ->
                    val generated = GeneratedTrack(
                        it.title, it.artist, it.artworkUrl,
                        url = "https://www.youtube.com/watch?v=${it.videoId}", album = it.album, isExplicit = it.isExplicit,
                    )
                    add(
                        generated to (12.0 / (1 + i / 6.0) + (affinity[ArtistHelper.primaryArtist(it.artist).trim().lowercase()] ?: 0.0) * 30 + rotationJitter(generated)),
                    )
                }
            // Local-first: Room liked + saved rank by affinity like taste.
            localLibrary.forEachIndexed { i, t ->
                val aff = ArtistHelper.splitArtists(t.artist).maxOfOrNull { affinity[it.trim().lowercase()] ?: 0.0 } ?: 0.0
                add(t to (aff * 35 + 16.0 / (1 + i / 6.0) + rotationJitter(t)))
            }
        }.distinctBy { (t, _) -> t.key }
            .sortedByDescending { it.second }
            .map { it.first }
        // Backfill known YouTube videoIds from local stats, library, taste profile, and YTM
        // so history/Last.fm rows keep their exact videoId instead of re-searching by title.
        val knownVideoIds = HashMap<String, String>()
        val knownArtworks = HashMap<String, String>()
        fun rememberKnown(title: String, artist: String, videoId: String?, artworkUrl: String?) {
            val cleanVid = videoId?.takeIf(String::isNotBlank)
            val cleanArt = artworkUrl?.takeIf(String::isNotBlank)
            if (cleanVid == null && cleanArt == null) return
            val keys = listOf(normalizedSongKey(title, artist), listeningTrackKey(title, artist))
            for (k in keys) {
                if (cleanVid != null) knownVideoIds[k] = cleanVid
                if (cleanArt != null && k !in knownArtworks) knownArtworks[k] = cleanArt
            }
        }
        playStats.forEach { rememberKnown(it.title, it.artist, it.videoId, it.artworkUrl) }
        localLibrary.forEach { rememberKnown(it.name, it.artist, it.youtubeVideoIdOrNull(), it.artworkUrl) }
        tasteProfile?.let { profile ->
            (profile.topTracksRaw + profile.recentTracksRaw + profile.ytMusicFeedRaw + profile.ytMusicLikedRaw + profile.ytMusicRecentRaw)
                .forEach { rememberKnown(it.name, it.artist, it.youtubeVideoIdOrNull(), it.artworkUrl) }
        }
        homeSongs.forEach { rememberKnown(it.title, it.artist, it.videoId, it.artworkUrl) }
        ytLikedSongs.forEach { rememberKnown(it.title, it.artist, it.videoId, it.artworkUrl) }
        ytRecentSongs.forEach { rememberKnown(it.title, it.artist, it.videoId, it.artworkUrl) }

        fun lookupKnownVideoId(title: String, artist: String): String? =
            knownVideoIds[normalizedSongKey(title, artist)]
                ?: knownVideoIds[listeningTrackKey(title, artist)]
        fun lookupKnownArtwork(title: String, artist: String): String? =
            knownArtworks[normalizedSongKey(title, artist)]
                ?: knownArtworks[listeningTrackKey(title, artist)]
        fun GeneratedTrack.withKnownVideoId(): GeneratedTrack {
            if (isLocalAudioPath(url)) {
                val resolvedArt = artworkUrl?.takeIf(String::isNotBlank) ?: lookupKnownArtwork(name, artist)
                return if (resolvedArt != artworkUrl) copy(artworkUrl = resolvedArt) else this
            }
            val resolvedVid = youtubeVideoIdOrNull() ?: lookupKnownVideoId(name, artist)
            val resolvedArt = artworkUrl?.takeIf(String::isNotBlank) ?: lookupKnownArtwork(name, artist)
            return if (resolvedVid != null && youtubeVideoIdOrNull() == null) {
                copy(url = "https://www.youtube.com/watch?v=$resolvedVid", artworkUrl = resolvedArt)
            } else if (resolvedArt != artworkUrl) {
                copy(artworkUrl = resolvedArt)
            } else {
                this
            }
        }

        // Twice a row's length: Home drops the songs Quick Dial shows and then trims.
        val heavyRotation = heavyCandidates
            .map { it.withKnownVideoId() }
            .filter { it.youtubeVideoIdOrNull() != null || isLocalAudioPath(it.url) }
            .withoutShown(shownKeys) { normalizedSongKey(it.name, it.artist) }
            .take(ROW_SONGS * 2)
            .ifEmpty {
                localLibrary
                    .map { it.withKnownVideoId() }
                    .filter { it.youtubeVideoIdOrNull() != null || isLocalAudioPath(it.url) }
                    .take(ROW_SONGS)
            }

        // Preserve each provider's history order while sharing the existing shelf.
        val ytJumpCandidates = buildList {
            ytRecentSongs.forEach {
                val pArtist = ArtistHelper.primaryArtist(it.artist)
                add(
                    RecentTrack(
                        name = it.title,
                        artist = ArtistRef(name = pArtist),
                        album = ArtistRef(name = it.album.orEmpty()),
                        image = it.artworkUrl?.let { url -> listOf(ImageDto(url, "extralarge")) }.orEmpty(),
                        url = "https://www.youtube.com/watch?v=${it.videoId}",
                    ),
                )
            }
        }
        val lastFmJumpCandidates = recentTracks.map {
            val hasVid = GeneratedTrack(it.name, it.artist.displayName, url = it.url).youtubeVideoIdOrNull() != null
            val fallbackVid = if (hasVid) null else lookupKnownVideoId(it.name, it.artist.displayName)
            val fallbackArt = if (it.artworkUrl.isNullOrBlank()) lookupKnownArtwork(it.name, it.artist.displayName) else null
            it.copy(
                artist = ArtistRef(name = ArtistHelper.primaryArtist(it.artist.displayName)),
                url = fallbackVid?.let { vid -> "https://www.youtube.com/watch?v=$vid" } ?: it.url,
                image = if (fallbackArt != null) listOf(ImageDto(fallbackArt, "extralarge")) else it.image,
            )
        }
        // Local-first "Jump Back In": saved plays, then Room liked + saved,
        // when Last.fm/YT history is unavailable (guest/offline).
        val savedPlays = tasteProfile?.takeIf { it.hasPersonalSignals }?.recentTracksRaw.orEmpty()
        val localJumpCandidates = (savedPlays + localLibrary).distinctBy { it.key }.take(20).map { raw ->
            val it = raw.withKnownVideoId()
            RecentTrack(
                name = it.name,
                artist = ArtistRef(name = ArtistHelper.primaryArtist(it.artist)),
                album = ArtistRef(name = it.album.orEmpty()),
                image = it.artworkUrl?.let { url -> listOf(ImageDto(url, "extralarge")) }.orEmpty(),
                url = it.url,
            )
        }
        val jumpCandidates = (blend(ytJumpCandidates, lastFmJumpCandidates) + localJumpCandidates)
            .distinctBy { it.artist.displayName.trim().lowercase() to it.name.trim().lowercase() }
        val jumpBackIn = diversify(jumpCandidates, { it.artist.displayName }, maxPerArtist = 2)
            .filter {
                GeneratedTrack(it.name, it.artist.displayName, url = it.url).youtubeVideoIdOrNull() != null ||
                    isLocalAudioPath(it.url)
            }
            .withoutShown(shownKeys) { normalizedSongKey(it.name, it.artist.displayName) }
            .take(ROW_SONGS * 2)

        // â”€â”€ Albums for you: REAL albums only. â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        // Never derive albums from per-track `album` strings (YT track.album
        // / Last.fm recent-track album): those are usually just the single
        // name, so opening them lands on a whole different record.
        // Source: YT Music discography of our top taste artists (real MPRE
        // entities with browseId, no fuzzy search needed).
        // An entry is shown only with a verified browseId, so tap always
        // opens that exact album and never a name-search guess.
        val albumArtworkRequests = Semaphore(4)
        val artistPageRequests = Semaphore(3)
        // YT Music real albums: Album shelf only â€” Singles/EPs are skipped so
        // a one-track "album" can never appear here.
        val ytRealAlbumsDef = async(Dispatchers.IO) { topArtists
            .filter { !it.browseId.isNullOrBlank() }
            .take(6)
            .map { artist ->
                async(Dispatchers.IO) {
                    artistPageRequests.withPermit {
                        val browseId = artist.browseId?.takeIf(String::isNotBlank)
                            ?: return@withPermit emptyList<FeedAlbum>()
                        val page = runCatching { innerTube.fetchArtistPage(browseId, artist.name) }.getOrNull()
                        page?.albums.orEmpty()
                            .filter { item ->
                                item.browseId.isNotBlank() && item.title.isNotBlank() &&
                                    (item.type == null || item.type.equals("Album", ignoreCase = true))
                            }
                            .take(3)
                            .map { item ->
                                FeedAlbum(
                                    title = item.title,
                                    artist = artist.name,
                                    artworkUrl = item.artworkUrl?.takeIf(ArtworkNormalizer::isRealImage),
                                    browseId = item.browseId,
                                )
                            }
                    }
                }
            }.awaitAll().flatten() }
        val recentAlbums = ytRealAlbumsDef.await()
            .distinctBy { "${it.artist.trim().lowercase()}_${it.title.trim().lowercase()}" }
            .filter { !it.browseId.isNullOrBlank() }
            // Cover-art backfill: a card without a real cover is dropped, so
            // resolve the album page once to grab its artwork before dropping.
            .take(20)
            .map { album ->
                async(Dispatchers.IO) {
                    if (ArtworkNormalizer.isRealImage(album.artworkUrl)) {
                        album
                    } else albumArtworkRequests.withPermit {
                        val pageArt = album.browseId?.takeIf(String::isNotBlank)?.let { id ->
                            runCatching { innerTube.fetchAlbumPage(id) }.getOrNull()?.artworkUrl
                        }?.takeIf(ArtworkNormalizer::isRealImage)
                        album.copy(artworkUrl = pageArt ?: album.artworkUrl)
                    }
                }
            }.awaitAll()
            .filter { ArtworkNormalizer.isRealImage(it.artworkUrl) }
            .take(12)

        val topSpotlightArtist = topArtists.filterNot { it.name == previous?.spotlight?.artistName }
            .randomOrNull(random) ?: topArtists.firstOrNull()
        fun spotlightFor(artist: FeedArtist) = FeedSpotlight(
            artistName = artist.name,
            artworkUrl = artist.artworkUrl,
            browseId = artist.browseId,
            description = "Spotlight Artist",
            topTrackTitle = heavyRotation
                .firstOrNull { it.artist.equals(artist.name, ignoreCase = true) }
                ?.name
                ?: artistSignalTracks
                    .firstOrNull { it.artist.equals(artist.name, ignoreCase = true) }
                    ?.title,
        )
        val spotlight = topSpotlightArtist?.let { first ->
            spotlightFor(first).copy(
                more = topArtists.filterNot { it.name == first.name }.shuffled(random).take(4).map(::spotlightFor),
            )
        }

        val topArtist = topArtistNames.firstOrNull()
        // Affinity-weighted radio seed: the strongest known artist among
        // recent + liked + top picks becomes "Because you listen to X".
        fun seedScore(t: YouTubeMusicTrack, boost: Double): Double {
            val aff = ArtistHelper.splitArtists(t.artist).maxOfOrNull { affinity[it.trim().lowercase()] ?: 0.0 } ?: 0.0
            return aff * 50 + boost + (if (t.videoId.isNotBlank()) 8.0 else -10.0)
        }
        val seedCandidates = buildList {
            returningSongs.forEach { add(it to seedScore(it, 12.0)) }
            ytLikedSongs.forEach { add(it to seedScore(it, 10.0)) }
            quickPicks.take(6).forEach { add(it to seedScore(it, 6.0)) }
        }.sortedByDescending { it.second }
        val personalRadioSeed = discoveryResults.firstOrNull { it.second.isNotEmpty() }?.first
            ?: seedCandidates.filter { it.first.videoId.isNotBlank() }.take(15).randomOrNull(random)?.first
            ?: heavyRotation.firstOrNull()?.takeIf { tasteProfile?.hasPersonalSignals == true }?.let { seed ->
                try {
                    innerTube.findBestMatchOrNull(seed.name, seed.artist, prefetchStreams = false)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            }
        val radioSeed = personalRadioSeed ?: (quickPicks + homeSongs + charts).firstOrNull { it.videoId.isNotBlank() }
            ?: (quickPicks + homeSongs + charts).firstOrNull()
        val radioTracks = discoveryResults.firstOrNull { it.first.videoId == radioSeed?.videoId }?.second
            ?.takeIf { it.isNotEmpty() }
            ?: radioSeed?.takeIf { it.videoId.isNotBlank() }?.let { seed ->
                try {
                    recommendationRepository.relatedFor(
                        seedVideoId = seed.videoId,
                        title = seed.title,
                        artist = seed.artist,
                        limit = 15,
                        durationSeconds = seed.durationSeconds,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    emptyList()
                }
            }.orEmpty()
        val radioArtist = radioSeed?.artist ?: topArtist
        val radioFallback = if (radioTracks.isEmpty() && !radioArtist.isNullOrBlank()) {
            try {
                innerTube.searchSongs("$radioArtist radio", limit = 15, prefetchStreams = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            }
        } else emptyList()
        val becauseTracks = radioTracks.ifEmpty { radioFallback }
            .distinctBy { it.videoId.ifBlank { it.title + "|" + it.artist } }
            .withoutShown(shownKeys) { normalizedSongKey(it.title, it.artist) }
            .take(ROW_SONGS)
        val becauseSection = becauseTracks
            .takeIf { it.isNotEmpty() }
            ?.let { tracks ->
                FeedSectionData(
                    title = personalRadioSeed?.let { "Because you listen to ${it.artist}" } ?: "Discover something new",
                    subtitle = radioSeed?.let { "A mix inspired by ${it.title}" } ?: "Fresh tracks for your next listen",
                    items = tracks,
                )
            }

        val quickTiles = buildList {
            likedSongsId?.let {
                add(
                    FeedQuickTile(
                        title = com.lastwave.app.data.playlist.LIKED_SONGS_TITLE,
                        subtitle = "Your collection",
                        localPlaylistId = it,
                        isLiked = true,
                    ),
                )
            }
            if (isYtConnected) {
                add(FeedQuickTile(
                    title = "Liked on YT",
                    subtitle = "Your collection",
                    artworkUrl = ytLikedSongs.firstOrNull()?.artworkUrl,
                    playlistId = "yt_liked",
                    collection = "yt_liked",
                    isLiked = true,
                ))
                add(FeedQuickTile(
                    title = "YT History",
                    subtitle = "Listening history",
                    artworkUrl = ytRecentSongs.firstOrNull()?.artworkUrl,
                    playlistId = "yt_recent",
                    collection = "yt_recent",
                ))
            }
            // 2. Discover
            val savedDiscover = homePlaylists.firstOrNull { it.title.equals("Discover", ignoreCase = true) }
            add(savedDiscover?.let {
                FeedQuickTile(title = it.title, subtitle = it.author.takeIf { a -> !a.isNullOrBlank() } ?: "Made for you", artworkUrl = it.artworkUrl, playlistId = it.id)
            } ?: FeedQuickTile(title = "Discover", subtitle = "Made for you",
                artworkUrl = quickPicks.lastOrNull()?.artworkUrl ?: quickPicks.firstOrNull()?.artworkUrl, collection = "radio"))

            // 3. Discover Mix
            val savedDiscoverMix = homePlaylists.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
                ?: nativeShelves.flatMap { it.items }.filterIsInstance<HomeShelfItem.Playlist>()
                    .map { it.playlist }.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
            add(savedDiscoverMix?.let {
                FeedQuickTile(title = "Discover Mix", subtitle = it.author.takeIf { a -> !a.isNullOrBlank() } ?: "New discoveries", artworkUrl = it.artworkUrl, playlistId = it.id, collection = "discover_mix")
            } ?: FeedQuickTile(title = "Discover Mix", subtitle = "New discoveries",
                artworkUrl = ytRecentSongs.firstOrNull()?.artworkUrl, collection = "discover_mix"))

            // 4. My Mix
            val savedMyMix = homePlaylists.firstOrNull { it.title.equals("My Mix", ignoreCase = true) || it.title.equals("Mix", ignoreCase = true) }
            add(savedMyMix?.let {
                FeedQuickTile(title = it.title, subtitle = it.author.takeIf { a -> !a.isNullOrBlank() } ?: "Endless radio", artworkUrl = it.artworkUrl, playlistId = it.id, collection = "my_mix")
            } ?: FeedQuickTile(title = "My Mix", subtitle = "Endless radio",
                artworkUrl = quickPicks.firstOrNull()?.artworkUrl, collection = "my_mix"))

            add(
                FeedQuickTile(
                    title = "New Releases",
                    subtitle = "Fresh drops",
                    artworkUrl = newReleases.firstOrNull()?.artworkUrl,
                    collection = "new_releases",
                ),
            )
        }

        val hasPersonalContent = tasteProfile?.hasPersonalSignals == true ||
            ytRecentSongs.isNotEmpty() || ytLikedSongs.isNotEmpty() || recentTracks.isNotEmpty()
        // The podcast shelf joins the final feed; the first paint (familiar
        // picks) never waits for it.
        val podcastShelf = podcastShelfDef.await()

        // Only expose songs carrying a playable videoId in feed carousels.
        val filteredNativeShelves = nativeShelves.mapNotNull { shelf ->
            val items = shelf.items.filter { item ->
                when (item) {
                    is HomeShelfItem.Track -> item.track.videoId.isNotBlank()
                    else -> true
                }
            }
            if (items.isEmpty()) null else shelf.copy(items = items)
        }
        val result = FeedData(
            isYtConnected = isYtConnected,
            ytAccountName = connection.accountName.takeIf { isYtConnected },
            ytAccountScopeKey = accountScopeKey,
            ytHistoryError = ytTaste?.historyError?.message,
            ytLikedError = ytTaste?.likedError?.message,
            ytAuthExpired = ytTaste?.authExpired == true,
            userName = username?.takeIf { it.isNotBlank() },
            hasYtRecommendations = ytTaste?.feedTracks?.isNotEmpty() == true,
            hasYtMixes = false,
            hasPersonalContent = hasPersonalContent,
            nativeShelves = filteredNativeShelves,
            homeChips = homeChips,
            homeContinuationToken = homeContinuationToken,
            ytSuggestedPlaylists = homePlaylists.filter { it.id != "LM" }.take(12),
            spotlight = spotlight,
            quickTiles = quickTiles,
            quickPicks = quickPicks.filter { it.videoId.isNotBlank() },
            newReleases = newReleases,
            charts = charts.filter { it.videoId.isNotBlank() },
            mixes = mixes,
            jumpBackIn = jumpBackIn,
            recentAlbums = recentAlbums,
            topArtists = topArtists,
            heavyRotation = heavyRotation,
            ytLikedSongs = ytLikedSongs.filter { it.videoId.isNotBlank() },
            ytRecentSongs = ytRecentSongs.filter { it.videoId.isNotBlank() },
            becauseYouListenTo = becauseSection?.copy(items = becauseSection.items.filter { it.videoId.isNotBlank() })
                ?.takeIf { it.items.isNotEmpty() },
            freshFinds = freshFinds.filter { it.videoId.isNotBlank() },
            podcastShows = podcastShelf?.shows.orEmpty(),
            podcastShelfTitle = podcastShelf?.title,
            lastUpdatedMillis = System.currentTimeMillis(),
        )
        ensureActive()
        if (ytAuth.connection.value.channelScopeKey() == connectionPre.channelScopeKey()) {
            cached = cacheKey to result
            withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(diskFile.path + ".tmp")
                    tmp.writeText(diskJson.encodeToString(DiskFeed.serializer(), DiskFeed(diskAccount(username, connectionPre), result, cacheKey)))
                    tmp.renameTo(diskFile)
                }
            }
        }
        result
    }

    private companion object {
        /** Pages after the first; scrolling loads the rest. */
        const val EXTRA_HOME_PAGES = 3
        const val HOME_PAGES_WAIT_MS = 3_000L
        const val QUICK_PICKS = 20
        val diskJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    }

}
