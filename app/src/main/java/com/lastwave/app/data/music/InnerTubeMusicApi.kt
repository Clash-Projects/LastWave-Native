package com.lastwave.app.data.music

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.appLocale
import com.lastwave.app.data.generate.normalizeTrackText
import com.lastwave.app.data.podcast.PodcastEpisode
import com.lastwave.app.data.podcast.PodcastEpisodePage
import com.lastwave.app.data.podcast.PodcastParser
import com.lastwave.app.data.podcast.PodcastShelf
import com.lastwave.app.data.podcast.PodcastShowPage
import java.util.Locale
import com.lastwave.app.data.music.potoken.BotGuardTokenGenerator
import com.lastwave.app.data.music.potoken.PoTokenResult
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.data.ytmusic.YtConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client for the same private InnerTube endpoints used by the YouTube Music
 * web/mobile clients. Search uses WEB_REMIX; playback resolves through direct
 * InnerTube clients first (VISIONOS preferred) with InnerTubeX QuickJS as fallback.
 *
 * Anonymous by default — but when a YouTube Music account is connected via
 * [YtMusicAuthManager], requests can opt in to the account's cookies +
 * SAPISIDHASH Authorization header, unlocking library browsing, playlist
 * creation and playlist edits (the same surfaces music.youtube.com uses).
 *
 * InnerTube is not a public/stable Google API. The web client key/version
 * are therefore bootstrapped from music.youtube.com and cached instead of
 * permanently tying search to a stale build identifier.
 */
