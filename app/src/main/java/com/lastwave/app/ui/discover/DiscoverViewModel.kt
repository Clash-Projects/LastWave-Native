package com.lastwave.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.discover.DiscoverRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.naming.PlaylistNamer
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import androidx.compose.runtime.Immutable

@Immutable
data class DiscoverUiState(
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val tracks: List<GeneratedTrack> = emptyList(),
    val error: String? = null,
    val isRefreshing: Boolean = false,
    val saveResultMessage: String? = null,
    val isYtConnected: Boolean = false,
    val endReached: Boolean = false,
)

/** Faithful port of discover.js (§7): infinite-scroll feed, pull-to-
 *  refresh, Surprise Me, and Save As Playlist (order-preserving snapshot
 *  of exactly what's currently rendered, with duplicate-signature
 *  detection). */
@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val repository: DiscoverRepository,
    private val playlistRepository: PlaylistRepository,
    private val artworkRepository: ArtworkRepository,
    private val ytMusicAuth: YtMusicAuthManager,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            ytMusicAuth.connection.collect { conn ->
                _uiState.update { it.copy(isYtConnected = conn.isConnected) }
            }
        }
        viewModelScope.launch {
            repository.feed.collect { feed ->
                if (feed.isNotEmpty() || _uiState.value.tracks.isNotEmpty()) {
                    _uiState.update {
                        it.copy(isLoading = if (feed.isNotEmpty()) false else it.isLoading, tracks = feed)
                    }
                }
            }
        }
        loadInitial()
    }

    fun loadInitial() {
        viewModelScope.launch {
            val cached = repository.allowedCachedFeed()
            if (cached.isNotEmpty()) {
                _uiState.update { it.copy(isLoading = false, error = null, tracks = cached) }
            } else {
                _uiState.update { it.copy(isLoading = true, error = null, endReached = false) }
            }
            try {
                val needed = (INITIAL_BATCH_SIZE - cached.size).coerceAtLeast(0)
                val batch = if (needed > 0) repository.nextBatch(needed) else emptyList()
                val feed = repository.getCachedFeed()
                _uiState.update { it.copy(isLoading = false, tracks = feed) }
                artworkRepository.enrichBatch((cached + batch).take(INITIAL_BATCH_SIZE).map { it.name to it.artist })
            } catch (e: Exception) {
                if (_uiState.value.tracks.isEmpty()) {
                    _uiState.update { it.copy(isLoading = false, error = e.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_load_recommendations_de4b4e)) }
                }
            }
        }
    }

    fun loadMore() {
        if (_uiState.value.isLoadingMore || _uiState.value.endReached) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val more = repository.nextBatch(PAGE_SIZE)
                // An empty batch means the pool is exhausted — stop
                // auto-paging so sitting at the bottom doesn't re-trigger
                // loadMore on every size change in an endless network storm.
                _uiState.update { it.copy(isLoadingMore = false, endReached = more.isEmpty(), tracks = repository.getCachedFeed()) }
                artworkRepository.enrichBatch(more.map { it.name to it.artist })
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, endReached = false) }
            repository.reset()
            try {
                repository.nextBatch(INITIAL_BATCH_SIZE)
                _uiState.update { it.copy(isRefreshing = false, tracks = repository.getCachedFeed()) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isRefreshing = false, error = e.message) }
            }
        }
    }

    fun surpriseMe() {
        viewModelScope.launch {
            repository.reset()
            _uiState.update { it.copy(isLoading = true, endReached = false) }
            try {
                repository.nextBatch(INITIAL_BATCH_SIZE)
                _uiState.update { it.copy(isLoading = false, tracks = repository.getCachedFeed()) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    /** §7.3 Save As Playlist: snapshots exactly what's currently rendered,
     *  no re-fetch. Order-preserving duplicate-signature guard. */
    fun saveAsPlaylist() {
        val tracks = _uiState.value.tracks
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            // Every step here reads the playlist table. A failed read must
            // surface as "try again" — save() aborts rather than lose its
            // dedupe check, which used to stack a same-title sibling.
            try {
                val signature = playlistRepository.discoverSignature(tracks)
                val existing = playlistRepository.findByDiscoverSignature(signature)
                if (existing != null) {
                    _uiState.update { it.copy(saveResultMessage = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_already_saved_as_1_s_769f47, (existing.title).toString())) }
                    return@launch
                }
                val title = PlaylistNamer.generateUniqueName(playlistRepository.titles())
                val subtitle = PlaylistNamer.subtitleFor("discover")
                playlistRepository.save(title, subtitle, "discover", tracks, discoverSignature = signature)
                _uiState.update { it.copy(saveResultMessage = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_saved_as_1_s_1e0603, (title).toString())) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                _uiState.update { it.copy(saveResultMessage = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_save_playlist_try_again_e5b7d9)) }
            }
        }
    }

    fun dismissSaveResult() = _uiState.update { it.copy(saveResultMessage = null) }
    fun dismissError() = _uiState.update { it.copy(error = null) }

    private companion object {
        const val INITIAL_BATCH_SIZE = 16
        const val PAGE_SIZE = 12
    }
}
