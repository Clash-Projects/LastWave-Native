package com.lastwave.app.ui.feed

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YtFetchResult
import com.lastwave.app.data.music.YtSyncFailureKind
import com.lastwave.app.data.music.distinctPlaylistSongs
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SpotifyPlaylistImporter
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface FeedPlaylistDetailUiState {
    data object Loading : FeedPlaylistDetailUiState

    @Immutable
    data class Success(
        val playlist: YouTubePlaylistResult,
        val isSaving: Boolean = false,
        val savedToLibrary: Boolean = false,
        val saveError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadError: String? = null,
        val isAuthExpired: Boolean = false,
    ) : FeedPlaylistDetailUiState

    data class Empty(
        val title: String,
        val message: String,
        val isAuthExpired: Boolean = false,
    ) : FeedPlaylistDetailUiState

    data class Error(
        val message: String,
        val isAuthExpired: Boolean = false,
    ) : FeedPlaylistDetailUiState
}

@HiltViewModel
class FeedPlaylistDetailViewModel @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val musicPlayer: MusicPlayer,
    private val importManager: PlaylistImportManager,
    private val playlistRepository: PlaylistRepository,
    private val feedRepository: FeedRepository,
    private val spotifyPlaylistImporter: SpotifyPlaylistImporter,
    private val ytAuth: YtMusicAuthManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow<FeedPlaylistDetailUiState>(FeedPlaylistDetailUiState.Loading)
    val uiState: StateFlow<FeedPlaylistDetailUiState> = _uiState.asStateFlow()

    private var currentPlaylistId: String? = null
    private var loadJob: Job? = null
    private var lastObservedScopeKey: String? = null

    init {
        // Progressive pages re-emit Success; only a new opening changes what "Play" would start.
        viewModelScope.launch {
            _uiState
                .map { (it as? FeedPlaylistDetailUiState.Success)?.playlist?.tracks?.take(WARM_CANDIDATES).orEmpty() }
                .distinctUntilChanged { a, b -> a.map { it.videoId } == b.map { it.videoId } }
                .collect { opening ->
                    if (opening.isNotEmpty()) musicPlayer.warmLikelyPlays(opening.map { it.toPlayableTrack() })
                }
        }
        // Clear outgoing YouTube account data and reload whenever the active account/channel changes.
        viewModelScope.launch {
            ytAuth.connection
                .map { it.isConnected to it.accountScopeKey() }
                .distinctUntilChanged()
                .collect { (connected, scopeKey) ->
                    val prev = lastObservedScopeKey
                    lastObservedScopeKey = scopeKey
                    val id = currentPlaylistId ?: return@collect
                    if (id != "yt_liked" && id != "yt_recent") return@collect
                    if (prev != null && prev != scopeKey) {
                        loadJob?.cancel()
                        _uiState.value = if (!connected) {
                            FeedPlaylistDetailUiState.Empty(
                                title = if (id == "yt_liked") "Liked on YouTube" else "Recently played",
                                message = "Sign in to YouTube Music to view your account data.",
                                isAuthExpired = true,
                            )
                        } else {
                            FeedPlaylistDetailUiState.Loading
                        }
                        if (connected) load(id, force = true)
                    }
                }
        }
    }

    fun load(playlistId: String, force: Boolean = false) {
        if (playlistId.isBlank()) {
            _uiState.value = FeedPlaylistDetailUiState.Error("This playlist is unavailable.")
            return
        }
        if (!force && playlistId == currentPlaylistId &&
            _uiState.value !is FeedPlaylistDetailUiState.Error &&
            _uiState.value !is FeedPlaylistDetailUiState.Empty
        ) return
        loadJob?.cancel()
        val isYtAccountList = playlistId == "yt_liked" || playlistId == "yt_recent"
        val account = ytAuth.connection.value
        val scopeKey = account.accountScopeKey()
        val previous = if (playlistId == currentPlaylistId) _uiState.value as? FeedPlaylistDetailUiState.Success else null
        currentPlaylistId = playlistId
        _uiState.value = previous?.copy(isLoadingMore = true, loadError = null, isAuthExpired = false)
            ?: FeedPlaylistDetailUiState.Loading
        loadJob = viewModelScope.launch {
            val isSpotify = playlistId.startsWith("sp_") || playlistId.startsWith("spotify:")
            val isSpotifyLiked = playlistId == "sp_liked" || playlistId == "spotify:liked"
            val liked = playlistId == "yt_liked"
            val recent = playlistId == "yt_recent"
            val shelf = feedRepository.shelfFor(playlistId)
            val title = when {
                isSpotifyLiked -> "Liked Songs"
                liked -> "Liked on YouTube"
                recent -> "Recently played"
                else -> shelf?.title?.ifBlank { null } ?: "Playlist"
            }
            val author = when {
                isSpotify -> "Spotify"
                liked -> "Your favorites"
                else -> "YouTube Music"
            }
            if (isYtAccountList && !account.isConnected) {
                _uiState.value = FeedPlaylistDetailUiState.Empty(
                    title = title,
                    message = "Sign in to YouTube Music to view your ${if (liked) "liked songs" else "listening history"}.",
                    isAuthExpired = true,
                )
                return@launch
            }
            fun showTracks(tracks: List<YouTubeMusicTrack>) {
                coroutineContext.ensureActive()
                if (isYtAccountList && ytAuth.connection.value.accountScopeKey() != scopeKey) return
                if (tracks.isEmpty()) return
                val state = _uiState.value as? FeedPlaylistDetailUiState.Success
                // Keep the larger warm snapshot until the full fetch catches up.
                if (state != null && state.playlist.tracks.size > tracks.size) return
                _uiState.value = FeedPlaylistDetailUiState.Success(
                    YouTubePlaylistResult(id = playlistId, title = title, author = author,
                        artworkUrl = tracks.firstOrNull()?.artworkUrl, trackCount = tracks.size,
                        tracks = tracks.distinctPlaylistSongs()),
                    isLoadingMore = true,
                )
            }
            fun showFailure(message: String, authExpired: Boolean = false) {
                // The songs Home already showed for this playlist beat an empty error page.
                if (_uiState.value !is FeedPlaylistDetailUiState.Success) {
                    showTracks(shelf?.items.orEmpty().mapNotNull { (it as? HomeShelfItem.Track)?.track })
                }
                val state = _uiState.value as? FeedPlaylistDetailUiState.Success
                _uiState.value = state?.copy(isLoadingMore = false, loadError = message, isAuthExpired = authExpired)
                    ?: FeedPlaylistDetailUiState.Error(message, authExpired)
            }
            // Only show account-scoped YouTube caches; never substitute local likes or history.
            if (liked) {
                val cached = feedRepository.getCachedFeedForYtAccount(account)?.ytLikedSongs.orEmpty()
                if (cached.isNotEmpty()) showTracks(cached)
            }
            if (recent) {
                val cached = feedRepository.getCachedFeedForYtAccount(account)?.ytRecentSongs.orEmpty()
                if (cached.isNotEmpty()) showTracks(cached)
            }
            try {
                val fetchResult: YtFetchResult<YouTubePlaylistResult> = if (isSpotify) {
                    val spResult = if (isSpotifyLiked) {
                        spotifyPlaylistImporter.fetchLikedSongs()
                    } else {
                        val cleanId = playlistId.removePrefix("sp_").removePrefix("spotify:playlist:")
                        spotifyPlaylistImporter.fetchPlaylist(cleanId)
                    }
                    val spTracks = mutableListOf<YouTubeMusicTrack>()
                    val limiter = Semaphore(4)
                    val totalRows = spResult.rows
                    for (batch in totalRows.chunked(10)) {
                        coroutineContext.ensureActive()
                        val resolved = coroutineScope {
                            batch.map { row ->
                                async {
                                    limiter.withPermit {
                                        runCatching {
                                            innerTube.findBestMatchOrNull(row.title, row.artist, prefetchStreams = false)?.copy(
                                                album = row.album,
                                            )
                                        }.getOrNull()
                                    }
                                }
                            }.awaitAll().filterNotNull()
                        }
                        if (resolved.isNotEmpty()) {
                            spTracks.addAll(resolved)
                            showTracks(spTracks.toList())
                        }
                    }
                    val distinct = spTracks.distinctPlaylistSongs()
                    YtFetchResult.Success(
                        YouTubePlaylistResult(
                            id = playlistId,
                            title = spResult.title.ifBlank { title },
                            author = spResult.author?.takeIf(String::isNotBlank) ?: author,
                            artworkUrl = spResult.artworkUrl ?: distinct.firstOrNull()?.artworkUrl,
                            trackCount = distinct.size,
                            tracks = distinct,
                        ),
                    )
                } else if (recent) {
                    when (val history = innerTube.fetchHistoryResult(limit = 50, account = account)) {
                        is YtFetchResult.Success -> {
                            val distinct = history.data.distinctPlaylistSongs()
                            YtFetchResult.Success(
                                YouTubePlaylistResult(
                                    id = playlistId,
                                    title = title,
                                    author = author,
                                    artworkUrl = distinct.firstOrNull()?.artworkUrl,
                                    trackCount = distinct.size,
                                    tracks = distinct,
                                ),
                            )
                        }
                        is YtFetchResult.Empty -> history
                        is YtFetchResult.Failure -> history
                    }
                } else if (liked) {
                    innerTube.fetchLikedSongsResult(
                        progressive = true,
                        account = account,
                        onPageLoaded = ::showTracks,
                    )
                } else {
                    val fetched = innerTube.fetchPlaylist(playlistId, progressive = true, onPageLoaded = ::showTracks)
                    if (fetched != null) {
                        YtFetchResult.Success(fetched)
                    } else {
                        YtFetchResult.Failure(
                            YtSyncFailureKind.NETWORK,
                            "Couldn't finish loading this playlist. Tap Retry.",
                        )
                    }
                }
                coroutineContext.ensureActive()
                if (isYtAccountList && ytAuth.connection.value.accountScopeKey() != scopeKey) return@launch
                when (fetchResult) {
                    is YtFetchResult.Success -> {
                        val distinctTracks = fetchResult.data.tracks.distinctPlaylistSongs()
                        if (distinctTracks.isEmpty()) {
                            _uiState.value = FeedPlaylistDetailUiState.Empty(
                                title = title,
                                message = if (liked) "No liked songs on this YouTube Music channel yet." else "No songs in this playlist yet.",
                            )
                        } else {
                            _uiState.value = FeedPlaylistDetailUiState.Success(
                                fetchResult.data.copy(
                                    id = playlistId,
                                    title = if (liked || recent) title else fetchResult.data.title.ifBlank { title },
                                    author = fetchResult.data.author?.takeIf(String::isNotBlank) ?: author,
                                    tracks = distinctTracks,
                                    trackCount = distinctTracks.size,
                                ),
                                isLoadingMore = false,
                                loadError = if (fetchResult.data.isComplete) null else "Some tracks couldn't load. Retry.",
                            )
                        }
                    }
                    is YtFetchResult.Empty -> {
                        _uiState.value = FeedPlaylistDetailUiState.Empty(
                            title = title,
                            message = fetchResult.reason ?: "No songs found on this YouTube Music channel.",
                        )
                    }
                    is YtFetchResult.Failure -> {
                        showFailure(fetchResult.message, fetchResult.kind == YtSyncFailureKind.AUTH_EXPIRED)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isYtAccountList && ytAuth.connection.value.accountScopeKey() != scopeKey) return@launch
                showFailure(error.message ?: "Couldn't finish loading. Tap Retry.")
            }
        }
    }

    fun saveToLibrary() {
        val current = _uiState.value as? FeedPlaylistDetailUiState.Success ?: return
        if (current.isSaving || current.savedToLibrary) return
        if (current.isLoadingMore || current.loadError != null) {
            _uiState.value = current.copy(saveError = "Finish loading the playlist before saving it.")
            return
        }
        val playlistId = currentPlaylistId
        _uiState.value = current.copy(isSaving = true, saveError = null)
        viewModelScope.launch {
            try {
                val saved = importManager.importYouTubePlaylist(
                    current.playlist.copy(title = current.playlist.title.ifBlank { "YouTube playlist" }),
                )
                val persisted = runCatching { playlistRepository.getById(saved.id) }.getOrNull()
                if (currentPlaylistId == playlistId) {
                    _uiState.value = if (persisted != null) current.copy(savedToLibrary = true)
                    else current.copy(saveError = "Couldn't save playlist. Try again.")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (currentPlaylistId == playlistId) {
                    _uiState.value = current.copy(saveError = "Couldn't save playlist. Try again.")
                }
            }
        }
    }

    fun playTracks(tracks: List<YouTubeMusicTrack>, startIndex: Int = 0) {
        val playlist = (_uiState.value as? FeedPlaylistDetailUiState.Success)?.playlist ?: return
        if (tracks.isEmpty()) return
        musicPlayer.playQueue(
            tracks = tracks.map { it.toPlayableTrack() },
            startIndex = startIndex.coerceIn(0, tracks.lastIndex),
            sourceLabel = playlist.title.ifBlank { "Feed mix" },
        )
    }

    fun shuffleTracks(tracks: List<YouTubeMusicTrack>) {
        val playlist = (_uiState.value as? FeedPlaylistDetailUiState.Success)?.playlist ?: return
        if (tracks.isEmpty()) return
        musicPlayer.playQueue(
            tracks = tracks.shuffled().map { it.toPlayableTrack() },
            startIndex = 0,
            sourceLabel = playlist.title.ifBlank { "Feed mix" },
        )
    }

    fun playFrom(index: Int) {
        val playlist = (_uiState.value as? FeedPlaylistDetailUiState.Success)?.playlist ?: return
        playTracks(playlist.tracks, index)
    }

    fun shuffle() {
        val playlist = (_uiState.value as? FeedPlaylistDetailUiState.Success)?.playlist ?: return
        shuffleTracks(playlist.tracks)
    }

    private fun YouTubeMusicTrack.toPlayableTrack() = PlayableTrack(
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        videoId = videoId,
        durationMs = durationSeconds?.takeIf { it > 0 }?.times(1_000L),
        isExplicit = isExplicit,
    )

    private companion object {
        const val WARM_CANDIDATES = 6
    }
}