@Singleton
class InnerTubeMusicApi @Inject constructor(
    internal val http: OkHttpClient,
    internal val innerTubeXExtractor: InnerTubeXStreamExtractor,
    internal val ytAuth: YtMusicAuthManager,
    internal val settingsPreferences: SettingsPreferences,
    @dagger.hilt.android.qualifiers.ApplicationContext internal val appContext: Context,
) {
    internal val json = Json { ignoreUnknownKeys = true }
    // Keep YouTube API/extraction/media on the same OkHttp transport identity.
    // A separate pool or DNS policy can select a different route on VPNs and
    // make the returned googlevideo URL fail when Media3 opens it.
    internal val innerTubeClient: OkHttpClient = http.newBuilder()
        .retryOnConnectionFailure(true)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
    internal val configMutex = Mutex()
    internal val matchCache = ConcurrentHashMap<String, YouTubeMusicTrack>()
    internal val streamCache = ConcurrentHashMap<StreamCacheKey, CachedStream>()
    internal val activeStreamRequests = ConcurrentHashMap<String, SharedStreamRequest>()
    @Volatile
    internal var podcastEpisodesFilter: String? = null
    internal val apiScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + containedAudioResolutionFailure(STREAM_LOG_TAG),
    )
    internal val failedClientsUntil = ConcurrentHashMap<String, Long>()
    internal val lastResolvedStreams = ConcurrentHashMap<String, YouTubeAudioStream>()
    @Volatile internal var lastSuccessfulClientName: String? = null
    @Volatile internal var visionOsCooldownUntilMs: Long = 0L
    internal val premiumState = YtPremiumState()
    @Volatile internal var lastVideoClientName: String? = null
    @Volatile internal var cachedVideoCipherContext: PlaybackCipherContext? = null
    @Volatile internal var cachedVideoCipherContextAtMs = 0L
    internal val webConfigRef = java.util.concurrent.atomic.AtomicReference<WebConfig?>(null)
    internal var webConfig: WebConfig?
        get() = webConfigRef.get()
        set(value) { webConfigRef.set(value) }
    private val homeBrowses = ConcurrentHashMap<String, Deferred<JsonObject>>()

    // Account methods
    suspend fun fetchAccountInfo(): YtAccountInfo? = fetchAccountInfoImpl()
    suspend fun fetchAccountInfoResult(
        account: YtConnection = ytAuth.connection.value,
        checkAccountMatch: Boolean = true,
    ): YtFetchResult<YtAccountInfo> = fetchAccountInfoResultImpl(account, checkAccountMatch)
    suspend fun fetchHistoryResult(
        limit: Int = 50,
        account: YtConnection = ytAuth.connection.value,
    ): YtFetchResult<List<YouTubeMusicTrack>> = fetchHistoryResultImpl(limit, account)
    suspend fun fetchLikedSongsResult(
        maxTracks: Int? = null,
        progressive: Boolean = false,
        account: YtConnection = ytAuth.connection.value,
        onPageLoaded: ((List<YouTubeMusicTrack>) -> Unit)? = null,
    ): YtFetchResult<YouTubePlaylistResult> = fetchLikedSongsResultImpl(maxTracks, progressive, account, onPageLoaded)
    suspend fun fetchAvailableChannels(): List<YtChannelOption> = fetchAvailableChannelsImpl()
    suspend fun createRemotePlaylist(title: String): String? = createRemotePlaylistImpl(title)
    suspend fun renameRemotePlaylist(playlistId: String, title: String): Boolean = renameRemotePlaylistImpl(playlistId, title)
    suspend fun deleteRemotePlaylist(playlistId: String): Boolean = deleteRemotePlaylistImpl(playlistId)
    suspend fun addVideosToRemotePlaylist(playlistId: String, videoIds: List<String>): Boolean = addVideosToRemotePlaylistImpl(playlistId, videoIds)
    suspend fun removeVideosFromRemotePlaylist(playlistId: String, removals: List<Pair<String, String>>): Boolean = removeVideosFromRemotePlaylistImpl(playlistId, removals)
    suspend fun likeVideo(videoId: String): Boolean = likeVideoImpl(videoId)
    suspend fun removeVideoLike(videoId: String): Boolean = removeVideoLikeImpl(videoId)
    suspend fun fetchLibraryAlbumsResult(
        account: YtConnection = ytAuth.connection.value,
    ): YtFetchResult<List<com.lastwave.app.data.model.ArtistAlbumItem>> = fetchLibraryAlbumsResultImpl(account)
    suspend fun fetchLibraryArtistsResult(
        account: YtConnection = ytAuth.connection.value,
    ): YtFetchResult<List<com.lastwave.app.data.model.ArtistSummaryItem>> = fetchLibraryArtistsResultImpl(account)
    suspend fun setArtistSubscribed(channelId: String, subscribed: Boolean): Boolean = setArtistSubscribedImpl(channelId, subscribed)
    suspend fun setAlbumSaved(playlistId: String, saved: Boolean): Boolean = setAlbumSavedImpl(playlistId, saved)
    suspend fun fetchAlbumPlaylistId(browseId: String): String? = fetchAlbumPlaylistIdImpl(browseId)
    suspend fun setVideoLike(videoId: String, liked: Boolean, account: YtConnection): Boolean =
        setVideoLiked(videoId, liked, account)
    suspend fun getYouTubeLikeStatus(videoId: String): Boolean? = getYouTubeLikeStatusImpl(videoId)
    suspend fun fetchOwnedPlaylist(playlistIdOrUrl: String, stopAfterVideoId: String? = null): YtOwnedPlaylist? = fetchOwnedPlaylistImpl(playlistIdOrUrl, stopAfterVideoId)

    // Stream resolver & search methods
    fun peekCachedStream(videoId: String, maxBitrateBps: Int? = null): YouTubeAudioStream? =
        peekCachedStreamImpl(videoId, maxBitrateBps)
    suspend fun resolveAudioStream(videoId: String, maxBitrateBps: Int? = null): YouTubeAudioStream =
        resolveAudioStreamImpl(videoId, maxBitrateBps)
    suspend fun warmPlaybackCipher(videoId: String) = warmPlaybackCipherImpl(videoId)
    suspend fun resolveDownloadStream(videoId: String): YouTubeAudioStream = resolveDownloadStreamImpl(videoId)
    suspend fun resolveVideoStreamBundle(videoId: String, avoidClientName: String? = null): SyncedVideoStreamBundle? = resolveVideoStreamBundleImpl(videoId, avoidClientName)
    suspend fun resolveVideoAudioForAlignment(videoId: String): YouTubeAudioStream? = resolveVideoAudioForAlignmentImpl(videoId)
    suspend fun findBestMatch(
        title: String,
        artist: String,
        prefetchStreams: Boolean = false,
        excludedVideoId: String? = null,
        excludedVideoIds: Set<String> = emptySet(),
        expectedDurationMs: Long? = null,
    ): YouTubeMusicTrack = findBestMatchImpl(title, artist, prefetchStreams, excludedVideoId, excludedVideoIds, expectedDurationMs)
    suspend fun findBestMatchOrNull(
        title: String,
        artist: String,
        prefetchStreams: Boolean = false,
        expectedDurationMs: Long? = null,
    ): YouTubeMusicTrack? =
        findBestMatchOrNullImpl(title, artist, prefetchStreams, expectedDurationMs)
    suspend fun findDownloadCandidates(title: String, artist: String, excludedVideoIds: Set<String> = emptySet(), limit: Int = 6): List<YouTubeMusicTrack> =
        findDownloadCandidatesImpl(title, artist, excludedVideoIds, limit)
    suspend fun isPlayable(title: String, artist: String): Boolean = isPlayableImpl(title, artist)
    suspend fun preWarmPlayback() = preWarmPlaybackImpl()
    /** Last wall-clock attempt to (re)bootstrap visitor data: the fast path
     *  must not re-fetch on every song when the config endpoint is down. */
    @Volatile internal var lastVisitorBootstrapAttemptMs = 0L
    /** Separate cooldown for bot-check rotations so a failed rotation never
     *  blocks the next call's missing-visitor bootstrap for 60 seconds. */
    internal val lastBotCheckVisitorRefreshMs = java.util.concurrent.atomic.AtomicLong(0L)
    /** Last wall-clock attempt to fetch the web config from the network.
     *  Unlike [lastVisitorBootstrapAttemptMs] this also paces re-fetches
     *  after a synthetic-visitor config was cached, so one early scrape
     *  miss cannot pin the placeholder for the whole session. */
    @Volatile internal var lastConfigFetchAttemptMs = 0L

    fun invalidateCache(videoId: String) {
        streamCache.keys.removeIf { it.videoId == videoId }
        lastResolvedStreams.entries.removeIf { it.value.videoId == videoId }
        activeStreamRequests.entries.removeIf { (key, request) ->
            if (!key.startsWith("$videoId|")) return@removeIf false
            request.deferred.cancel()
            true
        }
        matchCache.values.removeIf { it.videoId == videoId }
    }

    /** Marks the exact extractor/client that produced a rejected URL, then
     * clears its state so the next attempt cannot pick the same stale result. */
    fun reportPlaybackFailure(videoId: String, rejected: YouTubeAudioStream? = null) {
        val stream = rejected ?: lastResolvedStreams[resolutionKey(videoId, playbackAuthScope())]
        if (stream != null) {
            // A reused player script may be the cause; fetch a fresh one next time.
            if (stream.clientProfile.startsWith("WEB_REMIX")) cachedVideoCipherContext = null
            failedClientsUntil[clientFailureKey(videoId, stream.clientProfile, stream.authScope)] =
                System.currentTimeMillis() + CLIENT_COOLDOWN_MS
            if (stream.clientProfile.startsWith("VISIONOS") ||
                stream.clientProfile.startsWith("INNERTUBEX:VISIONOS")
            ) {
                visionOsCooldownUntilMs = System.currentTimeMillis() + CLIENT_COOLDOWN_MS
            }
            if (stream.clientProfile.startsWith("INNERTUBEX:")) {
                innerTubeXExtractor.reportPlaybackFailure(videoId, stream.authScope, stream.clientProfile)
            }
        }
        // Every cached URL that client minted for this video, not only the exact
        // rejected one: its other itags came from the same refused session, and
        // leaving them let the retry cache-hit straight back onto that client.
        streamCache.keys.removeIf { key ->
            key.videoId == videoId && (
                stream == null ||
                    (key.clientProfile == stream.clientProfile && key.authScope == stream.authScope)
                )
        }
        lastResolvedStreams.entries.removeIf { it.value.videoId == videoId }
        activeStreamRequests.entries.removeIf { (key, request) ->
            if (!key.startsWith("$videoId|")) return@removeIf false
            request.deferred.cancel()
            true
        }
    }

    /** Proactively resolves and seeds the in-memory stream cache in the background */
    fun prefetchStream(videoId: String) {
        if (videoId.isBlank()) return
        apiScope.launch {
            try {
                resolveAudioStream(videoId)
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Prefetch is opportunistic; foreground playback resolves again.
            }
        }
    }

    fun extractPlaylistId(input: String): String {
        val clean = input.trim()
        if (clean.contains("list=")) {
            return clean.substringAfter("list=").substringBefore('&').substringBefore('#')
        }
        if (clean.contains("playlist/")) {
            return clean.substringAfter("playlist/").substringBefore('?').substringBefore('/')
        }
        return clean
    }

    /**
     * Loads and parses any YouTube Music or standard YouTube playlist by ID or
     * URL — following continuation pages until the playlist is exhausted, so
     * playlists of ANY length import fully (a single browse response only
     * returns ~100 items, which used to silently truncate imports).
     *
     * When an account is connected, the first attempt is authenticated so
     * owned/private playlists resolve too; it transparently falls back to
     * anonymous for public ones.
     * [maxTracks] keeps preview/radio surfaces bounded; imports leave it null
     * and retain the exhaustive continuation behavior above.
     */
    suspend fun fetchPlaylist(
        playlistIdOrUrl: String,
        maxTracks: Int? = null,
        progressive: Boolean = false,
        onPageLoaded: ((List<YouTubeMusicTrack>) -> Unit)? = null,
    ): YouTubePlaylistResult? = when (
        val result = fetchPlaylistInternal(
            playlistIdOrUrl = playlistIdOrUrl,
            maxTracks = maxTracks,
            progressive = progressive,
            account = ytAuth.connection.value,
            strictAuthForLiked = false,
            onPageLoaded = onPageLoaded,
        )
    ) {
        is YtFetchResult.Success -> result.data
        is YtFetchResult.Empty -> {
            val rawId = extractPlaylistId(playlistIdOrUrl)
            val isLiked = com.lastwave.app.data.playlist.PlaylistImportManager.isYtLikedId(rawId)
            YouTubePlaylistResult(
                id = rawId,
                title = if (isLiked) com.lastwave.app.data.playlist.LIKED_YT_SONGS_TITLE else "YouTube Playlist",
                author = if (isLiked) "YouTube Music" else null,
                trackCount = 0,
                tracks = emptyList(),
                isComplete = true,
            )
        }
        is YtFetchResult.Failure -> null
    }

    internal suspend fun fetchPlaylistInternal(
        playlistIdOrUrl: String,
        maxTracks: Int? = null,
        progressive: Boolean = false,
        account: YtConnection = ytAuth.connection.value,
        strictAuthForLiked: Boolean = false,
        onPageLoaded: ((List<YouTubeMusicTrack>) -> Unit)? = null,
    ): YtFetchResult<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        val rawId = extractPlaylistId(playlistIdOrUrl)
        if (rawId.isBlank()) {
            return@withContext YtFetchResult.Failure(YtSyncFailureKind.UNSUPPORTED, "This playlist is unavailable.")
        }
        val isLiked = com.lastwave.app.data.playlist.PlaylistImportManager.isYtLikedId(rawId)
        // The account's liked list is browsed as "VLLM"; "LM" is used by /next, not browse.
        val browseId = if (isLiked) YT_LIKED_BROWSE_ID else playlistBrowseId(rawId)

        val rootResult = runCatching {
            fetchPlaylistRoot(
                browseId = browseId,
                account = account,
                strictAuthForLiked = strictAuthForLiked && isLiked,
            )
        }
        val (root, authenticatedAs) = rootResult.getOrNull() ?: run {
            val error = rootResult.exceptionOrNull()
            if (error is kotlinx.coroutines.CancellationException) throw error
            val cause = error?.javaClass?.simpleName ?: "null-response"
            android.util.Log.w(
                PLAYLIST_LOG_TAG,
                "playlist-root-failed browseId=$browseId error=$cause",
            )
            return@withContext classifyPlaylistException(error, isLiked)
        }
        if (isLiked && (root as? JsonObject)?.let(::isLoggedOutResponse) == true) {
            return@withContext YtFetchResult.Failure(
                YtSyncFailureKind.AUTH_EXPIRED,
                "YouTube Music session expired. Please sign in again.",
            )
        }
        val header = playlistHeader(root)
        val title = extractTitleFromHeader(header, root)
            ?: if (isLiked) com.lastwave.app.data.playlist.LIKED_YT_SONGS_TITLE else null

        val author = header?.obj("subtitle")?.array("runs")?.firstOrNull()?.asObject()?.string("text")
            ?: header?.obj("straplineTextOne")?.array("runs")?.firstOrNull()?.asObject()?.string("text")
            ?: findFirstAuthor(header)
            ?: if (isLiked) "YouTube Music" else null

        val artworkUrl = extractArtworkFromHeader(header, root)

        val trackLimit = maxTracks?.coerceAtLeast(1)
        val songs = mutableListOf<YouTubeMusicTrack>()
        val isNextResponse = (root as? JsonObject)?.obj("contents")?.obj("singleColumnMusicWatchNextResultsRenderer") != null ||
            (root as? JsonObject)?.obj("currentVideoEndpoint") != null
        val playlistPage = !isNextResponse && (browseId.startsWith("VL") || browseId.startsWith("FE") || browseId.startsWith("PL") || isLiked)
        fun trackContainers(page: JsonElement): List<JsonElement> =
            if (playlistPage) playlistTrackContainers(page) else listOf(page)
        val initialContainers = trackContainers(root)
        val initialSongs = if (initialContainers.isNotEmpty()) {
            initialContainers.flatMap(::parseSongRenderers).ifEmpty { parseSongRenderers(root) }
        } else {
            parseSongRenderers(root)
        }.distinctBy { it.videoId }.let { parsed ->
            trackLimit?.let { parsed.take(it) } ?: parsed
        }
        if (initialSongs.isEmpty() && initialContainers.isEmpty()) {
            if (header != null) {
                val reportedCount = trackCountFromHeader(header)
                if ((reportedCount ?: 0) > 0) {
                    return@withContext YtFetchResult.Failure(
                        YtSyncFailureKind.PARSE_ERROR,
                        "Couldn't read tracks from YouTube Music.",
                    )
                }
                return@withContext YtFetchResult.Success(
                    YouTubePlaylistResult(
                        id = rawId,
                        title = title.orEmpty(),
                        author = author,
                        artworkUrl = artworkUrl,
                        trackCount = 0,
                        tracks = emptyList(),
                        isComplete = true,
                    ),
                )
            }
            val topKeys = (root as? JsonObject)?.keys?.take(8)?.joinToString(",").orEmpty()
            android.util.Log.w(
                PLAYLIST_LOG_TAG,
                "playlist-empty-containers browseId=$browseId keys=$topKeys",
            )
            return@withContext YtFetchResult.Failure(
                YtSyncFailureKind.PARSE_ERROR,
                if (isLiked) "Couldn't read liked songs from YouTube Music." else "Couldn't finish loading this playlist.",
            )
        }
        songs += initialSongs

        // Follow continuation pages until gone. Safety cap is enormous on
        // purpose (60k tracks) — it only exists to bound a pathological loop.
        fun continuation(containers: List<JsonElement>, pageJson: JsonElement): String? =
            if (playlistPage) {
                // The page's track containers, already walked: playlistPageContinuationToken re-walked it.
                containers.firstNotNullOfOrNull(::playlistTrackContinuationToken)
            } else {
                containers.firstNotNullOfOrNull(::genericContinuationToken) ?: genericContinuationToken(pageJson)
            }
        var token = continuation(initialContainers, root)
        if ((trackLimit != null || progressive) && songs.isNotEmpty()) {
            onPageLoaded?.invoke(songs.toList())
        }
        var activeAccount = account
        val seenTokens = mutableSetOf<String>()
        var page = 0
        var truncated = false
        while (
            !token.isNullOrBlank() &&
            page < MAX_CONTINUATION_PAGES &&
            (trackLimit == null || songs.size < trackLimit)
        ) {
            val currentToken = token ?: break
            if (!seenTokens.add(currentToken)) {
                truncated = true
                break
            }
            if (authenticatedAs) {
                val live = ytAuth.connection.value
                if (!live.isSameChannelAs(activeAccount)) {
                    throw kotlinx.coroutines.CancellationException("YouTube account changed")
                }
                // Adopt cookies refreshed by an earlier page while staying bound to the same channel.
                activeAccount = live
            }
            var nextPage: JsonObject? = null
            for (attempt in 1..3) {
                try {
                    nextPage = browseContinuation(
                        currentToken,
                        authenticated = authenticatedAs,
                        account = if (authenticatedAs) activeAccount else null,
                    )
                    break
                } catch (cancellation: kotlinx.coroutines.CancellationException) {
                    throw cancellation
                } catch (e: Exception) {
                    if (attempt == 3) {
                        android.util.Log.w(
                            PLAYLIST_LOG_TAG,
                            "playlist-continuation-failed browseId=$browseId page=$page collected=${songs.size} attempt=$attempt error=${e.javaClass.simpleName}",
                        )
                    } else {
                        delay(200L * attempt)
                    }
                }
            }
            if (nextPage == null) {
                truncated = true
                break
            }
            val pageContainers = trackContainers(nextPage)
            val pageSongs = if (pageContainers.isNotEmpty()) {
                pageContainers.flatMap(::parseSongRenderers)
            } else if (playlistPage) {
                emptyList()
            } else {
                parseSongRenderers(nextPage)
            }
            val nextToken = continuation(pageContainers, nextPage)
            if (pageSongs.isEmpty()) {
                if (nextToken.isNullOrBlank()) {
                    if (playlistPage && isFinalPlaylistContinuation(nextPage)) {
                        token = null
                        break
                    }
                    android.util.Log.w(
                        PLAYLIST_LOG_TAG,
                        "playlist-continuation-empty browseId=$browseId page=$page collected=${songs.size}",
                    )
                    truncated = true
                    break
                } else {
                    // Skip unavailable/deleted video batches and keep following pagination
                    token = nextToken
                    page++
                    continue
                }
            }
            val knownVideoIds = songs.mapTo(mutableSetOf()) { it.videoId }
            val newSongs = pageSongs
                .filter { knownVideoIds.add(it.videoId) }
                .let { parsed -> trackLimit?.let { parsed.take(it - songs.size) } ?: parsed }
            songs += newSongs
            if (trackLimit != null || progressive) onPageLoaded?.invoke(songs.toList())
            token = nextToken
            page++
            if (page % 5 == 0) delay(40L)
        }
        if (!token.isNullOrBlank() && (trackLimit == null || songs.size < trackLimit)) truncated = true
        if (trackLimit == null && songs.isNotEmpty()) onPageLoaded?.invoke(songs.toList())
        if (truncated) {
            android.util.Log.w(
                PLAYLIST_LOG_TAG,
                "playlist-truncated browseId=$browseId collected=${songs.size} pages=$page",
            )
        }
        if (songs.isEmpty()) {
            android.util.Log.w(PLAYLIST_LOG_TAG, "playlist-no-tracks browseId=$browseId")
            val reportedCount = trackCountFromHeader(header)
            // An unknown count is not an empty playlist: saying so would erase the saved songs.
            return@withContext if (reportedCount == 0) {
                YtFetchResult.Success(
                    YouTubePlaylistResult(
                        id = rawId,
                        title = title.orEmpty(),
                        author = author,
                        artworkUrl = artworkUrl,
                        trackCount = 0,
                        tracks = emptyList(),
                        isComplete = true,
                    ),
                )
            } else {
                YtFetchResult.Failure(
                    YtSyncFailureKind.PARSE_ERROR,
                    if (isLiked) "Couldn't read liked songs from YouTube Music." else "Couldn't read tracks from this playlist.",
                )
            }
        }
        // Diagnostic: keep counts only, never titles/artists/personal listening data.
        val duplicateSongCount = songs
            .groupBy { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}" }
            .count { it.value.size > 1 }
        if (duplicateSongCount > 0) {
            YtSyncDiagnostics.log("playlist_dupes", status = 200, outcome = "duplicate_rows", count = duplicateSongCount)
        }
        YtFetchResult.Success(
            YouTubePlaylistResult(
                id = rawId,
                title = title ?: "",
                author = author,
                artworkUrl = artworkUrl,
                // The header says how many tracks the playlist has, which is known from
                // the first page. Without it a list that is still loading looks empty.
                trackCount = trackCountFromHeader(header) ?: songs.size,
                tracks = songs,
                isComplete = !truncated,
            ),
        )
    }

    private fun classifyPlaylistException(error: Throwable?, isLiked: Boolean): YtFetchResult.Failure =
        when (error) {
            is InnerTubeHttpException -> {
                if (error.responseCode == 401 || error.responseCode == 403) {
                    YtFetchResult.Failure(
                        YtSyncFailureKind.AUTH_EXPIRED,
                        "YouTube Music session expired. Please sign in again.",
                        error.responseCode,
                    )
                } else {
                    YtFetchResult.Failure(
                        YtSyncFailureKind.HTTP_ERROR,
                        "YouTube Music returned HTTP ${error.responseCode}. Tap Retry.",
                        error.responseCode,
                    )
                }
            }
            is IOException -> YtFetchResult.Failure(
                YtSyncFailureKind.NETWORK,
                "Couldn't reach YouTube Music. Check your connection and retry.",
            )
            null -> YtFetchResult.Failure(
                if (isLiked) YtSyncFailureKind.PARSE_ERROR else YtSyncFailureKind.NETWORK,
                if (isLiked) "Couldn't read liked songs from YouTube Music." else "Couldn't finish loading this playlist. Tap Retry.",
            )
            else -> YtFetchResult.Failure(
                YtSyncFailureKind.NETWORK,
                "Couldn't finish loading this playlist. Tap Retry.",
            )
        }

    /**
     * How many tracks a playlist has, as the header says.
     *
     * The header carries it from the first page, so a list that is still being paged
     * in already knows its own size - which is what lets a cached, partly-read list
     * be shown at once instead of being read again.
     */
    private fun trackCountFromHeader(header: JsonObject?): Int? {
        // Runs read "215 views • 56 tracks • 55 minutes": take the track run, never the first number.
        val text = header?.obj("secondSubtitle")?.array("runs")
            ?.mapNotNull { it.asObject()?.string("text") }
            ?.firstOrNull { "song" in it.lowercase() || "track" in it.lowercase() }
            ?: return null
        return Regex("""([\d][\d.,]*)""").find(text)
            ?.groupValues
            ?.get(1)
            ?.replace(",", "")
            ?.replace(".", "")
            ?.toIntOrNull()
    }

    suspend fun fetchPlaylistArtwork(playlistIdOrUrl: String): String? = withContext(Dispatchers.IO) {
        val rawId = extractPlaylistId(playlistIdOrUrl)
        if (rawId.isBlank()) return@withContext null
        // The account's liked list is browsed as "VLLM"; "LM" is not a browse id.
        val browseId = if (com.lastwave.app.data.playlist.PlaylistImportManager.isYtLikedId(rawId)) YT_LIKED_BROWSE_ID
            else playlistBrowseId(rawId)
        val root = fetchPlaylistRoot(browseId)?.first ?: return@withContext null
        extractArtworkFromHeader(playlistHeader(root), root)
            ?: parseSongRenderers(root).firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) }
    }

    /** A single authenticated browse for visible community cards; no playlist pagination. */
    suspend fun fetchPlaylistPreview(playlistId: String): PlaylistPreview? = withContext(Dispatchers.IO) {
        val id = playlistId.removePrefix("VL").trim()
        if (id.isEmpty()) return@withContext null
        val account = ytAuth.connection.value
        parsePlaylistPreview(browseRoot("VL$id", authenticated = account.isConnected, account = account.takeIf { it.isConnected }))
    }

    internal suspend fun fetchPlaylistRoot(
        browseId: String,
        account: YtConnection = ytAuth.connection.value,
        strictAuthForLiked: Boolean = false,
    ): Pair<JsonElement, Boolean>? {
        val isLiked = com.lastwave.app.data.playlist.PlaylistImportManager.isYtLikedId(browseId)
        if (isLiked) {
            if (!account.isConnected) {
                if (strictAuthForLiked) throw InnerTubeHttpException(401)
                return null
            }
            var lastError: Throwable? = null
            val candidates = listOf(browseId, "FEmusic_liked_videos", YT_LIKED_BROWSE_ID).distinct()
            for (candidate in candidates) {
                val attempt = runCatching { browseRoot(candidate, authenticated = true, account = account) }
                val root = attempt.getOrNull()
                if (root != null) {
                    if (isLoggedOutResponse(root)) {
                        lastError = InnerTubeHttpException(401)
                        continue
                    }
                    if (hasPlaylistContent(root)) return root to true
                } else {
                    val error = attempt.exceptionOrNull()
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    if (error != null) {
                        val isCurrentAuth = error is InnerTubeHttpException && (error.responseCode == 401 || error.responseCode == 403)
                        val prevAuth = lastError is InnerTubeHttpException &&
                            ((lastError as InnerTubeHttpException).responseCode == 401 || (lastError as InnerTubeHttpException).responseCode == 403)
                        if (lastError == null || (isCurrentAuth && !prevAuth)) lastError = error
                    }
                }
            }
            // /next takes "LM" for Liked Music (not "VLM" or "VLLM"). Never fall back to anonymous.
            val nextAttempt = runCatching { fetchPlaylistViaNext("LM", authenticated = true, account = account) }
            val nextRoot = nextAttempt.getOrNull()
            if (nextRoot != null) {
                if ((nextRoot as? JsonObject)?.let(::isLoggedOutResponse) != true) {
                    return nextRoot to true
                }
                lastError = InnerTubeHttpException(401)
            } else {
                val error = nextAttempt.exceptionOrNull()
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (lastError == null && error != null) lastError = error
            }
            if (strictAuthForLiked && lastError != null) throw lastError
            return null
        }

        val isMix = browseId.removePrefix("VL").startsWith("RD")
        // A mix page can come back as a header without songs; "next" below still has them.
        fun usable(root: JsonElement) = if (isMix) parseSongRenderers(root).isNotEmpty() else hasPlaylistContent(root)
        if (account.isConnected) {
            runCatching { browseRoot(browseId, authenticated = true, account = account) }.getOrNull()?.let {
                if (usable(it)) return it to true
            }
        }
        runCatching { browseRoot(browseId, authenticated = false) }.getOrNull()?.let {
            if (usable(it)) return it to false
        }
        // Mixes fall back to the "next" endpoint
        if (isMix) {
            val playlistId = browseId.removePrefix("VL")
            val auth = account.isConnected
            runCatching {
                fetchPlaylistViaNext(playlistId, authenticated = auth, account = account.takeIf { auth })
            }.getOrNull()?.let {
                return it to auth
            }
        }
        return null
    }

    private fun hasPlaylistContent(root: JsonElement): Boolean =
        parseSongRenderers(root).isNotEmpty() || playlistHeader(root) != null || playlistTrackContainers(root).isNotEmpty()

    /**
     * Resolves a playlist (RDCLAK…, RD… radio/mix or Liked Music fallback)
     * through the `next` endpoint when browse fails or returns no tracks.
     */
    private suspend fun fetchPlaylistViaNext(
        playlistId: String,
        authenticated: Boolean = false,
        account: YtConnection? = null,
    ): JsonElement? {
        val config = getWebConfig()
        val activeAccount = if (authenticated) (account ?: ytAuth.connection.value) else null
        val ctx = if (activeAccount != null) {
            authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, activeAccount)
        } else {
            context("WEB_REMIX", config.clientVersion, config.visitorData)
        }
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", ctx)
                put("playlistId", playlistId)
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = authenticated,
            authenticatedAccount = activeAccount,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        // Sanity-check: the response must contain at least one track renderer.
        val hasTracks = parseSongRenderers(root).isNotEmpty()
        return if (hasTracks) root else null
    }

    /**
     * Lyrics from a video's YouTube Music "Lyrics" tab, when it has one:
     * `next` names the tab's browse endpoint, an unauthenticated mobile
     * (`ANDROID_MUSIC`) `browse` call yields timed cues when present, and a
     * standard `WEB_REMIX` `browse` serves as fallback for plain descriptions.
     */
    suspend fun fetchLyricsTabContent(videoId: String): YouTubeMusicTabLyrics? {
        val id = videoId.trim()
        if (!VIDEO_ID_PATTERN.matches(id)) return null
        val config = getWebConfig()
        val next = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("videoId", id)
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        val tabs = mutableListOf<JsonObject>()
        collectObjects(next, "tabRenderer", tabs)
        val lyricsTab = tabs.firstOrNull { tab ->
            val title = tab.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?.takeIf { it.isNotBlank() }
                ?: tab.string("title")
            title?.contains("lyrics", ignoreCase = true) == true
        }
        // A localized page names the tab in its own language: fall back to
        // whatever tab follows the first one and offers a browse endpoint.
        val endpoint = lyricsTab?.let(::firstBrowseEndpoint)
            ?: tabs.drop(1).firstNotNullOfOrNull(::firstBrowseEndpoint)
            ?: return null
        val browseId = endpoint.string("browseId")?.takeIf { it.isNotBlank() } ?: return null
        val params = endpoint.string("params")?.takeIf { it.isNotBlank() }

        // YouTube returns `timedLyricsData` only to mobile app clients and must
        // stay unauthenticated so account headers do not reject the request.
        val mobileClient = playerClients(config).firstOrNull { it.name == "ANDROID_MUSIC" }
        val mobilePage = if (mobileClient != null) {
            try {
                post(
                    url = "$MUSIC_API/browse?key=${mobileClient.apiKey}&prettyPrint=false",
                    body = buildJsonObject {
                        put("context", playerRequestContext(mobileClient, config.visitorData))
                        put("browseId", browseId)
                        params?.let { put("params", it) }
                    },
                    clientName = mobileClient.name,
                    clientVersion = mobileClient.version,
                    userAgent = mobileClient.userAgent,
                    authenticated = false,
                    visitorData = config.visitorData,
                    callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
                )
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        } else null

        if (mobilePage != null) {
            val timed = parseTimedLyricsPayload(mobilePage)
            if (timed.isNotEmpty()) {
                return YouTubeMusicTabLyrics(
                    timedEntries = timed,
                    untimedText = timed.joinToString("\n") { it.line },
                )
            }
            parseDescriptionShelfLyrics(mobilePage, ::youtubeText)?.let { plain ->
                return YouTubeMusicTabLyrics(untimedText = plain)
            }
        }

        val webPage = post(
            url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("browseId", browseId)
                params?.let { put("params", it) }
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        val plainText = parseDescriptionShelfLyrics(webPage, ::youtubeText) ?: return null
        return YouTubeMusicTabLyrics(untimedText = plainText)
    }

    /**
     * The video's timed captions, in start order (the transcript panel's
     * cues). `get_transcript` takes one tiny protobuf param: field 1,
     * length, video id.
     */
    suspend fun fetchTranscriptCues(videoId: String): List<Pair<Long, String>>? {
        val id = videoId.trim()
        if (!VIDEO_ID_PATTERN.matches(id)) return null
        val config = getWebConfig()
        val idBytes = id.toByteArray(Charsets.UTF_8)
        val params = Base64.encodeToString(
            byteArrayOf(0x0A, idBytes.size.toByte()) + idBytes,
            Base64.NO_WRAP,
        )
        val response = post(
            url = "$MUSIC_API/get_transcript?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("params", params)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        val cues = mutableListOf<JsonObject>()
        collectObjects(response, "transcriptCueRenderer", cues)
        val lines = cues.mapNotNull { cue ->
            val startMs = (cue["startOffsetMs"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                ?: return@mapNotNull null
            val text = youtubeText(cue["cue"])?.trim(' ', '\n', '\t', '♪').orEmpty()
            text.takeIf { it.isNotEmpty() }?.let { startMs to it }
        }.sortedBy { it.first }
        return lines.takeIf { it.isNotEmpty() }
    }

    private fun firstBrowseEndpoint(tab: JsonObject): JsonObject? {
        val endpoints = mutableListOf<JsonObject>()
        collectObjects(tab, "browseEndpoint", endpoints)
        return endpoints.firstOrNull()
    }

    /** The text of a YouTube renderer: `runs`, `simpleText`, or a plain string. */
    private fun youtubeText(element: JsonElement?): String? = when (element) {
        null -> null
        is JsonPrimitive -> element.contentOrNull
        is JsonArray -> element.mapNotNull(::youtubeText).joinToString("").takeIf { it.isNotBlank() }
        is JsonObject -> {
            val direct = (element["text"] as? JsonPrimitive)?.contentOrNull
                ?: (element["simpleText"] as? JsonPrimitive)?.contentOrNull
            direct ?: element.values.mapNotNull(::youtubeText).joinToString("").takeIf { it.isNotBlank() }
        }
    }

    internal fun playlistHeader(root: JsonElement): JsonObject? {
        val rootObj = root as? JsonObject ?: return findFirstHeaderRenderer(root)
        val header = rootObj.obj("header")
        return header?.obj("musicDetailHeaderRenderer")
            ?: header?.obj("musicResponsiveHeaderRenderer")
            ?: header?.obj("musicEditablePlaylistDetailHeaderRenderer")?.obj("header")?.obj("musicResponsiveHeaderRenderer")
            ?: header?.obj("musicEditablePlaylistDetailHeaderRenderer")?.obj("header")?.obj("musicDetailHeaderRenderer")
            ?: header?.obj("musicEditablePlaylistDetailHeaderRenderer")
            ?: header?.obj("musicVisualHeaderRenderer")
            ?: header?.obj("musicHeaderRenderer")
            ?: header?.obj("playlistHeaderRenderer")
            ?: findFirstHeaderRenderer(root)
    }

    private fun findFirstHeaderRenderer(root: JsonElement): JsonObject? {
        val renderers = mutableListOf<JsonObject>()
        collectObjects(root, "musicResponsiveHeaderRenderer", renderers)
        collectObjects(root, "musicDetailHeaderRenderer", renderers)
        collectObjects(root, "musicEditablePlaylistDetailHeaderRenderer", renderers)
        collectObjects(root, "musicVisualHeaderRenderer", renderers)
        collectObjects(root, "musicHeaderRenderer", renderers)
        return renderers.firstOrNull()
    }

    internal fun extractTitleFromHeader(header: JsonObject?, root: JsonElement): String? {
        if (header != null) {
            val runsText = header.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?.trim()?.takeIf { it.isNotBlank() }
            if (runsText != null) return runsText

            val nestedHeader = header.obj("header")?.obj("musicResponsiveHeaderRenderer")
                ?: header.obj("header")?.obj("musicDetailHeaderRenderer")
                ?: header.obj("header")
            if (nestedHeader != null) {
                val nestedRuns = nestedHeader.obj("title")?.array("runs")
                    ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                    ?.trim()?.takeIf { it.isNotBlank() }
                if (nestedRuns != null) return nestedRuns
            }

            val simpleTitle = header.obj("title")?.string("simpleText")
                ?: header.string("title")
            if (!simpleTitle.isNullOrBlank()) return simpleTitle.trim()
        }

        val titles = mutableListOf<JsonObject>()
        collectObjects(root, "musicResponsiveHeaderRenderer", titles)
        for (h in titles) {
            val t = h.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }?.trim()
            if (!t.isNullOrBlank()) return t
        }
        return null
    }

    private fun findFirstAuthor(header: JsonObject?): String? {
        if (header == null) return null
        return header.obj("subtitle")?.array("runs")?.firstOrNull()?.asObject()?.string("text")
            ?: header.obj("straplineTextOne")?.array("runs")?.firstOrNull()?.asObject()?.string("text")
            ?: header.obj("secondSubtitle")?.array("runs")?.firstOrNull()?.asObject()?.string("text")
    }

    private fun extractArtworkFromHeader(header: JsonObject?, root: JsonElement): String? {
        if (header != null) {
            extractThumbnailsUrl(header)?.let { return it }
        }
        val thumbObjects = mutableListOf<JsonObject>()
        collectObjects(root, "musicResponsiveHeaderRenderer", thumbObjects)
        collectObjects(root, "musicDetailHeaderRenderer", thumbObjects)
        collectObjects(root, "musicEditablePlaylistDetailHeaderRenderer", thumbObjects)
        collectObjects(root, "musicVisualHeaderRenderer", thumbObjects)
        collectObjects(root, "musicThumbnailRenderer", thumbObjects)
        for (to in thumbObjects) {
            extractThumbnailsUrl(to)?.let { return it }
        }
        return null
    }

    /** The account's own library playlists (FEmusic_liked_playlists). */
    suspend fun fetchLibraryPlaylists(): List<YouTubePlaylistSummary> = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) throw InnerTubeHttpException(401)
        val startedAt = SystemClock.elapsedRealtime()
        val config = getWebConfig()
        // Let the initial request failure propagate. Treating a network/auth
        // failure as a real empty library made valid playlists flash away.
        val root = try {
            post(
                url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                    put("browseId", LIBRARY_PLAYLISTS_BROWSE_ID)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = true,
                authenticatedAccount = account,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val status = (e as? InnerTubeHttpException)?.responseCode
            YtSyncDiagnostics.log("library_playlists", status = status, outcome = "error", elapsedMs = SystemClock.elapsedRealtime() - startedAt)
            throw e
        }

        val summaries = parsePlaylistRenderers(root).toMutableList()
        var token = genericContinuationToken(root)
        var page = 0
        while (!token.isNullOrBlank() && page < 20) {
            val nextPage = runCatching {
                post(
                    url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
                    body = buildJsonObject {
                        put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                        put("browseId", LIBRARY_PLAYLISTS_BROWSE_ID)
                        put("continuation", token)
                    },
                    clientName = "WEB_REMIX",
                    clientVersion = config.clientVersion,
                    userAgent = WEB_USER_AGENT,
                    authenticated = true,
                    authenticatedAccount = account,
                )
            }.getOrNull() ?: break
            summaries += parsePlaylistRenderers(nextPage)
            token = genericContinuationToken(nextPage)
            page++
        }
        val result = summaries.distinctBy { it.id }.filter { it.id.isNotBlank() }
        YtSyncDiagnostics.log("library_playlists", status = 200, outcome = if (result.isEmpty()) "empty" else "success", count = result.size, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
        result
    }

    /** Read-only signals and playable Home-feed candidates from a connected
     * account. Each request is isolated so a missing surface cannot break the
     * remaining signals or the normal recommendation fallback. */
    suspend fun fetchTasteSignals(
        recentLimit: Int = 30,
        likedLimit: Int = 24,
        feedLimit: Int = 40,
    ): YtMusicTasteSignals = withContext(Dispatchers.IO) {
        val account = ytAuth.connection.value
        if (!account.isConnected) return@withContext YtMusicTasteSignals()
        kotlinx.coroutines.coroutineScope {
            val recent = async {
                if (recentLimit <= 0) {
                    YtFetchResult.Empty()
                } else {
                    fetchHistoryResult(limit = recentLimit.coerceIn(1, 50), account = account)
                }
            }
            val liked = async {
                if (likedLimit <= 0) {
                    YtFetchResult.Empty()
                } else {
                    fetchLikedSongsResult(maxTracks = likedLimit.coerceIn(1, 50), account = account)
                }
            }
            val feed = async {
                if (feedLimit <= 0) {
                    emptyList()
                } else {
                    runCatching {
                        parseHomeFeedSongs(browseHome(authenticated = true, account = account))
                    }
                        .getOrDefault(emptyList())
                        .distinctBy { it.videoId }
                        .take(feedLimit.coerceIn(0, 60))
                }
            }
            val recentRes = recent.await()
            val likedRes = liked.await()
            val feedTracks = feed.await()
            val historyError = recentRes as? YtFetchResult.Failure
            val likedError = likedRes as? YtFetchResult.Failure
            YtMusicTasteSignals(
                recentTracks = (recentRes as? YtFetchResult.Success)?.data.orEmpty(),
                likedTracks = (likedRes as? YtFetchResult.Success)?.data?.tracks.orEmpty(),
                feedTracks = feedTracks,
                historyError = historyError,
                likedError = likedError,
                authExpired = historyError?.kind == YtSyncFailureKind.AUTH_EXPIRED ||
                    likedError?.kind == YtSyncFailureKind.AUTH_EXPIRED,
            )
        }
    }

    suspend fun fetchNewReleases(): List<YouTubePlaylistSummary> = withContext(Dispatchers.IO) {
        runCatching {
            parsePlaylistRenderers(browseNewReleases(YT_NEW_RELEASES_BROWSE_ID), includeAlbums = true)
        }.getOrDefault(emptyList())
    }

    /** These pages are the same for everyone, so a signed-in request YouTube rejects is asked again as a guest. */
    private suspend fun browseNewReleases(browseId: String, continuationToken: String? = null): JsonObject {
        suspend fun browse(authenticated: Boolean) = if (continuationToken.isNullOrBlank()) {
            browseRoot(browseId, authenticated)
        } else {
            browseContinuation(continuationToken, authenticated)
        }
        if (!ytAuth.connection.value.isConnected) return browse(authenticated = false)
        return try {
            browse(authenticated = true)
        } catch (_: IOException) {
            browse(authenticated = false)
        }
    }

    data class NewReleasesBrowseBatch(
        val directTracks: List<YouTubeMusicTrack>,
        val albums: List<YouTubePlaylistSummary>,
        val continuationToken: String?,
    )

    suspend fun fetchNewReleasesPage(continuationToken: String? = null): NewReleasesBrowseBatch = withContext(Dispatchers.IO) {
        val root = browseNewReleases(YT_NEW_RELEASES_BROWSE_ID, continuationToken)
        val directTracks = (parseSongRenderers(root) + parseHomeFeedSongs(root)).distinctBy { it.videoId }
        val albums = parsePlaylistRenderers(root, includeAlbums = true)
        val nextToken = genericContinuationToken(root)
        NewReleasesBrowseBatch(directTracks, albums, nextToken)
    }


    suspend fun fetchNewReleasesAlbumsGrid(continuationToken: String? = null): Pair<List<YouTubePlaylistSummary>, String?> = withContext(Dispatchers.IO) {
        val root = browseNewReleases("FEmusic_new_releases_albums", continuationToken)
        val albums = parsePlaylistRenderers(root, includeAlbums = true)
        val nextToken = genericContinuationToken(root)
        albums to nextToken
    }


    suspend fun fetchCharts(): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        runCatching {
            val root = browseRoot(YT_CHARTS_BROWSE_ID, authenticated = false)
            parseSongRenderers(root)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchHomeMixes(): List<YouTubePlaylistSummary> = withContext(Dispatchers.IO) {
        val isAuth = ytAuth.connection.value.isConnected
        runCatching {
            val root = browseHome(authenticated = isAuth)
            parsePlaylistRenderers(root)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchHomeSongs(): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        val isAuth = ytAuth.connection.value.isConnected
        runCatching {
            val root = browseHome(authenticated = isAuth)
            parseHomeFeedSongs(root)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchHomeShelves(): List<HomeShelf> = withContext(Dispatchers.IO) {
        val isAuth = ytAuth.connection.value.isConnected
        val root = runCatching {
            browseHome(authenticated = isAuth)
        }.recoverCatching { error ->
            if (isAuth) browseHome(authenticated = false) else throw error
        }.getOrNull()

        if (root == null) emptyList() else runCatching { parseHomeShelves(root) }.getOrDefault(emptyList())
    }

    /**
     * Fetches the default YouTube Music Home page: native shelves, mood/activity chips,
     * and continuation token for pagination. Reuses the existing shelf parser.
     * Uses the same authenticated/guest handling with automatic fallback to guest mode on auth failure.
     */
    suspend fun fetchHomePage(): HomePage = withContext(Dispatchers.IO) {
        val isAuth = ytAuth.connection.value.isConnected
        val root = runCatching {
            browseHome(authenticated = isAuth)
        }.recoverCatching { error ->
            if (isAuth) browseHome(authenticated = false) else throw error
        }.getOrNull()

        if (root == null) return@withContext HomePage()

        val shelves = runCatching { parseHomeShelves(root) }.getOrDefault(emptyList())
        val chips = runCatching { parseHomeChips(root) }.getOrDefault(emptyList())
        val continuationToken = runCatching { parseHomeContinuationToken(root) }.getOrNull()
        val backgroundUrl = runCatching { parseBackgroundHeroUrl(root) }.getOrNull()

        HomePage(
            shelves = shelves,
            chips = chips,
            continuationToken = continuationToken,
            backgroundUrl = backgroundUrl,
        )
    }

    /**
     * Fetches the next page of YouTube Music Home carousel shelves using [token].
     * Returns additional shelves and the next continuation token if available.
     * Preserves authenticated context with fallback to guest mode on auth failure.
     */
    suspend fun fetchHomeContinuation(token: String): HomePage = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext HomePage()
        val isAuth = ytAuth.connection.value.isConnected
        val root = runCatching {
            browseContinuation(token, authenticated = isAuth)
        }.recoverCatching { error ->
            if (isAuth) browseContinuation(token, authenticated = false) else throw error
        }.getOrNull()

        if (root == null) return@withContext HomePage()

        val shelves = runCatching { parseHomeContinuationShelves(root) }.getOrDefault(emptyList())
            .ifEmpty { runCatching { parseHomeShelves(root) }.getOrDefault(emptyList()) }
        val nextToken = runCatching { parseHomeContinuationToken(root) }.getOrNull()

        HomePage(
            shelves = shelves,
            chips = emptyList(),
            continuationToken = nextToken,
        )
    }

    /**
     * Fetches the YouTube Music Home page filtered by a mood/activity [chip].
     * Passes the dynamic chip params from YTM's response to the browse endpoint.
     * Uses the same authenticated/guest handling with automatic fallback to guest mode on auth failure.
     */
    suspend fun fetchHomeChip(chip: HomeChip): HomePage = withContext(Dispatchers.IO) {
        val browseId = chip.browseId?.takeIf { it.isNotBlank() } ?: YT_HOME_BROWSE_ID
        val params = chip.params?.takeIf { it.isNotBlank() }
        val isAuth = ytAuth.connection.value.isConnected

        val root = runCatching {
            browseRoot(browseId, authenticated = isAuth, params = params)
        }.recoverCatching { error ->
            if (isAuth) browseRoot(browseId, authenticated = false, params = params) else throw error
        }.getOrNull()

        if (root == null) return@withContext HomePage()

        val shelves = runCatching { parseHomeShelves(root) }.getOrDefault(emptyList())
        val continuationToken = runCatching { parseHomeContinuationToken(root) }.getOrNull()
        val backgroundUrl = runCatching { parseBackgroundHeroUrl(root) }.getOrNull()

        HomePage(
            shelves = shelves,
            chips = emptyList(),
            continuationToken = continuationToken,
            backgroundUrl = backgroundUrl,
        )
    }

    /**
     * Returns the per-play `videostatsPlaybackUrl` tracking URL for [videoId]
     * from an AUTHENTICATED `player` response, or null when there is no
     * connected account or the response carries no tracking URL.
     *
     * This mirrors ytmusicapi's `get_song` + `add_history_item` pair: history
     * is registered by GET-ing this URL (see [submitHistoryPlayback]), never
     * by merely fetching the song, resolving its stream, or reading history.
     * The player call MUST be authenticated — per ytmusicapi issue #703 an
     * anonymous player response yields a tracking URL whose ping returns 204
     * yet never lands in history.
     */
    suspend fun fetchHistoryTrackingUrl(videoId: String, account: YtConnection): String? = withContext(Dispatchers.IO) {
        if (!account.isConnected || ytAuth.connection.value != account) return@withContext null
        val config = getWebConfig()
        val root = post(
            url = "$MUSIC_API/player?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, account))
                put("videoId", videoId)
                put("playbackContext", buildJsonObject {
                    put("contentPlaybackContext", buildJsonObject {
                        // Same default signature timestamp used by ytmusicapi's get_song.
                        put("signatureTimestamp", System.currentTimeMillis() / 86_400_000L - 1L)
                    })
                })
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = true,
            authenticatedAccount = account,
            visitorData = config.visitorData,
        )
        root.obj("playbackTracking")?.obj("videostatsPlaybackUrl")?.string("baseUrl")
    }

    /**
     * Registers one listen by GET-ing a [trackingBaseUrl] previously obtained
     * from [fetchHistoryTrackingUrl], mirroring ytmusicapi's
     * `add_history_item` (`ver=2`, `c=WEB_REMIX`, random 16-char `cpn`).
     *
     * @return the HTTP status code. 2xx means YouTube accepted the ping
     *   (204 in practice). Note the upstream caveat (ytmusicapi #703): 204
     *   can also be returned when nothing is recorded, which is why callers
     *   must only submit URLs from authenticated player responses.
     *
     * Privacy: the tracking URL and account cookies are authenticating
     * material — this function never logs them, only the resulting code.
     */
    suspend fun submitHistoryPlayback(trackingBaseUrl: String, cpn: String, account: YtConnection): Int =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            if (!account.isConnected || ytAuth.connection.value != account) {
                throw kotlinx.coroutines.CancellationException("YouTube account changed")
            }
            val base = trackingBaseUrl.toHttpUrlOrNull()
                ?: throw IOException("Invalid history tracking URL")
            require(base.isHttps && (base.host == "youtube.com" || base.host.endsWith(".youtube.com"))) {
                "Unexpected history tracking host"
            }
            val url = base.newBuilder()
                .setQueryParameter("ver", "2")
                .setQueryParameter("c", "WEB_REMIX")
                .setQueryParameter("cpn", cpn)
                .build()
            val builder = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", YOUTUBE_MUSIC_ORIGIN)
                .header("X-Origin", YOUTUBE_MUSIC_ORIGIN)
                .header("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
            // Same account surface as every other authenticated call: the
            // ping is attributed to whoever owns these cookies.
            ytAuth.cookieHeaderValue(account)?.let { builder.header("Cookie", it) }
            ytAuth.authorizationHeaderValue(account = account)?.let { builder.header("Authorization", it) }
            val historyPageId = account.pageId.takeIf { it.isNotBlank() }
            if (historyPageId != null) {
                builder.header("X-Goog-PageId", historyPageId)
                builder.header("X-Goog-AuthUser", (account.authUserIndex ?: 0).toString())
            } else {
                account.authUserIndex?.let { builder.header("X-Goog-AuthUser", it.toString()) }
            }
            webConfig?.visitorData?.takeIf { isValidVisitorData(it) }?.let { builder.header("X-Goog-Visitor-Id", it) }
            val call = innerTubeClient.newCall(builder.build())
            call.timeout().timeout(HISTORY_PING_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        response.use {
                            if (continuation.isActive) continuation.resume(it.code)
                        }
                    }
                })
            }
        }

    /** One feed load asks for FEmusic_home three or four times at once (mixes, songs,
     *  shelves, taste feed). They join the request already in flight instead of each
     *  downloading and parsing the same page. A waiter that is cancelled leaves it to the others. */
    internal suspend fun browseHome(
        authenticated: Boolean,
        account: YtConnection? = if (authenticated) ytAuth.connection.value else null,
    ): JsonObject {
        val activeAccount = if (authenticated) (account ?: ytAuth.connection.value) else null
        val key = if (authenticated && activeAccount != null) "auth:${activeAccount.accountScopeKey()}" else "anon"
        return homeBrowses.computeIfAbsent(key) {
            apiScope.async(start = CoroutineStart.LAZY) {
                browseRoot(YT_HOME_BROWSE_ID, authenticated = authenticated, account = activeAccount)
            }.also { request -> request.invokeOnCompletion { homeBrowses.remove(key, request) } }
        }.also { it.start() }.await()
    }

    /** Authenticated or anonymous browse root request. */
    internal suspend fun browseRoot(
        browseId: String,
        authenticated: Boolean,
        params: String? = null,
        account: YtConnection? = null,
        checkAccountMatch: Boolean = true,
    ): JsonObject {
        var config = getWebConfig()
        val activeAccount = if (authenticated) (account ?: ytAuth.connection.value) else null
        suspend fun executeBrowse(cfg: WebConfig): JsonObject {
            val ctx = if (activeAccount != null) {
                authenticatedContext("WEB_REMIX", cfg.clientVersion, cfg.visitorData, activeAccount)
            } else {
                context("WEB_REMIX", cfg.clientVersion, cfg.visitorData)
            }
            return post(
                url = "$MUSIC_API/browse?key=${cfg.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", ctx)
                    put("browseId", browseId)
                    params?.takeIf { it.isNotBlank() }?.let { put("params", it) }
                },
                clientName = "WEB_REMIX",
                clientVersion = cfg.clientVersion,
                userAgent = WEB_USER_AGENT,
                authenticated = authenticated,
                authenticatedAccount = activeAccount,
                checkAccountMatch = checkAccountMatch,
            )
        }
        var root = try {
            executeBrowse(config)
        } catch (e: InnerTubeHttpException) {
            if (e.responseCode == 400 || e.responseCode == 403) {
                webConfig = null
                val fresh = fetchFreshVisitorData()
                if (!fresh.isNullOrBlank()) {
                    config = WebConfig(FALLBACK_WEB_KEY, FALLBACK_WEB_VERSION, fresh)
                    webConfig = config
                    executeBrowse(config)
                } else throw e
            } else throw e
        }
        val contents = root.obj("contents")
        if (contents == null || contents.isEmpty()) {
            webConfig = null
            val fresh = fetchFreshVisitorData()
            if (!fresh.isNullOrBlank()) {
                config = WebConfig(FALLBACK_WEB_KEY, FALLBACK_WEB_VERSION, fresh)
                webConfig = config
                root = runCatching { executeBrowse(config) }.getOrDefault(root)
            }
        }
        return root
    }

    internal suspend fun browseContinuation(
        token: String,
        authenticated: Boolean,
        account: YtConnection? = null,
    ): JsonObject {
        val config = getWebConfig()
        val activeAccount = if (authenticated) (account ?: ytAuth.connection.value) else null
        val ctx = if (activeAccount != null) {
            authenticatedContext("WEB_REMIX", config.clientVersion, config.visitorData, activeAccount)
        } else {
            context("WEB_REMIX", config.clientVersion, config.visitorData)
        }
        return post(
            url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", ctx)
                put("continuation", token)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = authenticated,
            authenticatedAccount = activeAccount,
        )
    }

    /** Only playlist rows and their continuation, excluding recommendation shelves. */
    internal fun playlistTrackContainers(root: JsonElement): List<JsonElement> {
        // One walk, not four: liked-songs sync parses dozens of large pages right after launch.
        val shelves = collectObjects(
            root,
            listOf("musicPlaylistShelfRenderer", "musicPlaylistShelfContinuation", "playlistVideoListRenderer", "playlistVideoListContinuation"),
        )
        val validShelves = shelves.filterNot(::isSuggestionShelf)
        if (validShelves.isNotEmpty()) return validShelves

        val musicShelves = mutableListOf<JsonObject>()
        collectObjects(root, "musicShelfRenderer", musicShelves)
        val validMusicShelves = musicShelves.filterNot(::isSuggestionShelf).filter { parseSongRenderers(it).isNotEmpty() }
        if (validMusicShelves.isNotEmpty()) return validMusicShelves

        val continuations = root.obj("continuationContents")
        continuations?.obj("musicShelfContinuation")?.takeUnless(::isSuggestionShelf)?.let { return listOf(it) }
        return listOf("onResponseReceivedActions", "onResponseReceivedEndpoints", "onResponseReceivedCommands")
            .flatMap { key -> root.array(key).orEmpty() }
            .mapNotNull { action ->
                val continuationAction = action.obj("appendContinuationItemsAction") ?: action.obj("reloadContinuationItemsCommand")
                val targetId = continuationAction?.string("targetId").orEmpty()
                if (targetId.contains("suggestion", ignoreCase = true)) return@mapNotNull null
                val continuationItems = continuationAction?.array("continuationItems") ?: return@mapNotNull null
                val renderers = mutableListOf<JsonObject>()
                collectObjects(continuationItems, "musicResponsiveListItemRenderer", renderers)
                if (renderers.isNotEmpty() && renderers.all(::isSuggestionItem)) {
                    null
                } else {
                    continuationItems
                }
            }
    }


    /** A finished track shelf must not continue into the playlist's recommendations. */
    internal fun playlistPageContinuationToken(root: JsonElement): String? =
        playlistTrackContainers(root).firstNotNullOfOrNull(::playlistTrackContinuationToken)

    /** Known empty/unavailable final pages are exhausted, rather than failed reads. */
    internal fun isFinalPlaylistContinuation(root: JsonElement): Boolean {
        val containers = playlistTrackContainers(root)
        if (containers.isEmpty() || containers.any { playlistTrackContinuationToken(it) != null }) return false
        return containers.all { container ->
            val rows = (container as? JsonArray) ?: container.array("contents") ?: return@all false
            rows.all { item ->
                val row = item.obj("musicResponsiveListItemRenderer")
                    ?: item.obj("playlistVideoRenderer")
                row != null && (row.string("isPlayable") == "false" ||
                    row.string("displayPolicy") == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT" ||
                    row.obj("unplayableText") != null)
            }
        }
    }

    internal fun playlistTrackContinuationToken(container: JsonElement): String? {
        val contents = (container as? JsonArray) ?: container.array("contents")
        if (contents != null) {
            for (i in contents.indices.reversed()) {
                val item = contents[i].asObject() ?: continue
                val continuationItem = item.obj("continuationItemRenderer") ?: continue
                val commands = mutableListOf<JsonObject>()
                collectObjects(continuationItem, "continuationCommand", commands)
                commands.firstNotNullOfOrNull { command ->
                    command.string("token")?.takeIf(String::isNotBlank)
                }?.let { return it }
                val nextData = mutableListOf<JsonObject>()
                collectObjects(continuationItem, "nextContinuationData", nextData)
                nextData.firstNotNullOfOrNull {
                    it.string("continuation")?.takeIf(String::isNotBlank)
                }?.let { return it }
            }
        }
        val commands = mutableListOf<JsonObject>()
        collectObjects(container, "continuationCommand", commands)
        commands.firstNotNullOfOrNull { command ->
            command.string("token")?.takeIf(String::isNotBlank)
        }?.let { return it }

        val continuations = mutableListOf<JsonObject>()
        collectObjects(container, "nextContinuationData", continuations)
        return continuations.firstNotNullOfOrNull {
            it.string("continuation")?.takeIf(String::isNotBlank)
        }
    }

    /** First continuation token anywhere in the tree (grid/list fallbacks). */
    internal fun genericContinuationToken(root: JsonElement): String? {
        val commands = mutableListOf<JsonObject>()
        collectObjects(root, "continuationCommand", commands)
        commands.firstNotNullOfOrNull { cmd ->
            cmd.string("token")?.takeIf(String::isNotBlank)
        }?.let { return it }

        val legacyItems = mutableListOf<JsonObject>()
        collectObjects(root, "nextContinuationData", legacyItems)
        return legacyItems.firstNotNullOfOrNull { it.string("continuation")?.takeIf(String::isNotBlank) }
    }

    /** Extracts radio continuation token (checks nextRadioContinuationData, nextContinuationData, and continuationCommand). */
    internal fun extractRadioContinuationToken(root: JsonElement): String? {
        val radioItems = mutableListOf<JsonObject>()
        collectObjects(root, "nextRadioContinuationData", radioItems)
        radioItems.firstNotNullOfOrNull { it.string("continuation")?.takeIf(String::isNotBlank) }?.let { return it }

        val legacyItems = mutableListOf<JsonObject>()
        collectObjects(root, "nextContinuationData", legacyItems)
        legacyItems.firstNotNullOfOrNull { it.string("continuation")?.takeIf(String::isNotBlank) }?.let { return it }

        val commands = mutableListOf<JsonObject>()
        collectObjects(root, "continuationCommand", commands)
        return commands.firstNotNullOfOrNull { it.string("token")?.takeIf(String::isNotBlank) }
    }

    /** Extracts automix playlist ID from automixPreviewVideoRenderer if present. */
    internal fun extractAutomixPlaylistId(root: JsonElement): String? {
        val automixList = mutableListOf<JsonObject>()
        collectObjects(root, "automixPreviewVideoRenderer", automixList)
        return automixList.firstNotNullOfOrNull { renderer ->
            renderer.obj("content")
                ?.obj("automixPlaylistVideoRenderer")
                ?.obj("navigationEndpoint")
                ?.obj("watchPlaylistEndpoint")
                ?.string("playlistId")
                ?.takeIf(String::isNotBlank)
        }
    }

    internal fun extractSetVideoId(renderer: JsonObject): String? {
        (renderer["setVideoId"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)?.let { return it }
        renderer.obj("playlistItemData")?.let { data ->
            (data.string("playlistSetVideoId") ?: data.string("videoSetVideoId") ?: data.string("setVideoId"))
                ?.takeIf(String::isNotBlank)?.let { return it }
        }
        val editEndpoints = mutableListOf<JsonObject>()
        collectObjects(renderer, "playlistEditEndpoint", editEndpoints)
        for (ep in editEndpoints) {
            val actions = ep.array("actions") ?: continue
            for (action in actions) {
                val actObj = action.asObject() ?: continue
                val svId = actObj.string("setVideoId")
                if (!svId.isNullOrBlank()) return svId
            }
        }
        return findString(renderer, "setVideoId") ?: findString(renderer, "playlistSetVideoId")
    }

    suspend fun searchSongs(
        query: String,
        limit: Int = 30,
        prefetchStreams: Boolean = false,
    ): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        var config = getWebConfig()
        suspend fun runSearch(params: String?): List<YouTubeMusicTrack> {
            val body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("query", query.trim())
                if (params != null) put("params", params)
            }
            val root = post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = body,
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
            return parseSongRenderers(root)
        }
        var filtered = runCatching { runSearch("EgWKAQIIAWoKEAkQBRAKEAMQBA==") }.getOrDefault(emptyList())
        // Unfiltered POST only when the filtered search came back empty (rare miss).
        var results = if (filtered.isEmpty()) {
            runCatching { runSearch(null) }.getOrDefault(emptyList())
        } else {
            filtered
        }
        if (results.isEmpty()) {
            webConfig = null
            val freshVisitor = fetchFreshVisitorData()
            if (isValidVisitorData(freshVisitor)) {
                config = WebConfig(FALLBACK_WEB_KEY, FALLBACK_WEB_VERSION, freshVisitor)
                webConfig = config
                filtered = runCatching { runSearch("EgWKAQIIAWoKEAkQBRAKEAMQBA==") }.getOrDefault(emptyList())
                results = if (filtered.isEmpty()) {
                    runCatching { runSearch(null) }.getOrDefault(emptyList())
                } else {
                    filtered
                }
            }
        }
        val candidates = if (results.isNotEmpty()) {
            results
        } else {
            // Fallback: in regions or on networks where YouTube Music (WEB_REMIX) is blocked/restricted,
            // query YouTube's standard web endpoint using the WEB client.
            runCatching {
                val body = buildJsonObject {
                    put("context", context("WEB", "2.20261011.05.00", null))
                    put("query", query.trim())
                }
                val root = post(
                    url = "$YOUTUBE_API/search?key=AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU&prettyPrint=false",
                    body = body,
                    clientName = "WEB",
                    clientVersion = "2.20261011.05.00",
                    userAgent = WEB_USER_AGENT,
                    origin = YOUTUBE_ORIGIN,
                    referer = "$YOUTUBE_ORIGIN/",
                    callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
                )
                parseSongRenderers(root)
            }.getOrDefault(emptyList())
        }

        val finalResults = candidates
            .distinctBy { it.videoId }
            .filter { it.videoId.isNotBlank() }
            .let { tracks ->
                // YTM already ranked the Songs filter: re-sorting sank new songs whose row has no
                // album yet. Only the unfiltered fallback mixes in videos that need demoting.
                if (filtered.isNotEmpty()) tracks else tracks.sortedByDescending {
                    (if (com.lastwave.app.data.artwork.ArtworkNormalizer.isYtMusicThumbnail(it.artworkUrl)) 2 else 0) +
                        (if (!it.album.isNullOrBlank()) 1 else 0)
                }
            }
            .take(limit)
        if (prefetchStreams) finalResults.take(2).forEach { prefetchStream(it.videoId) }
        finalResults
    }

    /**
     * Unfiltered YouTube Music search (mixed songs + official uploads/videos),
     * matching LastWave-Desktop's search_mixed() when Songs-only search returns
     * wrong covers/remixes or misses the upload.
     */
    suspend fun searchMixed(
        query: String,
        limit: Int = 20,
    ): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val config = getWebConfig()
        val ytMusic = runCatching {
            val body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("query", query.trim())
            }
            val root = post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = body,
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
            parseSongRenderers(root)
        }.getOrDefault(emptyList())
        val items = if (ytMusic.isNotEmpty()) ytMusic else runCatching {
            val body = buildJsonObject {
                put("context", context("WEB", "2.20261011.05.00", null))
                put("query", query.trim())
            }
            val root = post(
                url = "$YOUTUBE_API/search?key=AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU&prettyPrint=false",
                body = body,
                clientName = "WEB",
                clientVersion = "2.20261011.05.00",
                userAgent = WEB_USER_AGENT,
                origin = YOUTUBE_ORIGIN,
                referer = "$YOUTUBE_ORIGIN/",
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
            parseSongRenderers(root)
        }.getOrDefault(emptyList())
        items.distinctBy { it.videoId }.filter { it.videoId.isNotBlank() }.take(limit)
    }

    suspend fun fetchPodcastHome(): List<PodcastShelf> = withContext(Dispatchers.IO) {
        val root = podcastBrowseRoot(PODCASTS_BROWSE_ID)
        PodcastParser.parseHome(root)
    }

    suspend fun fetchPodcastShow(showId: String): PodcastShowPage? = withContext(Dispatchers.IO) {
        if (showId.isBlank()) return@withContext null
        val root = podcastBrowseRoot(showId)
        PodcastParser.parseShow(root, showId)
    }

    suspend fun fetchPodcastShowContinuation(
        showId: String,
        continuation: String,
        showTitle: String? = null,
    ): PodcastEpisodePage = withContext(Dispatchers.IO) {
        if (showId.isBlank() || continuation.isBlank()) {
            return@withContext PodcastEpisodePage(episodes = emptyList())
        }
        val root = podcastBrowseContinuation(continuation)
        PodcastParser.parseEpisodeContinuation(root, showId = showId, showTitle = showTitle)
    }

    suspend fun searchPodcastEpisodes(query: String, limit: Int = 30): List<PodcastEpisode> =
        withContext(Dispatchers.IO) {
            if (query.isBlank() || limit <= 0) return@withContext emptyList()
            val config = getWebConfig()
            suspend fun runSearch(params: String?): JsonObject = post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("query", query.trim())
                    if (params != null) put("params", params)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )

            val cachedFilter = podcastEpisodesFilter
            val filteredRoot = runCatching {
                runSearch(cachedFilter ?: PODCAST_EPISODES_SEARCH_FILTER)
            }.getOrNull()
            // The Episodes filter already restricts the rows to episodes, so no
            // podcast marker is required for them.
            var episodes = filteredRoot
                ?.let { PodcastParser.parseEpisodeSearch(it, requirePodcastMarker = false) }
                .orEmpty()

            if (episodes.isEmpty()) {
                val unfilteredRoot = runCatching { runSearch(null) }.getOrNull()
                val discoveredFilter = unfilteredRoot?.let(PodcastParser::episodeSearchParams)
                    ?.takeIf { it.isNotBlank() && it != cachedFilter }
                if (discoveredFilter != null) {
                    val retried = runCatching { runSearch(discoveredFilter) }.getOrNull()
                    val parsed = retried
                        ?.let { PodcastParser.parseEpisodeSearch(it, requirePodcastMarker = false) }
                        .orEmpty()
                    if (parsed.isNotEmpty()) {
                        podcastEpisodesFilter = discoveredFilter
                        episodes = parsed
                    }
                }
                if (episodes.isEmpty()) {
                    // No filter token available: only keep rows that are
                    // explicitly podcasts.
                    episodes = unfilteredRoot
                        ?.let { PodcastParser.parseEpisodeSearch(it, requirePodcastMarker = true) }
                        .orEmpty()
                }
            }

            episodes.distinctBy { it.videoId }.take(limit)
        }

    private suspend fun podcastBrowseRoot(browseId: String): JsonObject {
        val connected = ytAuth.connection.value.isConnected
        return runCatching { browseRoot(browseId, connected) }.getOrElse { error ->
            if (connected) browseRoot(browseId, false) else throw error
        }
    }

    private suspend fun podcastBrowseContinuation(token: String): JsonObject {
        val connected = ytAuth.connection.value.isConnected
        return runCatching { browseContinuation(token, connected) }.getOrElse { error ->
            if (connected) browseContinuation(token, false) else throw error
        }
    }

    /** Anonymous YouTube Music radio for a seed video. This intentionally
     * stays cookie-free so related-song playlists work without an account. */
    suspend fun fetchRelatedSongs(
        videoId: String,
        limit: Int = 30,
        prefetchStreams: Boolean = false,
    ): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || limit <= 0) return@withContext emptyList()
        val config = getWebConfig()
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("params", "wAEB")
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        val results = parseSongRenderers(root)
            .filterNot { it.videoId == videoId }
            .take(limit)
        if (prefetchStreams) results.take(2).forEach { prefetchStream(it.videoId) }
        results
    }

    /**
     * Fetches YouTube Music's native radio for a seed videoId (`playlistId = RDAMVM<videoId>`).
     * Returns the tracks in exact YouTube Music order, pagination continuation token, and automix playlistId.
     * Works for both authenticated users and guests.
     */
    suspend fun fetchRadio(
        videoId: String,
    ): YtRadioResult = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext YtRadioResult(emptyList())
        val config = getWebConfig()
        val isAuth = ytAuth.connection.value.isConnected
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData, authenticated = isAuth))
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("params", "wAEB")
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = isAuth,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        parseRadioResponse(root)
    }

    /**
     * Requests the next page of YouTube Music radio tracks using a continuation token.
     * Returns the next batch of tracks and the next continuation token.
     */
    suspend fun fetchRadioContinuation(
        continuationToken: String,
    ): YtRadioResult = withContext(Dispatchers.IO) {
        if (continuationToken.isBlank()) return@withContext YtRadioResult(emptyList())
        val config = getWebConfig()
        val isAuth = ytAuth.connection.value.isConnected
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData, authenticated = isAuth))
                put("continuation", continuationToken)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = isAuth,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        parseRadioResponse(root)
    }

    /**
     * Follows an automix radio playlist ID (e.g. from automixPreviewVideoRenderer)
     * to continue seamless radio playback when no continuation token exists.
     */
    suspend fun fetchRadioByPlaylistId(
        playlistId: String,
    ): YtRadioResult = withContext(Dispatchers.IO) {
        if (playlistId.isBlank()) return@withContext YtRadioResult(emptyList())
        val config = getWebConfig()
        val isAuth = ytAuth.connection.value.isConnected
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData, authenticated = isAuth))
                put("playlistId", playlistId)
                put("params", "wAEB")
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            authenticated = isAuth,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        parseRadioResponse(root)
    }

    suspend fun searchArtists(query: String, limit: Int = 30): List<YouTubeMusicEntity> =
        searchEntities(query, YouTubeMusicEntityKind.ARTIST, ARTIST_SEARCH_FILTER, limit)

    suspend fun searchAlbums(query: String, limit: Int = 30): List<YouTubeMusicEntity> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val direct = searchEntities(trimmed, YouTubeMusicEntityKind.ALBUM, ALBUM_SEARCH_FILTER, limit)
        if (direct.isNotEmpty()) return direct

        val fallback = searchEntitiesFallback(trimmed, YouTubeMusicEntityKind.ALBUM, limit)
        if (fallback.isNotEmpty()) return fallback

        if (!trimmed.lowercase().contains("album")) {
            val albumQuery = searchEntitiesFallback("$trimmed album", YouTubeMusicEntityKind.ALBUM, limit)
            if (albumQuery.isNotEmpty()) return albumQuery
        }
        return emptyList()
    }

    suspend fun searchPodcasts(query: String, limit: Int = 30): List<PodcastEpisode> =
        searchPodcastEpisodes(query, limit)

    // Metrolist / InnerTubeX sends both URL parameters and omits the initial query and filter on later pages.
    private suspend fun requestVideoSearch(config: WebConfig, query: String, continuation: String? = null): JsonObject {
        val url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false"
        return post(
            url = if (continuation == null) url else url.toHttpUrl().newBuilder()
                .addQueryParameter("continuation", continuation)
                .addQueryParameter("ctoken", continuation)
                .build().toString(),
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                if (continuation == null) {
                    put("query", query.trim())
                    put("params", VIDEO_SEARCH_FILTER)
                }
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
        )
    }

    internal suspend fun searchVideoPage(
        query: String,
        continuation: String?,
    ): Pair<List<YouTubeMusicTrack>, String?> = withContext(Dispatchers.IO) {
        // Keep creator uploads in YTM order, separate from official-video matching.
        parseVideoSearchPage(requestVideoSearch(getWebConfig(), query, continuation))
    }

    internal fun parseVideoSearchPage(root: JsonObject): Pair<List<YouTubeMusicTrack>, String?> {
        if (root.obj("error") != null) throw IOException("Video search failed")
        val shelves = collectObjects(
            root,
            listOf("musicShelfRenderer", "musicShelfContinuation", "musicCarouselShelfRenderer",
                "appendContinuationItemsAction", "reloadContinuationItemsCommand"),
        ).ifEmpty { listOf(root) }
        val tracks = shelves.flatMap(::parseHomeFeedSongs).distinctBy { it.videoId }
        return tracks to shelves.asReversed().firstNotNullOfOrNull(::genericContinuationToken)
    }

    suspend fun searchVideos(
        query: String,
        limit: Int = 10,
    ): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val config = getWebConfig()
        val root = runCatching { requestVideoSearch(config, query) }.getOrNull()
        val items = root?.let { parseSongRenderers(it) }.orEmpty()
        // Music search can be dominated by lyric/audio uploads and reposts. Also
        // query regular YouTube so an official channel video can still surface.
        val fallbackRoot = runCatching {
            post(
                url = "$YOUTUBE_API/search?key=AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB", "2.20261011.05.00", null))
                    put("query", "$query official video")
                },
                clientName = "WEB",
                clientVersion = "2.20261011.05.00",
                userAgent = WEB_USER_AGENT,
                origin = YOUTUBE_ORIGIN,
                referer = "$YOUTUBE_ORIGIN/",
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
        }.getOrNull()

        val webItems = fallbackRoot?.let(::parseSongRenderers).orEmpty()
        (items + webItems).distinctBy { it.videoId }.filter { it.videoId.isNotBlank() }.take(limit * 2)
    }

    /**
     * Resolves the official music video (OMV) counterpart linked to an audio track (ATV)
     * by querying YouTube Music's /next endpoint (Metrolist / official YTM counterpart lookup).
     */
    suspend fun findCounterpartVideoId(videoId: String, playlistId: String? = null): String? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val config = getWebConfig()
        val isAuth = ytAuth.connection.value.isConnected
        val root = runCatching {
            post(
                url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData, authenticated = isAuth))
                    put("videoId", videoId)
                    if (!playlistId.isNullOrBlank()) {
                        put("playlistId", playlistId)
                    }
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
                callTimeoutMs = SEARCH_REQUEST_TIMEOUT_MS,
            )
        }.getOrNull() ?: return@withContext null

        fun musicVideoType(renderer: JsonObject?): String? = renderer?.obj("navigationEndpoint")
            ?.obj("watchEndpoint")
            ?.obj("watchEndpointMusicSupportedConfigs")
            ?.obj("watchEndpointMusicConfig")
            ?.string("musicVideoType")

        fun rendererId(renderer: JsonObject?): String? = renderer?.string("videoId")
            ?: renderer?.obj("navigationEndpoint")?.obj("watchEndpoint")?.string("videoId")

        // Only an official video is trusted as is. A user upload (gameplay, edits)
        // goes through the official search, and stays the fallback if that finds nothing.
        val currentEndpoint = root.asObject()?.obj("currentVideoEndpoint")?.obj("watchEndpoint")
        val currentType = currentEndpoint
            ?.obj("watchEndpointMusicSupportedConfigs")
            ?.obj("watchEndpointMusicConfig")
            ?.string("musicVideoType")
        if (currentType == MUSIC_VIDEO_TYPE_OMV) {
            return@withContext videoId
        }

        // The response also holds the autoplay queue. Only the wrapper for this
        // track counts; any other wrapper's video belongs to a different song.
        val wrappers = mutableListOf<JsonObject>()
        collectObjects(root, "playlistPanelVideoWrapperRenderer", wrappers)
        for (wrapper in wrappers) {
            val primary = wrapper.obj("primaryRenderer")?.obj("playlistPanelVideoRenderer")
            val counterparts = wrapper.array("counterpart").orEmpty().mapNotNull {
                it.asObject()?.obj("counterpartRenderer")?.obj("playlistPanelVideoRenderer")
            }
            val primaryId = rendererId(primary)
            if (primaryId != videoId && counterparts.none { rendererId(it) == videoId }) continue

            if (!primaryId.isNullOrBlank() && musicVideoType(primary) == MUSIC_VIDEO_TYPE_OMV) {
                return@withContext primaryId
            }
            for (counterpart in counterparts) {
                val counterpartId = rendererId(counterpart)
                if (!counterpartId.isNullOrBlank() && musicVideoType(counterpart) == MUSIC_VIDEO_TYPE_OMV) {
                    return@withContext counterpartId
                }
            }
        }
        null
    }

    /** Which artist shelf a localized heading refers to. */
    private enum class ArtistShelf { ALBUMS, SINGLES, OTHER }

    /**
     * Classifies an artist shelf heading without assuming English.
     *
     * YouTube Music localizes these headings to the request's `hl` (which
     * follows the app language), so `contains("album")` breaks for every
     * translated locale. Each entry below is the heading stem YouTube uses in
     * that language; accents are folded before matching so "Albümler" is
     * tested as "albumler".
     *
     * Order matters: "Single'lar" must win over a generic album word, so the
     * single/EP check runs first.
     */
    private fun classifyArtistShelf(heading: String): ArtistShelf {
        if (heading.isBlank()) return ArtistShelf.OTHER
        val h = heading.lowercase()
            .replace('ı', 'i').replace('İ', 'i')
            .replace('ü', 'u').replace('ö', 'o').replace('ç', 'c')
            .replace('ş', 's').replace('ğ', 'g')
            .replace('ä', 'a').replace('á', 'a').replace('é', 'e').replace('è', 'e')
            .replace('ñ', 'n').replace('å', 'a').replace('ø', 'o')

        // Singles / EPs first — "single" also appears in some album headings.
        // "EP" is matched as a whole word: a bare "ep" substring would also
        // hit headings like "Reprise" or "Sleep", mis-filing albums.
        val singleMarkers = listOf(
            "single",               // en, it, es, pt, fr, nl, tr, de
            "tekli",                // tr: "Tekliler"
            "sinxelo", "sencillo",  // pt, es
            "singiel",              // pl
            "singel",               // sv/no/da
            "сингл",                // ru, uk
            "シングル", "싱글",       // ja, ko
            "单曲", "單曲",          // zh: the heading also says "mini album"
            "ईपी",                  // hi: the rest of the heading reads "songs"
            "a-side", "b-side",
        )
        if (singleMarkers.any { h.contains(it) } || EP_MARKER.containsMatchIn(h)) {
            return ArtistShelf.SINGLES
        }

        val albumMarkers = listOf(
            "album",        // en, de, fr, es, pt, it, nl, pl, tr, id, sv
            "alben",        // de
            "albumes",      // es
            "albuns",       // pt
            "albumy",       // pl
            "albumi",       // fi / it plural
            "albom",        // ru transliteration
            "альбом",       // ru
            "アルバム",      // ja
            "앨범",          // ko
            "专辑", "專輯",  // zh
            "ألبوم",        // ar
            "एल्बम", "एल्बम्स", // hi
        )
        if (albumMarkers.any { h.contains(it) }) return ArtistShelf.ALBUMS

        return ArtistShelf.OTHER
    }

    /** Loads and parses full artist details including top songs, albums, singles, and similar artists. */
    suspend fun fetchArtistPage(
        browseId: String,
        artistNameFallback: String = "",
        onLoaded: (com.lastwave.app.data.model.ArtistPageData) -> Unit = {},
        /** Follow the Albums / Singles & EPs "more" pages for every release
         *  (artist screen). Off for callers that only need a preview (feed). */
        includeFullDiscography: Boolean = false,
        // Background checks read only the overview's credited shelves, never
        // the "more" tracks or recommendations on an unrecognized shelf.
        releasesOnly: Boolean = false,
    ): com.lastwave.app.data.model.ArtistPageData? = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext null
        val config = getWebConfig()
        val root = runCatching {
            post(
                url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("browseId", browseId)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
            )
        }.getOrNull() ?: return@withContext null

        val header = root.obj("header")?.obj("musicVisualHeaderRenderer")
            ?: root.obj("header")?.obj("musicImmersiveHeaderRenderer")
            ?: root.obj("header")?.obj("musicHeaderRenderer")

        val rawTitle = header?.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?.ifBlank { null }
            ?: header?.string("title")
            ?: artistNameFallback.ifBlank { "Artist" }
        val title = com.lastwave.app.util.ArtistHelper.primaryArtist(rawTitle).trim().ifBlank { rawTitle }

        val subscriberText = header?.obj("subscriptionButton")?.obj("subscribeButtonRenderer")?.obj("subscriberCountText")?.array("runs")
            ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?: header?.obj("subtitle")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?: header?.obj("straplineTextOne")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }

        val descRuns = header?.obj("description")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }

        val bannerThumbs = header?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
            ?: header?.obj("thumbnail")?.array("thumbnails")
        val avatarThumbs = header?.obj("foregroundThumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
            ?: bannerThumbs

        val artworkUrl = avatarThumbs?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()
            ?: header?.let(::extractThumbnailsUrl)
        val bannerUrl = bannerThumbs?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()
            ?: artworkUrl

        val shelves = mutableListOf<JsonObject>()
        collectObjects(root, "musicShelfRenderer", shelves)
        collectObjects(root, "musicCarouselShelfRenderer", shelves)

        var topSongs = emptyList<com.lastwave.app.playback.PlayableTrack>()
        val albums = mutableListOf<com.lastwave.app.data.model.ArtistAlbumItem>()
        val singles = mutableListOf<com.lastwave.app.data.model.ArtistAlbumItem>()
        val similarArtists = mutableListOf<com.lastwave.app.data.model.ArtistSummaryItem>()
        // The overview carousels only embed a preview (~10-15 releases); the
        // shelf's "more" endpoint opens the complete discography grid.
        var albumsMore: JsonObject? = null
        var singlesMore: JsonObject? = null

        for (shelf in shelves) {
            val heading = shelf.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?: shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?: ""

            val normalizedHeading = heading.lowercase()
                .replace('ı', 'i').replace('ü', 'u').replace('ö', 'o')
                .replace('ç', 'c').replace('ş', 's').replace('ğ', 'g')

            when {
                classifyArtistShelf(heading) == ArtistShelf.OTHER && (normalizedHeading.contains("song") || normalizedHeading.contains("track") ||
                    normalizedHeading.contains("sarki") || normalizedHeading.contains("parca") ||
                    normalizedHeading.contains("musique") || normalizedHeading.contains("cancion") ||
                    normalizedHeading.contains("canzone") || normalizedHeading.contains("cancoes") ||
                    normalizedHeading.contains("titel") || normalizedHeading.contains("lieder") ||
                    normalizedHeading.contains("песн") || normalizedHeading.contains("曲") ||
                    normalizedHeading.contains("노래") || normalizedHeading.contains("歌曲") ||
                    normalizedHeading.contains("أغني") || normalizedHeading.contains("गाने")) -> {
                    if (topSongs.isEmpty()) {
                        val parsed = parseSongRenderers(shelf)
                        val previewTracks = parsed.map { track ->
                            com.lastwave.app.playback.PlayableTrack(
                                title = track.title,
                                artist = track.artist.takeUnless { it == "Unknown artist" } ?: title,
                                album = track.album,
                                artworkUrl = track.artworkUrl ?: artworkUrl,
                                videoId = track.videoId,
                                durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                                isExplicit = track.isExplicit,
                            )
                        }

                        if (previewTracks.isNotEmpty()) {
                            onLoaded(com.lastwave.app.data.model.ArtistPageData(
                                name = title,
                                browseId = browseId,
                                artworkUrl = artworkUrl,
                                bannerUrl = bannerUrl,
                                topSongs = previewTracks,
                            ))
                        }

                        // YouTube Music artist overview only embeds 5 preview tracks in the initial shelf.
                        // Follow the shelf's "Show all" / "More" endpoint (e.g. VLOLAK... or FEmusic_artist_more_tracks) to get full top tracks.
                        val moreEndpoint = shelf.obj("bottomEndpoint")?.obj("browseEndpoint")
                            ?: shelf.obj("bottomText")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
                            ?: shelf.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
                            ?: shelf.obj("header")?.obj("musicShelfHeaderRenderer")?.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
                            ?: shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("moreContentButton")?.obj("buttonRenderer")?.obj("navigationEndpoint")?.obj("browseEndpoint")

                        val moreBrowseId = moreEndpoint?.string("browseId")
                        val moreParams = moreEndpoint?.string("params")

                        val fullTracks = if (!releasesOnly && !moreBrowseId.isNullOrBlank()) {
                            runCatching {
                                browseSongs(moreBrowseId, params = moreParams, limit = 1000).map { track ->
                                    com.lastwave.app.playback.PlayableTrack(
                                        title = track.title,
                                        artist = track.artist.takeUnless { it == "Unknown artist" } ?: title,
                                        album = track.album,
                                        artworkUrl = track.artworkUrl ?: artworkUrl,
                                        videoId = track.videoId,
                                        durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                                        isExplicit = track.isExplicit,
                                    )
                                }
                            }.getOrNull()
                        } else null

                        topSongs = if (!fullTracks.isNullOrEmpty()) {
                            fullTracks
                        } else {
                            previewTracks
                        }
                    }
                }
                // YouTube Music renders shelf headings in the request's hl
                // language, so English-only matching silently dropped whole
                // shelves for localized users (e.g. Turkish "Albümler" never
                // matched "album", leaving the Albums row empty while
                // "Single'lar" still matched "single"). Classify by the
                // localized heading table, then fall back to the per-item
                // type so an unknown language can never lose a shelf.
                classifyArtistShelf(heading) == ArtistShelf.ALBUMS -> {
                    albums.addAll(parseAlbumTwoRowItems(shelf, defaultType = "Album"))
                    if (albumsMore == null) albumsMore = artistShelfMoreEndpoint(shelf)
                }
                classifyArtistShelf(heading) == ArtistShelf.SINGLES -> {
                    singles.addAll(parseAlbumTwoRowItems(shelf, defaultType = "Single"))
                    if (singlesMore == null) singlesMore = artistShelfMoreEndpoint(shelf)
                }
                releasesOnly -> Unit
                heading.contains("similar", ignoreCase = true) || heading.contains("fans", ignoreCase = true) || heading.contains("like", ignoreCase = true) -> {
                    similarArtists.addAll(parseArtistTwoRowItems(shelf))
                }
                normalizedHeading.contains("video") || normalizedHeading.contains("live") ||
                    normalizedHeading.contains("episode") || normalizedHeading.contains("clip") -> {
                    // Ignore video / live shelves from albums
                }
                else -> {
                    // Unknown heading (a language the table above doesn't
                    // cover, or a layout rename). Classify by the items
                    // themselves so albums are never silently dropped.
                    val items = parseAlbumTwoRowItems(shelf, defaultType = "")
                    if (items.isEmpty()) {
                        similarArtists.addAll(parseArtistTwoRowItems(shelf))
                    } else {
                        val (singleItems, albumItems) = items.partition { it.type == "Single" }
                        singles.addAll(singleItems)
                        albums.addAll(albumItems)
                        val more = artistShelfMoreEndpoint(shelf)?.takeIf { it.string("browseId")?.startsWith("MPAD") == true }
                        if (albumItems.isEmpty()) singlesMore = singlesMore ?: more else albumsMore = albumsMore ?: more
                    }
                }
            }
        }

        // Fallback: If no top songs shelf was explicitly labelled, try parsing songs from whole root
        if (!releasesOnly && topSongs.isEmpty()) {
            val parsed = parseSongRenderers(root)
            topSongs = parsed.map { track ->
                com.lastwave.app.playback.PlayableTrack(
                    title = track.title,
                    artist = track.artist.takeUnless { it == "Unknown artist" } ?: title,
                    album = track.album,
                    artworkUrl = track.artworkUrl ?: artworkUrl,
                    videoId = track.videoId,
                    durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                    isExplicit = track.isExplicit,
                )
            }
        }

        // Catalog pages do not resolve audio. Playback resolves the selected
        // track and, at most, the next one.

        fun pageData() = com.lastwave.app.data.model.ArtistPageData(
            name = title,
            browseId = browseId,
            artworkUrl = artworkUrl,
            bannerUrl = bannerUrl,
            subscribers = subscriberText?.takeIf(String::isNotBlank),
            bio = descRuns?.takeIf(String::isNotBlank),
            topSongs = topSongs,
            albums = albums.distinctBy { it.browseId.ifBlank { it.title } },
            singles = singles.distinctBy { it.browseId.ifBlank { it.title } },
            similarArtists = similarArtists.distinctBy { it.browseId.ifBlank { it.name } },
        )

        if (!includeFullDiscography || (albumsMore == null && singlesMore == null)) {
            return@withContext pageData()
        }
        // Show the page with the overview previews right away; the complete
        // release lists below then replace them without delaying first paint.
        onLoaded(pageData())

        // Complete Albums / Singles & EPs: follow both "more" endpoints in
        // parallel. Any failure keeps the preview the overview already had.
        val (fullAlbums, fullSingles) = kotlinx.coroutines.coroutineScope {
            val a = async { albumsMore?.let { fetchArtistReleaseGrid(it, "Album") } }
            val b = async { singlesMore?.let { fetchArtistReleaseGrid(it, "Single") } }
            a.await() to b.await()
        }
        if (fullAlbums != null && fullAlbums.size > albums.size) {
            albums.clear()
            albums.addAll(fullAlbums)
        }
        if (fullSingles != null && fullSingles.size > singles.size) {
            singles.clear()
            singles.addAll(fullSingles)
        }

        pageData()
    }

    /** Loads and parses complete album details including ordered tracklist and metadata. */
    suspend fun fetchAlbumPage(browseId: String, albumTitleFallback: String = "", artistFallback: String = ""): com.lastwave.app.data.model.AlbumPageData? = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext null
        val normalizedBrowseId = if (browseId.startsWith("PL") || browseId.startsWith("OLAK")) "VL$browseId" else browseId
        val config = getWebConfig()
        val root = runCatching {
            post(
                url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("browseId", normalizedBrowseId)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
            )
        }.getOrNull() ?: return@withContext null

        val responsiveHeaders = mutableListOf<JsonObject>()
        collectObjects(root, "musicResponsiveHeaderRenderer", responsiveHeaders)
        val header = root.obj("header")?.obj("musicDetailHeaderRenderer")
            ?: root.obj("header")?.obj("musicResponsiveHeaderRenderer")
            ?: root.obj("header")?.obj("musicEditablePlaylistDetailHeaderRenderer")?.obj("header")?.obj("musicResponsiveHeaderRenderer")
            ?: responsiveHeaders.firstOrNull()

        val title = header?.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            ?.ifBlank { null }
            ?: header?.string("title")
            ?: albumTitleFallback.ifBlank { "Album" }

        val subRuns = header?.obj("subtitle")?.array("runs")?.mapNotNull { it.asObject() }.orEmpty()
        val artistRuns = subRuns.filter { it.obj("navigationEndpoint")?.obj("browseEndpoint")?.string("browseId")?.startsWith("UC") == true }
        val allArtists = if (artistRuns.isNotEmpty()) {
            artistRuns.mapNotNull { it.string("text")?.trim() }.filter { it.isNotBlank() }.joinToString(", ")
        } else {
            val facepileName = header?.obj("facepile")?.obj("avatarStackViewModel")?.obj("text")?.string("content")?.trim()
            if (!facepileName.isNullOrBlank()) {
                facepileName
            } else {
                val beforeMeta = com.lastwave.app.util.ArtistHelper.albumArtistFromByline(
                    subRuns.mapNotNull { it.string("text") },
                )
                if (!beforeMeta.isNullOrBlank()) {
                    beforeMeta
                } else {
                    header?.obj("straplineTextOne")?.array("runs")?.mapNotNull { it.asObject()?.string("text") }?.joinToString("")?.trim()?.takeIf { it.isNotBlank() }
                        ?: artistFallback.ifBlank { "Various Artists" }
                }
            }
        }
        val artist = allArtists.ifBlank { artistFallback.ifBlank { "Various Artists" } }
        val artistBrowseId = artistRuns.firstOrNull()?.obj("navigationEndpoint")?.obj("browseEndpoint")?.string("browseId")
            ?: header?.obj("facepile")?.obj("avatarStackViewModel")?.obj("rendererContext")?.obj("commandContext")
                ?.obj("onTap")?.obj("innertubeCommand")?.obj("browseEndpoint")?.string("browseId")

        val releaseYear = subRuns.mapNotNull { it.string("text") }.firstOrNull { it.trim().matches(com.lastwave.app.util.ArtistHelper.YEAR) }
        val releaseType = subRuns.mapNotNull { it.string("text") }
            .firstNotNullOfOrNull { com.lastwave.app.util.ArtistHelper.canonicalReleaseType(it) }

        val secondSubtitleRuns = header?.obj("secondSubtitle")?.array("runs")?.mapNotNull { it.asObject()?.string("text") }.orEmpty()
        val durationText = secondSubtitleRuns.firstOrNull { "min" in it.lowercase() || "hour" in it.lowercase() || "sec" in it.lowercase() }

        val descRuns = header?.obj("description")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }

        val thumbs = header?.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")?.array("thumbnails")
            ?: header?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
            ?: header?.obj("thumbnail")?.array("thumbnails")
        val artworkUrl = thumbs?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()

        val songPages = collectBrowseSongPages(root, limit = 100)
        val tracks = songPages.tracks.map { track ->
            val cleanArtist = track.artist.trim()
            val resolvedArtist = if (com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(cleanArtist) ||
                cleanArtist.isBlank() ||
                cleanArtist.equals("Unknown artist", ignoreCase = true)
            ) {
                artist
            } else {
                cleanArtist
            }
            com.lastwave.app.playback.PlayableTrack(
                title = track.title,
                artist = resolvedArtist,
                album = title,
                artworkUrl = track.artworkUrl ?: artworkUrl,
                videoId = track.videoId,
                durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                isExplicit = track.isExplicit,
            )
        }

        // Catalog pages do not resolve audio. Playback resolves the selected
        // track and, at most, the next one.

        val otherAlbums = mutableListOf<com.lastwave.app.data.model.ArtistAlbumItem>()
        val shelves = mutableListOf<JsonObject>()
        collectObjects(root, "musicCarouselShelfRenderer", shelves)
        for (shelf in shelves) {
            val heading = shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() } ?: ""
            if (classifyArtistShelf(heading) == ArtistShelf.ALBUMS ||
                heading.contains("more by", ignoreCase = true)
            ) {
                otherAlbums.addAll(parseAlbumTwoRowItems(shelf, defaultType = "Album"))
            }
        }

        com.lastwave.app.data.model.AlbumPageData(
            title = title,
            artist = artist,
            artistBrowseId = artistBrowseId,
            browseId = browseId,
            artworkUrl = artworkUrl,
            releaseYear = releaseYear,
            trackCountText = if (songPages.isComplete) "${tracks.size} songs" else null,
            durationText = durationText,
            description = descRuns?.takeIf(String::isNotBlank),
            tracks = tracks,
            otherAlbums = otherAlbums.distinctBy { it.browseId.ifBlank { it.title } },
            releaseType = releaseType,
            playlistId = extractAlbumPlaylistId(root),
        )
    }

    /** "More" / "See all" browse endpoint of an artist overview shelf, if any. */
    private fun artistShelfMoreEndpoint(shelf: JsonObject): JsonObject? =
        shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("moreContentButton")
            ?.obj("buttonRenderer")?.obj("navigationEndpoint")?.obj("browseEndpoint")
            ?: shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("title")?.array("runs")
                ?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
            ?: shelf.obj("bottomEndpoint")?.obj("browseEndpoint")
            ?: shelf.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
            ?: shelf.obj("bottomText")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")

    /**
     * Full artist discography grid (e.g. "Singles & EPs" -> all releases)
     * behind an overview shelf's more endpoint, following continuation
     * pages. Returns null on failure so callers keep the preview.
     */
    private suspend fun fetchArtistReleaseGrid(
        endpoint: JsonObject,
        defaultType: String,
    ): List<com.lastwave.app.data.model.ArtistAlbumItem>? = runCatching {
        val moreBrowseId = endpoint.string("browseId")?.takeIf(String::isNotBlank) ?: return@runCatching null
        val config = getWebConfig()
        val first = post(
            url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("browseId", moreBrowseId)
                endpoint.string("params")?.takeIf(String::isNotBlank)?.let { put("params", it) }
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
        )
        val releases = parseAlbumTwoRowItems(first, defaultType).toMutableList()
        var token = genericContinuationToken(first)
        var pages = 0
        while (pages < ARTIST_RELEASE_MAX_PAGES) {
            val current = token?.takeIf(String::isNotBlank) ?: break
            val next = runCatching { browseContinuation(current, authenticated = false) }.getOrNull() ?: break
            val more = parseAlbumTwoRowItems(next, defaultType)
            if (more.isEmpty()) break
            releases += more
            token = genericContinuationToken(next)?.takeIf { it != current }
            pages++
        }
        releases.distinctBy { it.browseId.ifBlank { it.title } }.takeIf { it.isNotEmpty() }
    }.onFailure { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
        android.util.Log.w("InnerTubeMusicApi", "Artist release grid failed: ${error.message}")
    }.getOrNull()

    private fun parseAlbumTwoRowItems(container: JsonObject, defaultType: String): List<com.lastwave.app.data.model.ArtistAlbumItem> {
        val items = mutableListOf<JsonObject>()
        collectObjects(container, "musicTwoRowItemRenderer", items)
        return items.mapNotNull { item ->
            val title = item.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?: item.obj("title")?.string("simpleText")
                ?: return@mapNotNull null
            val nav = item.obj("navigationEndpoint")?.obj("browseEndpoint")
                ?: item.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
            val browseId = nav?.string("browseId") ?: ""
            if (browseId.isBlank() || browseId.startsWith("UC")) return@mapNotNull null
            if (isPlaylistBrowseEndpoint(nav)) return@mapNotNull null
            val subtitleRuns = item.obj("subtitle")?.array("runs")?.mapNotNull { it.asObject()?.string("text") }.orEmpty()
            val year = subtitleRuns.firstOrNull { it.trim().matches(com.lastwave.app.util.ArtistHelper.YEAR) }
            // The type label is localized too ("Albüm", "Tekli", "Single'lar"),
            // so match the same translated stems used for shelf headings
            // instead of only the English words.
            val type = subtitleRuns.firstOrNull { run ->
                val r = run.lowercase()
                    .replace('ı', 'i').replace('ü', 'u').replace('ö', 'o')
                    .replace('ç', 'c').replace('ş', 's').replace('ğ', 'g')
                r == "album" || r == "albüm" || r == "albumler" ||
                    r == "single" || r == "ep" || r == "tekl" ||
                    r == "sencillo" || r == "álbum" || r == "アルバム" ||
                    r == "앨범" || r == "专辑" || r == "ألبوم"
            }?.let { run ->
                // Normalize back to the canonical English type so downstream
                // grouping ("Album" / "Single") stays stable across locales.
                val r = run.lowercase()
                    .replace('ı', 'i').replace('ü', 'u').replace('ö', 'o')
                    .replace('ç', 'c').replace('ş', 's').replace('ğ', 'g')
                when {
                    r == "single" || r == "ep" || r.startsWith("tekl") || r == "sencillo" -> "Single"
                    else -> "Album"
                }
            } ?: defaultType.ifEmpty {
                // Artist pages label singles and EPs ("Đĩa đơn • 2024") but show only the year for albums.
                if (subtitleRuns.size > 1) "Single" else "Album"
            }
            val thumbs = item.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
                ?: item.obj("thumbnail")?.array("thumbnails")
            val artworkUrl = thumbs?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()

            com.lastwave.app.data.model.ArtistAlbumItem(
                title = title.trim(),
                browseId = browseId,
                year = year,
                type = type,
                artworkUrl = artworkUrl,
            )
        }
    }

    private fun parseArtistTwoRowItems(container: JsonObject): List<com.lastwave.app.data.model.ArtistSummaryItem> {
        val items = mutableListOf<JsonObject>()
        collectObjects(container, "musicTwoRowItemRenderer", items)
        return items.flatMap { item ->
            val title = item.obj("title")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
                ?: item.obj("title")?.string("simpleText")
                ?: return@flatMap emptyList()
            val nav = item.obj("navigationEndpoint")?.obj("browseEndpoint")
                ?: item.obj("title")?.array("runs")?.firstOrNull()?.asObject()?.obj("navigationEndpoint")?.obj("browseEndpoint")
            val browseId = nav?.string("browseId") ?: ""
            val subtitle = item.obj("subtitle")?.array("runs")?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            val thumbs = item.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.array("thumbnails")
                ?: item.obj("thumbnail")?.array("thumbnails")
            val artworkUrl = thumbs?.lastOrNull()?.asObject()?.string("url")?.highResolutionArtwork()

            val split = com.lastwave.app.util.ArtistHelper.splitArtists(title)
            split.mapIndexed { index, singleName ->
                com.lastwave.app.data.model.ArtistSummaryItem(
                    name = singleName,
                    browseId = if (split.size == 1 || index == 0) browseId else "",
                    artworkUrl = artworkUrl,
                    subtitle = subtitle?.takeIf { it.isNotBlank() },
                )
            }
        }.distinctBy { it.name.lowercase().trim() }
    }

    /** Loads playable songs for an artist or album without opening YouTube. */
    suspend fun browseSongs(browseId: String, params: String? = null, limit: Int? = null): List<YouTubeMusicTrack> = withContext(Dispatchers.IO) {
        require(browseId.isNotBlank()) { "Missing YouTube Music browse id" }
        val config = getWebConfig()
        val root = post(
            url = "$MUSIC_API/browse?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("browseId", browseId)
                if (!params.isNullOrBlank()) {
                    put("params", params)
                }
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
        )
        val result = collectBrowseSongPages(root, limit).tracks
        result
    }

    private data class BrowseSongPages(val tracks: List<YouTubeMusicTrack>, val isComplete: Boolean)

    private suspend fun collectBrowseSongPages(root: JsonElement, limit: Int?): BrowseSongPages {
        val shelves = mutableListOf<JsonObject>()
        collectObjects(root, "musicPlaylistShelfRenderer", shelves)
        if (shelves.isEmpty()) collectObjects(root, "musicShelfRenderer", shelves)
        val primaryShelf = shelves.firstOrNull { shelf ->
            val heading = shelf.obj("title")?.array("runs")
                ?.joinToString("") { it.asObject()?.string("text").orEmpty() }
            heading.equals("Songs", ignoreCase = true) || heading.equals("Tracks", ignoreCase = true)
        } ?: shelves.firstOrNull()

        val songs = mutableListOf<YouTubeMusicTrack>()
        songs.addAll(parseSongRenderers(primaryShelf ?: root))
        if (primaryShelf == null) return BrowseSongPages(songs.take(limit ?: songs.size), isComplete = false)

        var token = playlistTrackContinuationToken(primaryShelf)
        val seenTokens = mutableSetOf<String>()
        val knownVideoIds = songs.mapTo(mutableSetOf()) { it.videoId }
        var page = 0
        val maxPages = if (limit != null) (limit / 20) + 10 else 50
        while (!token.isNullOrBlank() && page < maxPages && (limit == null || songs.size < limit)) {
            val currentToken = token ?: break
            if (!seenTokens.add(currentToken)) break
            val nextPage = runCatching {
                browseContinuation(currentToken, authenticated = false)
            }.getOrNull() ?: break
            val containers = playlistTrackContainers(nextPage)
            if (containers.isEmpty()) break
            val pageSongs = containers.flatMap(::parseSongRenderers)
            songs.addAll(pageSongs.filter { knownVideoIds.add(it.videoId) })
            token = containers.firstNotNullOfOrNull(::playlistTrackContinuationToken)
            page++
        }

        val result = if (limit != null) songs.take(limit) else songs
        return BrowseSongPages(result, token.isNullOrBlank() && result.size == songs.size)
    }

    private suspend fun searchEntities(
        query: String,
        kind: YouTubeMusicEntityKind,
        filter: String,
        limit: Int,
    ): List<YouTubeMusicEntity> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val config = getWebConfig()
        val root = runCatching {
            post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("query", query.trim())
                    put("params", filter)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
            )
        }.getOrNull()
        val items = root?.let { parseEntityRenderers(it, kind) }.orEmpty()
        if (items.isNotEmpty()) return@withContext items.take(limit)

        val fallbackRoot = runCatching {
            post(
                url = "$YOUTUBE_API/search?key=AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB", "2.20261011.05.00", null))
                    put("query", query.trim())
                },
                clientName = "WEB",
                clientVersion = "2.20261011.05.00",
                userAgent = WEB_USER_AGENT,
                origin = YOUTUBE_ORIGIN,
                referer = "$YOUTUBE_ORIGIN/",
            )
        }.getOrNull() ?: return@withContext emptyList()
        parseEntityRenderers(fallbackRoot, kind).take(limit)
    }

    suspend fun searchPlaylists(query: String, limit: Int = 30): List<YouTubePlaylistSummary> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val config = getWebConfig()
        val root = runCatching {
            post(
                url = "$MUSIC_API/search?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("query", query.trim())
                    put("params", "Eg-KAQwIABAAGAAgACgB")
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
            )
        }.getOrNull()
        val items = root?.let { parsePlaylistRenderers(it) }.orEmpty()
        if (items.isNotEmpty()) return@withContext items.take(limit)

        val fallbackRoot = runCatching {
            post(
                url = "$YOUTUBE_API/search?key=AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB", "2.20261011.05.00", null))
                    put("query", query.trim())
                    put("params", "Eg-KAQwIABAAGAAgACgB")
                },
                clientName = "WEB",
                clientVersion = "2.20261011.05.00",
                userAgent = WEB_USER_AGENT,
                origin = YOUTUBE_ORIGIN,
                referer = "$YOUTUBE_ORIGIN/",
            )
        }.getOrNull() ?: return@withContext emptyList()
        parsePlaylistRenderers(fallbackRoot).take(limit)
    }

    /** Returns cached in-memory YouTube Music track metadata matching [videoId] without network I/O. */
    fun peekCachedTrackByVideoId(videoId: String): YouTubeMusicTrack? {
        if (videoId.isBlank()) return null
        return matchCache.values.firstOrNull { it.videoId == videoId }
    }

    /** Track metadata (including album name and `MPRE*` album browseId) for [videoId] via `/next`. */
    suspend fun fetchWatchTrackMetadata(videoId: String): YouTubeMusicTrack? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        fetchWatchTrackFromNext(videoId, getWebConfig())
    }

    private suspend fun fetchWatchTrackFromNext(videoId: String, config: WebConfig): YouTubeMusicTrack? = try {
        val root = post(
            url = "$MUSIC_API/next?key=${config.apiKey}&prettyPrint=false",
            body = buildJsonObject {
                put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                put("videoId", videoId)
                put("isAudioOnly", true)
            },
            clientName = "WEB_REMIX",
            clientVersion = config.clientVersion,
            userAgent = WEB_USER_AGENT,
            callTimeoutMs = RELATED_REQUEST_TIMEOUT_MS,
        )
        parseRadioResponse(root).tracks.firstOrNull { it.videoId == videoId }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Full "A, B & C" artist credit for [videoId] from the YouTube Music /next queue entry. */
    private suspend fun fullArtistCreditFromNext(videoId: String, config: WebConfig): String? =
        fetchWatchTrackFromNext(videoId, config)
            ?.artist?.takeIf { it.isNotBlank() && it != "Unknown artist" }

    /** Fetches rich metadata (title, artist, album, artwork) for a single YouTube video ID */
    suspend fun fetchSongDetails(videoId: String): YouTubeMusicTrack? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null

        // 1. Try InnerTube /player or /next (returns exact artist, title, album, artwork from YouTube Music)
        try {
            val config = getWebConfig()
            val root = post(
                url = "$MUSIC_API/player?key=${config.apiKey}&prettyPrint=false",
                body = buildJsonObject {
                    put("context", context("WEB_REMIX", config.clientVersion, config.visitorData))
                    put("videoId", videoId)
                },
                clientName = "WEB_REMIX",
                clientVersion = config.clientVersion,
                userAgent = WEB_USER_AGENT,
            )
            val videoDetails = root.obj("videoDetails")
            var title = videoDetails?.string("title")
            var artist = videoDetails?.string("author").orEmpty()
            val durationSec = videoDetails?.string("lengthSeconds")?.toIntOrNull()
            val thumbs = videoDetails?.obj("thumbnail")?.array("thumbnails")
            val artworkUrl = thumbs?.lastOrNull()?.let { (it as? JsonObject)?.string("url") }?.highResolutionArtwork()

            if (!title.isNullOrBlank() && !artist.isNullOrBlank()) {
                if (artist.endsWith(" - Topic")) {
                    artist = artist.removeSuffix(" - Topic").trim()
                }
                if (title.contains(" - ")) {
                    val parts = title.split(" - ", limit = 2)
                    if (artist.isBlank() || artist == "YouTube Music" || artist.equals(parts[0].trim(), ignoreCase = true)) {
                        artist = parts[0].trim()
                        title = parts[1].trim()
                    }
                }
                // videoDetails.author is only the uploading channel (the primary
                // artist). The /next byline carries the full credit, so prefer it
                // when it names more artists (issue #788), and keep its album metadata.
                val watchTrack = fetchWatchTrackFromNext(videoId, config)
                watchTrack?.artist?.takeIf { it.isNotBlank() && it != "Unknown artist" }?.let { full ->
                    if (full.length > artist.length &&
                        com.lastwave.app.util.ArtistHelper.splitArtists(full).size >
                        com.lastwave.app.util.ArtistHelper.splitArtists(artist).size
                    ) artist = full
                }
                return@withContext YouTubeMusicTrack(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    album = watchTrack?.album,
                    artworkUrl = artworkUrl ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    durationSeconds = durationSec,
                    albumBrowseId = watchTrack?.albumBrowseId,
                    isExplicit = watchTrack?.isExplicit == true,
                )
            }
        } catch (_: Exception) {}

        // 2. Fallback: YouTube oEmbed
        try {
            val oembedUrl = "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json"
            val request = Request.Builder()
                .url(oembedUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build()
            val resp = innerTubeClient.newCall(request).execute()
            val jsonStr = resp.use { it.body?.string().orEmpty() }
            if (jsonStr.isNotBlank()) {
                val obj = json.parseToJsonElement(jsonStr).jsonObject
                val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val author = obj["author_name"]?.jsonPrimitive?.contentOrNull.orEmpty().removeSuffix(" - Topic").trim()
                val thumbnail = obj["thumbnail_url"]?.jsonPrimitive?.contentOrNull ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

                var finalTitle = rawTitle
                var finalArtist = author.ifBlank { "YouTube Music" }
                if (rawTitle.contains(" - ")) {
                    val split = rawTitle.split(" - ", limit = 2)
                    finalArtist = split[0].trim()
                    finalTitle = split[1].trim()
                }

                if (finalTitle.isNotBlank()) {
                    return@withContext YouTubeMusicTrack(
                        videoId = videoId,
                        title = finalTitle,
                        artist = finalArtist,
                        artworkUrl = thumbnail,
                    )
                }
            }
        } catch (_: Exception) {}

        null
    }

    /** Instant in-memory stream peek for 0ms playback (Desktop way). Returns null if not cached/fresh. */
    internal suspend fun getWebConfig(): WebConfig {
        // A config whose visitor data is only the synthetic placeholder is
        // usable but NOT final: the homepage scrape can miss once (network
        // not yet up at startup, consent interstitial, transient block) and
        // keeping that placeholder cached for the whole session degrades
        // every later search/resolve call. Re-fetch it once the retry
        // cooldown elapses; keep serving the stale value meanwhile.
        webConfig?.takeIf { it.hasRealVisitorData() }?.let { return it }
        return configMutex.withLock {
            webConfig?.takeIf { it.hasRealVisitorData() }?.let { return@withLock it }
            val now = System.currentTimeMillis()
            if (now - lastConfigFetchAttemptMs >= WEB_CONFIG_RETRY_COOLDOWN_MS) {
                lastConfigFetchAttemptMs = now
                val cachedPlaceholder = webConfig
                if (cachedPlaceholder == null) {
                    // First config of the session: block — callers cannot
                    // proceed without visitor data (VISIONOS/ANDROID_VR reject empty visitorData).
                    val fetched = try {
                        fetchWebConfig()
                    } catch (cancellation: kotlinx.coroutines.CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        null
                    }
                    val resolved = if (fetched?.hasRealVisitorData() == true) {
                        fetched
                    } else {
                        val freshVisitor = runCatching { fetchFreshVisitorData() }.getOrNull()
                        if (isValidVisitorData(freshVisitor)) {
                            WebConfig(
                                apiKey = fetched?.apiKey ?: FALLBACK_WEB_KEY,
                                clientVersion = fetched?.clientVersion ?: FALLBACK_WEB_VERSION,
                                visitorData = freshVisitor,
                            )
                        } else fetched
                    }
                    if (resolved != null) {
                        webConfig = resolved
                        return@withLock resolved
                    }
                } else {
                    // Placeholder in hand: refresh off the critical path so a
                    // slow homepage fetch never stalls search/resolve calls
                    // holding this mutex. The result lands for the next caller.
                    apiScope.launch {
                        val fetched = try {
                            fetchWebConfig()
                        } catch (cancellation: kotlinx.coroutines.CancellationException) {
                            throw cancellation
                        } catch (error: Exception) {
                            null
                        }
                        if (fetched != null && fetched.hasRealVisitorData() &&
                            webConfig?.hasRealVisitorData() != true
                        ) {
                            webConfig = fetched
                        }
                    }
                    return@withLock cachedPlaceholder
                }
            }
            val fallback = webConfig
                ?: WebConfig(FALLBACK_WEB_KEY, FALLBACK_WEB_VERSION, null)
            webConfig = fallback
            fallback
        }
    }

    internal fun isValidVisitorData(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        if (token == FALLBACK_TOKEN_SESSION || token == "lastwave_session") return false
        if (token.length < 15) return false
        return token.all { it.isLetterOrDigit() || it in "+/=-_%~" }
    }

    /** True when the config's visitor data came from an actual homepage
     *  scrape or API response rather than the synthetic placeholder. */
    private fun WebConfig.hasRealVisitorData(): Boolean =
        isValidVisitorData(visitorData)

    private suspend fun fetchWebConfig(): WebConfig {
        val request = Request.Builder()
            .url("$YOUTUBE_MUSIC_ORIGIN/")
            .header("User-Agent", WEB_USER_AGENT)
            .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+100; SOCS=CAISEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg")
            .build()
        val call = innerTubeClient.newCall(request).apply {
            timeout().timeout(CONFIG_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
        val (status, html) = call.readResponseBody()
        if (status !in 200..299) throw IOException("YouTube Music config HTTP $status")
        val rawVisitor = findConfig(html, "VISITOR_DATA") ?: findConfig(html, "EOM_VISITOR_DATA")
        return WebConfig(
            apiKey = findConfig(html, "INNERTUBE_API_KEY") ?: FALLBACK_WEB_KEY,
            clientVersion = findConfig(html, "INNERTUBE_CONTEXT_CLIENT_VERSION") ?: FALLBACK_WEB_VERSION,
            visitorData = rawVisitor?.takeIf { isValidVisitorData(it) },
        )
    }

    internal suspend fun fetchFreshVisitorData(): String? = withContext(Dispatchers.IO) {
        val consentCookie = "CONSENT=YES+cb.20210328-17-p0.en+FX+100; SOCS=CAISEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg"
        // 1. Try /youtubei/v1/visitor_id
        try {
            val body = buildJsonObject {
                put("context", buildJsonObject {
                    put("client", buildJsonObject {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", webConfig?.clientVersion ?: FALLBACK_WEB_VERSION)
                        put("hl", "en")
                        put("gl", "US")
                    })
                })
            }
            val request = Request.Builder()
                .url("$MUSIC_API/visitor_id")
                .header("Content-Type", "application/json")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", YOUTUBE_MUSIC_ORIGIN)
                .header("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
                .header("Cookie", consentCookie)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val (code, resp) = innerTubeClient.newCall(request).readResponseBody()
            if (code in 200..299) {
                val jsonResp = json.parseToJsonElement(resp).jsonObject
                val token = jsonResp.obj("responseContext")?.string("visitorData")
                if (isValidVisitorData(token)) return@withContext token
            }
        } catch (_: Exception) {}

        // 2. Try sw.js_data
        try {
            val request = Request.Builder()
                .url("https://music.youtube.com/sw.js_data")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Cookie", consentCookie)
                .build()
            val (code, resp) = innerTubeClient.newCall(request).readResponseBody()
            if (code in 200..299) {
                val token = parseSwJsVisitorData(resp)
                if (isValidVisitorData(token)) return@withContext token
            }
        } catch (_: Exception) {}

        // 3. Fallback: web config scrape
        try {
            val config = fetchWebConfig()
            if (config.hasRealVisitorData()) return@withContext config.visitorData
        } catch (_: Exception) {}

        null
    }

    private fun findConfig(html: String, key: String): String? {
        if (html.isBlank()) return null
        val escaped = Regex("\\\"$key\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"")
            .find(html)?.groupValues?.getOrNull(1)
        return escaped
            ?.replace("\\u003d", "=")
            ?.replace("\\x3d", "=")
            ?.replace("\\/", "/")
    }

    internal suspend fun post(
        url: String,
        body: JsonObject,
        clientName: String,
        clientVersion: String,
        userAgent: String,
        authenticated: Boolean = false,
        origin: String = YOUTUBE_MUSIC_ORIGIN,
        referer: String = "$YOUTUBE_MUSIC_ORIGIN/",
        visitorData: String? = null,
        maxAttempts: Int = 2,
        callTimeoutMs: Long? = null,
        authenticatedAccount: YtConnection? = null,
        checkAccountMatch: Boolean = true,
    ): JsonObject {
        // Set after a 400: resend once with a context InnerTube always accepts.
        var cleanContextRetry = false
        var activeAccount = if (authenticated) (authenticatedAccount ?: ytAuth.connection.value) else null
        fun buildRequest(): Request {
            val requestBody = if (cleanContextRetry) body.withCleanClientContext() else body
            val sanitizedBody = if (!authenticated && requestBody["context"]?.jsonObject?.contains("user") == true) {
                val origContext = requestBody["context"]?.jsonObject
                if (origContext != null) {
                    val cleanContext = JsonObject(origContext.filterKeys { it != "user" })
                    JsonObject(requestBody.toMutableMap().apply { put("context", cleanContext) })
                } else requestBody
            } else requestBody

            val builder = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("User-Agent", userAgent)
                .header("Origin", origin)
                .header("X-Origin", origin)
                .header("Referer", referer)
                .header("X-Goog-Api-Format-Version", "1")
                .header("X-YouTube-Client-Name", CLIENT_IDS[clientName] ?: clientName)
                .header("X-YouTube-Client-Version", clientVersion)
                .apply {
                    val (hl, gl) = if (cleanContextRetry) "en" to "US" else getEffectiveHlGl()
                    header("Accept-Language", "$hl-$gl,$hl;q=0.9,en;q=0.8")
                }

            val validVisitor = visitorData?.takeIf { !cleanContextRetry && isValidVisitorData(it) }
            if (validVisitor != null) {
                builder.header("X-Goog-Visitor-Id", validVisitor)
            }

            if (authenticated) {
                val expected = activeAccount ?: YtConnection.DISCONNECTED
                if (authenticatedAccount != null && checkAccountMatch) {
                    val live = ytAuth.connection.value
                    if (!live.isSameChannelAs(expected)) {
                        throw kotlinx.coroutines.CancellationException("YouTube account changed")
                    }
                    if (live != expected) {
                        activeAccount = live
                    }
                }
                val account = activeAccount ?: YtConnection.DISCONNECTED
                val userCookies = ytAuth.cookieHeaderValue(account)
                builder.header("Cookie", mergeConsentCookies(account.cookies, userCookies))
                ytAuth.authorizationHeaderValue(origin = origin, account = account)?.let { builder.header("Authorization", it) }
                builder.header("X-Origin", origin)
                builder.header("Origin", origin)
                val pageId = account.pageId.takeIf { it.isNotBlank() }
                if (pageId != null) {
                    builder.header("X-Goog-PageId", pageId)
                }
                builder.header("X-Goog-AuthUser", (account.authUserIndex ?: 0).toString())
            } else {
                builder.header("Cookie", DEFAULT_CONSENT_COOKIES)
            }

            return builder
                .post(sanitizedBody.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }

        var lastException: Exception? = null
        var attempt = 0
        while (attempt < maxAttempts) {
            attempt++
            currentCoroutineContext().ensureActive()
            val request = buildRequest()
            try {
                val call = innerTubeClient.newCall(request)
                callTimeoutMs?.let { call.timeout().timeout(it, TimeUnit.MILLISECONDS) }
                val (status, text) = call.readResponseBody()
                if (status !in 200..299) {
                    // A 400 is a rejected request body, almost always the
                    // device-derived hl/gl or a stale visitor id. The old
                    // handler swapped the SHARED config to a months-old
                    // fallback client version, so one 400 turned every later
                    // search/browse into a 400 too (the Realme/Xiaomi "search
                    // broken" storm). Retry just this request with a clean
                    // context instead, and leave the shared config alone.
                    if (status == 400 && !cleanContextRetry) {
                        cleanContextRetry = true
                        attempt-- // the clean-context resend is free, even for maxAttempts = 1
                        android.util.Log.w(PLAYLIST_LOG_TAG, "InnerTube 400 for $clientName (hl/gl=${getEffectiveHlGl()}); retrying with a clean context")
                        continue
                    }
                    if (authenticated && checkAccountMatch && (status == 401 || status == 403)) {
                        val expected = activeAccount
                        if (attempt < maxAttempts && expected != null) {
                            val refreshed = ytAuth.refreshCookiesForAccount(expected)
                            if (refreshed != null) {
                                activeAccount = refreshed
                                YtSyncDiagnostics.log("cookie_refresh", status = status, outcome = "retrying")
                                continue
                            }
                        }
                    }
                    throw InnerTubeHttpException(status)
                }
                val parsed = try {
                    json.parseToJsonElement(text).jsonObject
                } catch (error: Exception) {
                    throw IOException("Invalid InnerTube response", error)
                }
                val sentVisitor = sentVisitorData(visitorData, body)?.takeIf { isValidVisitorData(it) }
                if (cleanContextRetry && sentVisitor != null) {
                    // The clean retry worked: the visitor id was (part of) the
                    // problem. Drop only it via CAS so a newer config is preserved.
                    updateVisitorIfUnchanged(webConfigRef, sentVisitor, null)
                }
                val respVisitor = parsed.obj("responseContext")?.string("visitorData")
                if (isValidVisitorData(respVisitor) && webConfig?.hasRealVisitorData() != true) {
                    webConfig = WebConfig(
                        apiKey = webConfig?.apiKey ?: FALLBACK_WEB_KEY,
                        clientVersion = webConfig?.clientVersion ?: FALLBACK_WEB_VERSION,
                        visitorData = respVisitor,
                    )
                }
                return parsed
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                if (e is java.net.SocketTimeoutException || e is IOException) {
                    innerTubeClient.connectionPool.evictAll()
                }
                if (attempt >= maxAttempts || !e.isTransientRequestFailure()) break
                val exponential = REQUEST_RETRY_BASE_DELAY_MS * (1L shl (attempt - 1).coerceAtMost(3))
                delay(exponential + Random.nextLong(REQUEST_RETRY_JITTER_MS + 1L))
            }
        }
        throw (lastException as? IOException) ?: IOException("InnerTube call failed: ${lastException}")
    }

    /**
     * The request with `context.client` reset to what every InnerTube client
     * accepts: hl=en, gl=US and no visitorData. Everything else is unchanged.
     */
    private fun JsonObject.withCleanClientContext(): JsonObject {
        val context = this["context"] as? JsonObject ?: return this
        val client = context["client"] as? JsonObject ?: return this
        val cleanClient = JsonObject(
            client.filterKeys { it != "visitorData" } + mapOf("hl" to JsonPrimitive("en"), "gl" to JsonPrimitive("US")),
        )
        val cleanContext = JsonObject(context + ("client" to cleanClient))
        return JsonObject(this + ("context" to cleanContext))
    }

    internal suspend fun okhttp3.Call.readResponseBody(): Pair<Int, String> =
        readResponse { response ->
            val body = response.body ?: return@readResponse response.code to ""
            val source = body.source()
            val maxBytes = 16L * 1024L * 1024L
            val length = body.contentLength()
            if (length > maxBytes) {
                throw IOException("InnerTube response too large: $length bytes")
            }
            val text = source.use {
                if (it.request(maxBytes + 1)) {
                    throw IOException("InnerTube response exceeded $maxBytes bytes")
                }
                it.readUtf8()
            }
            response.code to text
        }

    internal suspend fun <T> okhttp3.Call.readResponse(read: (okhttp3.Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    if (!continuation.isActive) {
                        runCatching { response.close() }
                        return
                    }
                    continuation.resumeWith(runCatching { response.use(read) })
                }
            })
        }

    private fun Exception.isTransientRequestFailure(): Boolean = when (this) {
        // 409: a playlist edit overlapped another one (the background sync, usually).
        is InnerTubeHttpException -> responseCode == 400 || responseCode == 403 || responseCode == 408 || responseCode == 409 || responseCode == 429 || responseCode in 500..599
        is java.net.SocketTimeoutException, is java.net.ConnectException -> true
        is IOException -> true
        else -> false
    }

    fun getEffectiveHlGl(): Pair<String, String> {
        val languageTag = runCatching { settingsPreferences.readLanguageTagSync() }.getOrNull()
        val language = AppLanguage.fromTag(languageTag)
        val locale = language.appLocale()
        val hl = when (language) {
            AppLanguage.SYSTEM -> {
                // Locale.getLanguage() returns legacy ISO-639 codes on Android
                // ("in" Indonesian, "iw" Hebrew, "ji" Yiddish) that InnerTube
                // rejects with HTTP 400 — common on Realme/Xiaomi phones set to
                // Indonesian. toLanguageTag() gives the modern code.
                val sysLang = locale.toLanguageTag().substringBefore('-').lowercase()
                    .let { LEGACY_LANGUAGE_CODES[it] ?: it }
                    .takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } } ?: "en"
                val sysCountry = locale.country
                if (sysCountry.isNotBlank() && (sysLang.equals("zh", ignoreCase = true) || sysLang.equals("pt", ignoreCase = true))) {
                    "$sysLang-$sysCountry"
                } else sysLang
            }
            AppLanguage.CHINESE_SIMPLIFIED -> "zh-CN"
            AppLanguage.PORTUGUESE_BRAZIL -> "pt-BR"
            else -> language.tag
        }
        // Plain ASCII A-Z only: a localized or pseudo region (digits, "XA",
        // non-Latin letters from isLetter()) is another 400 trigger.
        val gl = resolveRegionCode(language, locale)
            .takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } && it !in PSEUDO_REGIONS } ?: "US"
        return hl to gl
    }

    private val LEGACY_LANGUAGE_CODES = mapOf("in" to "id", "iw" to "he", "ji" to "yi")
    private val PSEUDO_REGIONS = setOf("XA", "XB", "XC", "ZZ")

    private val UNSUPPORTED_YT_REGIONS = setOf("CN", "RU", "IR", "KP", "CU", "SY", "BY")

    private fun resolveRegionCode(language: AppLanguage, locale: Locale): String {
        val sysCountry = runCatching { Locale.getDefault().country }.getOrDefault("")
        val localeCountry = locale.country
        val resolved = if (localeCountry.length == 2 && localeCountry.all { it.isLetter() }) {
            localeCountry.uppercase()
        } else {
            when (language) {
                AppLanguage.TURKISH -> "TR"
                AppLanguage.CHINESE_SIMPLIFIED -> "CN"
                AppLanguage.RUSSIAN -> "RU"
                AppLanguage.PORTUGUESE_BRAZIL -> "BR"
                AppLanguage.SPANISH -> if (sysCountry in LATIN_AMERICA_OR_SPAIN) sysCountry else "ES"
                AppLanguage.INDONESIAN -> "ID"
                AppLanguage.HINDI, AppLanguage.BENGALI -> "IN"
                AppLanguage.GERMAN -> if (sysCountry in setOf("AT", "CH", "DE")) sysCountry else "DE"
                AppLanguage.FRENCH -> if (sysCountry in setOf("BE", "CA", "CH", "FR")) sysCountry else "FR"
                AppLanguage.ITALIAN -> if (sysCountry == "CH") sysCountry else "IT"
                AppLanguage.JAPANESE -> "JP"
                AppLanguage.KOREAN -> "KR"
                AppLanguage.ARABIC -> if (sysCountry in ARABIC_COUNTRIES) sysCountry else "SA"
                AppLanguage.VIETNAMESE -> "VN"
                AppLanguage.ENGLISH -> if (sysCountry in ENGLISH_COUNTRIES) sysCountry else "US"
                AppLanguage.SYSTEM -> if (sysCountry.length == 2 && sysCountry.all { it.isLetter() }) sysCountry.uppercase() else "US"
            }
        }
        return if (resolved in UNSUPPORTED_YT_REGIONS || resolved.isBlank()) "US" else resolved
    }

    internal fun context(
        name: String,
        version: String,
        visitorData: String?,
        osVersion: String? = null,
        authenticated: Boolean = false,
    ): JsonObject {
        val (hl, gl) = getEffectiveHlGl()
        return buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", name)
                put("clientVersion", version)
                put("hl", hl)
                put("gl", gl)
                if (isValidVisitorData(visitorData)) put("visitorData", visitorData)
                if (!osVersion.isNullOrBlank()) put("osVersion", osVersion)
            })
            // Brand-channel delegation: same session cookies, but YouTube
            // renders the selected channel's library/history/likes instead of
            // the default (first) channel's. Only attach when authenticated!
            if (authenticated) {
                put("user", buildJsonObject {
                    put("lockedSafetyMode", false)
                    val delegate = ytAuth.connection.value.onBehalfOfUser
                    if (!delegate.isNullOrBlank()) {
                        put("onBehalfOfUser", delegate)
                    }
                })
            }
        }
    }

    /** Builds an authenticated InnerTube context pinned to [account]'s delegation token. */
    internal fun authenticatedContext(
        name: String,
        version: String,
        visitorData: String?,
        account: YtConnection,
        osVersion: String? = null,
    ): JsonObject {
        val (hl, gl) = getEffectiveHlGl()
        return buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", name)
                put("clientVersion", version)
                put("hl", hl)
                put("gl", gl)
                if (isValidVisitorData(visitorData)) put("visitorData", visitorData)
                if (!osVersion.isNullOrBlank()) put("osVersion", osVersion)
            })
            put("user", buildJsonObject {
                put("lockedSafetyMode", false)
                val delegate = account.onBehalfOfUser
                if (!delegate.isNullOrBlank()) {
                    put("onBehalfOfUser", delegate)
                }
            })
        }
    }

    /** Visible to the history-sync manager so it can tell auth failures
     *  (drop, never retry) apart from transient ones (bounded retry). */
    internal class InnerTubeHttpException(val responseCode: Int) :
        IOException("InnerTube HTTP $responseCode")

    internal data class WebConfig(val apiKey: String, val clientVersion: String, val visitorData: String?)

    companion object {
        internal const val DEFAULT_CONSENT_VALUE = "YES+cb.20210328-17-p0.en+FX+100"
        internal const val DEFAULT_SOCS_VALUE = "CAISEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg"
        internal const val DEFAULT_CONSENT_COOKIES = "CONSENT=$DEFAULT_CONSENT_VALUE; SOCS=$DEFAULT_SOCS_VALUE"

        internal fun mergeConsentCookies(accountCookies: Map<String, String>, userCookieHeader: String?): String {
            val defaults = buildList {
                if (!accountCookies.containsKey("CONSENT")) add("CONSENT=$DEFAULT_CONSENT_VALUE")
                if (!accountCookies.containsKey("SOCS")) add("SOCS=$DEFAULT_SOCS_VALUE")
            }
            val userPart = userCookieHeader?.takeIf { it.isNotBlank() }
            return when {
                userPart == null -> DEFAULT_CONSENT_COOKIES
                defaults.isEmpty() -> userPart
                else -> "${defaults.joinToString("; ")}; $userPart"
            }
        }

        /** Continuation pages followed for a full artist release grid. */
        const val ARTIST_RELEASE_MAX_PAGES = 10
        /** Whole-word "EP" — a bare substring would also match "Reprise". */
        val EP_MARKER = Regex("(^|[^a-z])ep([^a-z]|$)")
        val LATIN_AMERICA_OR_SPAIN = setOf("ES", "MX", "AR", "CO", "CL", "PE", "VE", "EC", "GT", "CU", "BO", "DO", "HN", "PY", "SV", "NI", "CR", "PR", "PA", "UY")
        val ARABIC_COUNTRIES = setOf("SA", "EG", "AE", "IQ", "MA", "DZ", "SD", "YE", "SY", "TN", "JO", "LY", "LB", "OM", "KW", "QA", "BH")
        val ENGLISH_COUNTRIES = setOf("US", "GB", "CA", "AU", "NZ", "IE", "ZA")
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val YOUTUBE_MUSIC_ORIGIN = "https://music.youtube.com"
        const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        const val MUSIC_API = "https://music.youtube.com/youtubei/v1"
        const val YOUTUBE_API = "https://www.youtube.com/youtubei/v1"
        internal const val MUSIC_VIDEO_TYPE_OMV = "MUSIC_VIDEO_TYPE_OMV"
        internal val VIDEO_ID_PATTERN = Regex("[A-Za-z0-9_-]{11}")
        const val LIBRARY_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
        const val LIBRARY_ALBUMS_BROWSE_ID = "FEmusic_liked_albums"
        const val LIBRARY_ARTISTS_BROWSE_ID = "FEmusic_library_corpus_artists"
        const val YT_HISTORY_BROWSE_ID = "FEmusic_history"
        const val YT_LIKED_BROWSE_ID = "VLLM"
        const val YT_HOME_BROWSE_ID = "FEmusic_home"
        const val YT_NEW_RELEASES_BROWSE_ID = "FEmusic_new_releases"
        const val YT_CHARTS_BROWSE_ID = "FEmusic_charts"
        const val MAX_CONTINUATION_PAGES = 600
        const val WRITE_ACTIONS_PER_REQUEST = 50

        const val HEDGED_CLIENT_STAGGER_DELAY_MS = 300L
        /** Per-client bound for the direct-URL fast path (single POST, no
         *  extras). Relaxed for slow devices: a fast first success still
         *  wins the race, only the worst case waits longer. */
        const val DIRECT_FAST_CLIENT_TIMEOUT_MS = 8_000L
        /** Bound for the mandatory visitor-data bootstrap on the fast path.
         *  VISIONOS/ANDROID_VR answer LOGIN_REQUIRED with zero formats when
         *  visitor data is missing, so a resolve without it burns the whole
         *  fast-path budget on guaranteed misses. */
        const val VISITOR_BOOTSTRAP_BUDGET_MS = 4_000L
        /** Cooldown before the fast path retries a failed visitor bootstrap. */
        const val VISITOR_BOOTSTRAP_RETRY_COOLDOWN_MS = 60_000L
        const val POTOKEN_FAST_BUDGET_MS = 8_000L
        /** Whole fast path must settle inside this budget before heavier stages run. */
        const val DIRECT_FAST_PATH_BUDGET_MS = 16_000L
        // A signed-in web response may require a cold local JS solver; anonymous clients keep their short budget.
        const val AUTHENTICATED_CIPHER_PATH_BUDGET_MS = 24_000L
        const val AUTHENTICATED_CIPHER_CLIENT_BUDGET_MS = 20_000L
        /** Whole-call cap for one player-API POST (connect + read + body). */
        const val PLAYER_REQUEST_CALL_TIMEOUT_MS = 20_000L
        /** Hard cap for one full stream resolution; callers retry with fresh state. */
        const val STREAM_RESOLVE_TOTAL_TIMEOUT_MS = 40_000L
        /** Bound for the InnerTubeX cipher stage so a hung resolve fails fast. */
        const val INNERTUBEX_STAGE_TIMEOUT_MS = 10_000L
        /** Signed-in budget: covers the age-gate retry on the account's clients. */
        const val SIGNED_IN_INNERTUBEX_STAGE_TIMEOUT_MS = 16_000L
        /** Overall budget for promoting a staged YouTube stream from MusicPlayer. */
        const val YOUTUBE_PROMOTE_BUDGET_MS = 12_000L
        const val VIDEO_LOG_TAG = "InnerTubeVideo"
        /** Clients that return video formats without a signed-in session. */
        val VIDEO_CLIENT_ORDER = listOf("VISIONOS", "ANDROID_VR", "IOS", "TVHTML5")
        val ALIGNMENT_AUDIO_CLIENT_ORDER = listOf("VISIONOS", "ANDROID_VR")
        const val VIDEO_CLIENT_TIMEOUT_MS = 6_000L
        const val VIDEO_CIPHER_CONTEXT_TTL_MS = 30 * 60 * 1000L
        const val MAX_VIDEO_PROBES_PER_CLIENT = 2
        const val MAX_FORMAT_PROBES_PER_CLIENT = 4
        const val MAX_PLAYER_REQUEST_ATTEMPTS = 2
        const val CONFIG_REQUEST_TIMEOUT_MS = 6_000L
        /** Cooldown before a cached-but-synthetic web config is re-fetched. */
        const val WEB_CONFIG_RETRY_COOLDOWN_MS = 30_000L
        const val RELATED_REQUEST_TIMEOUT_MS = 8_000L
        /** Per-call cap for interactive search POSTs: without it a hanging
         *  search burns both socket timeouts per attempt and stalls playback
         *  resolution with no error. Normal searches answer in ~1s. */
        const val SEARCH_REQUEST_TIMEOUT_MS = 10_000L
        const val ACCOUNT_SWITCHER_TIMEOUT_MS = 15_000L
        /** Per-probe socket timeout for the 0-1 byte stream validity check. */
        const val STREAM_PROBE_TIMEOUT_MS = 15_000L
        const val HISTORY_PING_TIMEOUT_MS = 15_000L
        const val URL_EXPIRY_MARGIN_MS = 2 * 60 * 1000L
        const val REQUEST_RETRY_BASE_DELAY_MS = 250L
        const val REQUEST_RETRY_JITTER_MS = 180L
        const val UNKNOWN_STREAM_EXPIRY_TTL_MS = 5 * 60 * 1000L

        val CONFIRMED_UNAVAILABLE_REASONS = listOf(
            "video has been removed",
            "video has been deleted",
            "video was removed",
            "video was deleted",
            "this video is private",
            "this is a private video",
            "not available in your country",
            "blocked in your country",
            "copyright claim",
        )

        /** How long a failed player client is skipped by the racer. */
        const val CLIENT_COOLDOWN_MS = 60_000L

        /** Hard cap so long sessions can't grow the caches without bound. */
        const val MAX_STREAM_CACHE_ENTRIES = 64
        const val STREAM_TTL_MS = 4 * 60 * 60 * 1000L
        const val MAX_MATCH_CACHE_ENTRIES = 1024
        const val FALLBACK_TOKEN_SESSION = "lastwave_session"
        const val ANONYMOUS_AUTH_SCOPE = "anonymous"
        const val STREAM_LOG_TAG = "LastWaveStream"
        const val PLAYLIST_LOG_TAG = "LastWavePlaylist"
        const val WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        const val FALLBACK_WEB_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
        const val FALLBACK_WEB_VERSION = "1.20260707.12.00"
        const val VIDEO_SEARCH_FILTER = "EgWKAQIQAWoKEAkQBRAKEAMQBA=="
        const val ARTIST_SEARCH_FILTER = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
        const val ALBUM_SEARCH_FILTER = "EgWKAQIYAWoKEAkQBRAKEAMQBA=="
        const val PODCASTS_BROWSE_ID = "FEmusic_podcasts"
        const val PODCAST_EPISODES_SEARCH_FILTER = "EgWKAQJIAWoSEBEQAxAQEAUQChAOEAkQBBAV"
        val CODEC_PATTERN = Regex("""codecs?=[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)
    }
}

