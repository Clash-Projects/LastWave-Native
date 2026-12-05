package com.lastwave.app.ui.feed

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.distinctPlaylistSongs
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SpotifyPlaylistImporter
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
    ) : FeedPlaylistDetailUiState

    data class Error(val message: String) : FeedPlaylistDetailUiState
}

@HiltViewModel
class FeedPlaylistDetailViewModel @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
    private val musicPlayer: MusicPlayer,
    private val importManager: PlaylistImportManager,
    private val playlistRepository: PlaylistRepository,
    private val feedRepository: FeedRepository,
    private val spotifyPlaylistImporter: SpotifyPlaylistImporter,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {
    private val _uiState = MutableStateFlow<FeedPlaylistDetailUiState>(FeedPlaylistDetailUiState.Loading)
    val uiState: StateFlow<FeedPlaylistDetailUiState> = _uiState.asStateFlow()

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
    }

    private var currentPlaylistId: String? = null

    private var loadJob: Job? = null

    fun load(playlistId: String, force: Boolean = false) {
        if (playlistId.isBlank()) {
            _uiState.value = FeedPlaylistDetailUiState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_this_playlist_is_unavailable_86533b))
            return
        }
        if (!force && playlistId == currentPlaylistId && _uiState.value !is FeedPlaylistDetailUiState.Error) return
        loadJob?.cancel()
        val previous = if (playlistId == currentPlaylistId) _uiState.value as? FeedPlaylistDetailUiState.Success else null
        currentPlaylistId = playlistId
        _uiState.value = previous?.copy(isLoadingMore = true, loadError = null) ?: FeedPlaylistDetailUiState.Loading
        loadJob = viewModelScope.launch {
            val isSpotify = playlistId.startsWith("sp_") || playlistId.startsWith("spotify:")
            val isSpotifyLiked = playlistId == "sp_liked" || playlistId == "spotify:liked"
            val liked = playlistId == "yt_liked"
            val recent = playlistId == "yt_recent"
            val title = when {
                isSpotifyLiked -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.spotify_liked_songs_title)
                liked -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_liked_on_youtube_b6ffe7)
                recent -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.wave_widget_recently_played)
                else -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_playlist_cd95b4)
            }
            val author = when {
                isSpotify -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.pl_filter_spotify)
                liked -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_your_favorites_e8a086)
                else -> com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.settings_section_youtube)
            }
            fun showTracks(tracks: List<YouTubeMusicTrack>) {
                coroutineContext.ensureActive()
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
            if (liked) {
                val cached = feedRepository.getCachedFeed()?.ytLikedSongs.orEmpty()
                if (cached.isNotEmpty()) {
                    showTracks(cached)
                } else {
                    val localLiked = playlistRepository.getLikedSongs()?.tracks.orEmpty()
                    if (localLiked.isNotEmpty()) {
                        val ytTracks = localLiked.map { it.toYouTubeMusicTrack() }
                        showTracks(ytTracks)
                    }
                }
            }
            if (recent) showTracks(feedRepository.getCachedFeed()?.ytRecentSongs.orEmpty())
            try {
                val result = if (isSpotify) {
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
                    YouTubePlaylistResult(
                        id = playlistId,
                        title = spResult.title.ifBlank { title },
                        author = spResult.author?.takeIf(String::isNotBlank) ?: author,
                        artworkUrl = spResult.artworkUrl ?: distinct.firstOrNull()?.artworkUrl,
                        trackCount = distinct.size,
                        tracks = distinct,
                    )
                } else if (recent) {
                    val taste = innerTube.fetchTasteSignals(recentLimit = 50, likedLimit = 0, feedLimit = 0)
                    taste.recentTracks.takeIf { it.isNotEmpty() }?.let { tracks ->
                        val distinct = tracks.distinctPlaylistSongs()
                        YouTubePlaylistResult(id = playlistId, title = title, author = author,
                            artworkUrl = distinct.firstOrNull()?.artworkUrl, trackCount = distinct.size, tracks = distinct)
                    }
                } else {
                    val fetched = innerTube.fetchPlaylist(if (liked) "LM" else playlistId, progressive = true, onPageLoaded = ::showTracks)
                    if (fetched == null && liked) {
                        val localLiked = playlistRepository.getLikedSongs()?.tracks.orEmpty()
                        if (localLiked.isNotEmpty()) {
                            val ytTracks = localLiked.map { it.toYouTubeMusicTrack() }.distinctPlaylistSongs()
                            YouTubePlaylistResult(
                                id = playlistId,
                                title = title,
                                author = author,
                                artworkUrl = ytTracks.firstOrNull()?.artworkUrl,
                                trackCount = ytTracks.size,
                                tracks = ytTracks,
                            )
                        } else null
                    } else fetched
                }
                coroutineContext.ensureActive()
                val current = _uiState.value as? FeedPlaylistDetailUiState.Success
                if (result == null && current == null) {
                    throw java.io.IOException(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_finish_loading_this_playlist_tap_retry_b87805))
                }
                if (result != null) {
                    val distinctTracks = result.tracks.distinctPlaylistSongs()
                    _uiState.value = FeedPlaylistDetailUiState.Success(
                        result.copy(id = playlistId, title = if (liked || recent) title else result.title.ifBlank { title },
                            author = result.author?.takeIf(String::isNotBlank) ?: author,
                            tracks = distinctTracks, trackCount = distinctTracks.size),
                        // Truncated continuation pages still show what loaded, with
                        // an inline retry for the remainder (fixes logged-out
                        // playlists that previously collapsed to a dead Error).
                        isLoadingMore = false,
                        loadError = if (result.isComplete) null else com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_some_tracks_couldn_t_load_retry_9d75b5),
                    )
                } else {
                    _uiState.value = current?.copy(
                        isLoadingMore = false,
                        loadError = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_refresh_playlist_tap_retry_1353f1),
                    ) ?: FeedPlaylistDetailUiState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_finish_loading_this_playlist_tap_retry_b87805))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val state = _uiState.value as? FeedPlaylistDetailUiState.Success
                val message = error.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_finish_loading_tap_retry_2175c5)
                _uiState.value = state?.copy(isLoadingMore = false, loadError = message)
                    ?: FeedPlaylistDetailUiState.Error(message)
            }
        }
    }

    fun saveToLibrary() {
        val current = _uiState.value as? FeedPlaylistDetailUiState.Success ?: return
        if (current.isSaving || current.savedToLibrary) return
        if (current.isLoadingMore || current.loadError != null) {
            _uiState.value = current.copy(saveError = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_finish_loading_the_playlist_before_saving_it_c38b7f))
            return
        }
        val playlistId = currentPlaylistId
        _uiState.value = current.copy(isSaving = true, saveError = null)
        viewModelScope.launch {
            try {
                val saved = importManager.importYouTubePlaylist(
                    current.playlist.copy(title = current.playlist.title.ifBlank { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_youtube_playlist_0559a4) }),
                )
                val persisted = runCatching { playlistRepository.getById(saved.id) }.getOrNull()
                if (currentPlaylistId == playlistId) {
                    _uiState.value = if (persisted != null) current.copy(savedToLibrary = true)
                    else current.copy(saveError = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_save_playlist_try_again_e5b7d9))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (currentPlaylistId == playlistId) {
                    _uiState.value = current.copy(saveError = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_save_playlist_try_again_e5b7d9))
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
            sourceLabel = playlist.title.ifBlank { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_feed_mix_14261b) },
        )
    }

    fun shuffleTracks(tracks: List<YouTubeMusicTrack>) {
        val playlist = (_uiState.value as? FeedPlaylistDetailUiState.Success)?.playlist ?: return
        if (tracks.isEmpty()) return
        musicPlayer.playQueue(
            tracks = tracks.shuffled().map { it.toPlayableTrack() },
            startIndex = 0,
            sourceLabel = playlist.title.ifBlank { com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_feed_mix_14261b) },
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

    private fun GeneratedTrack.toYouTubeMusicTrack(): YouTubeMusicTrack = YouTubeMusicTrack(
        videoId = if (url.startsWith("http")) "" else url,
        title = name,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
    )

    private fun YouTubeMusicTrack.toPlayableTrack() = PlayableTrack(
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        videoId = videoId,
        durationMs = durationSeconds?.takeIf { it > 0 }?.times(1_000L),
    )

    private companion object {
        const val WARM_CANDIDATES = 6
    }
}
