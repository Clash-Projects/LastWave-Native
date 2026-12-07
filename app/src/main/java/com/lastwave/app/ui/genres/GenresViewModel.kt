package com.lastwave.app.ui.genres

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.generate.GenerateRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.GenreStat
import com.lastwave.app.data.generate.GenresRepository
import com.lastwave.app.data.generate.mergeGenreTrackPopularity
import com.lastwave.app.data.naming.PlaylistNamer
import com.lastwave.app.data.playlist.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Exact period options from genres.html's dropdown. */
val GENRE_PERIODS = listOf("7day" to com.lastwave.app.R.string.genre_past_7_days, "1month" to com.lastwave.app.R.string.genre_this_month, "12month" to com.lastwave.app.R.string.genre_last_12_months, "overall" to com.lastwave.app.R.string.fr_period_all)

enum class GenreDetailSort { POPULAR, AZ }

@Immutable
data class GenresUiState(
    val isLoading: Boolean = true,
    val period: String = "overall",
    val stats: List<GenreStat> = emptyList(),
    val error: String? = null,
    // Detail sheet
    val detailGenre: String? = null,
    val detailTracks: List<GeneratedTrack> = emptyList(),
    val isDiscoverMode: Boolean = false,
    val detailLoading: Boolean = false,
    val detailPage: Int = 1,
    val detailSort: GenreDetailSort = GenreDetailSort.POPULAR,
    val detailHasMore: Boolean = true,
    val navigateToPlaylist: Boolean = false,
)

@HiltViewModel
class GenresViewModel @Inject constructor(
    private val genresRepository: GenresRepository,
    private val generateRepository: GenerateRepository,
    private val playlistRepository: PlaylistRepository,
    private val genreExplorer: GenreExplorer,
    private val musicPlayer: com.lastwave.app.playback.MusicPlayer,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GenresUiState())
    val uiState: StateFlow<GenresUiState> = _uiState.asStateFlow()
    private var detailJob: Job? = null
    private var statsJob: Job? = null
    private var prefetchJob: Job? = null
    private val periodCache = ConcurrentHashMap<String, List<GenreStat>>()
    private var detailPopularTracks: List<GeneratedTrack> = emptyList()
    private var detailAzTracks: List<GeneratedTrack> = emptyList()

    init {
        loadGenres()
        // A genre tapped from any track's context menu app-wide (Home,
        // Discover, Playlist, Search) — see GenreExplorer's doc comment.
        // Consumed immediately so navigating back to this screen normally
        // doesn't reopen the sheet.
        genreExplorer.pendingGenre.value?.let { genre ->
            genreExplorer.consume()
            openDetail(genre)
        }
    }

    fun setPeriod(period: String) {
        if (period == _uiState.value.period) return
        val cached = periodCache[period]
        if (cached != null) {
            statsJob?.cancel()
            _uiState.update { it.copy(period = period, stats = cached, isLoading = false, error = null) }
            return
        }
        _uiState.update { it.copy(period = period, stats = emptyList(), isLoading = true, error = null) }
        loadGenres()
    }

    private fun loadGenres() {
        statsJob?.cancel()
        val period = _uiState.value.period
        val cached = periodCache[period]
        if (cached != null) {
            _uiState.update { it.copy(isLoading = false, stats = cached, error = null) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null) }
        statsJob = viewModelScope.launch {
            try {
                val stats = genresRepository.fetchGenreStats(period)
                coroutineContext.ensureActive()
                periodCache[period] = stats
                _uiState.update { it.copy(isLoading = false, stats = stats) }
                if (period == "overall" && stats.isNotEmpty() && prefetchJob?.isActive != true) {
                    prefetchJob = viewModelScope.launch(Dispatchers.IO) {
                        for ((p, _) in GENRE_PERIODS) {
                            if (p == "overall" || periodCache.containsKey(p)) continue
                            val prefetched = runCatching { genresRepository.fetchGenreStats(p) }.getOrNull()
                            coroutineContext.ensureActive()
                            if (prefetched != null) periodCache[p] = prefetched
                        }
                    }
                }
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _uiState.update { it.copy(isLoading = false, error = e.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.genre_could_not_load_genres)) }
            }
        }
    }

    fun retryGenres() {
        if (!_uiState.value.isLoading) loadGenres()
    }

    fun openDetail(genre: String) {
        detailPopularTracks = emptyList()
        detailAzTracks = emptyList()
        _uiState.update {
            it.copy(
                detailGenre = genre,
                detailTracks = emptyList(),
                isDiscoverMode = false,
                detailLoading = true,
                detailPage = 1,
                detailSort = GenreDetailSort.POPULAR,
                detailHasMore = true,
            )
        }
        loadDetailPage(reset = true)
    }

    fun closeDetail() {
        detailJob?.cancel()
        detailPopularTracks = emptyList()
        detailAzTracks = emptyList()
        _uiState.update { it.copy(detailGenre = null, detailTracks = emptyList(), isDiscoverMode = false, detailLoading = false) }
    }

    fun setDetailSort(sort: GenreDetailSort) {
        if (sort == _uiState.value.detailSort) return
        val ordered = when (sort) {
            GenreDetailSort.AZ -> detailAzTracks.ifEmpty {
                detailPopularTracks.sortedBy { it.name.lowercase() }.also { detailAzTracks = it }
            }
            GenreDetailSort.POPULAR -> detailPopularTracks
        }
        _uiState.update { it.copy(detailSort = sort, detailTracks = ordered) }
    }

    fun showYourTracks() {
        detailPopularTracks = emptyList()
        detailAzTracks = emptyList()
        _uiState.update {
            it.copy(
                isDiscoverMode = false,
                detailTracks = emptyList(),
                detailLoading = true,
                detailPage = 1,
                detailHasMore = true,
            )
        }
        loadDetailPage(reset = true)
    }

    fun loadDetailPage(reset: Boolean = false) {
        val state = _uiState.value
        val genre = state.detailGenre ?: return
        if (state.isDiscoverMode || (!reset && (state.detailLoading || !state.detailHasMore))) return
        detailJob?.cancel()
        val page = if (reset) 1 else state.detailPage
        _uiState.update { it.copy(detailLoading = true) }
        detailJob = viewModelScope.launch {
            try {
                val fetched = genresRepository.fetchGenreTracks(genre, page)
                // Repository fallbacks may swallow cancellation; a replaced sheet must never receive this result.
                coroutineContext.ensureActive()
                val popular = (if (reset) fetched else detailPopularTracks + fetched).byPopularity()
                val az = popular.sortedBy { it.name.lowercase() }
                detailPopularTracks = popular
                detailAzTracks = az
                _uiState.update { s ->
                    val ordered = if (s.detailSort == GenreDetailSort.AZ) az else popular
                    s.copy(detailTracks = ordered, detailLoading = false, detailPage = page + 1, detailHasMore = fetched.isNotEmpty())
                }
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _uiState.update { it.copy(detailLoading = false, detailHasMore = false) }
            }
        }
    }

    /** §5.3's "Start Mix" — instantly begins playback of the visible genre queue and saves to playlists. */
    fun startMix(genre: String) {
        val currentTracks = _uiState.value.detailTracks
        val isDiscover = _uiState.value.isDiscoverMode
        viewModelScope.launch {
            _uiState.update { it.copy(detailLoading = true) }
            try {
                val tracks = if (currentTracks.isNotEmpty()) {
                    currentTracks
                } else {
                    genresRepository.explorePersonalizedGenre(genre)
                }
                val playable = tracks.map { track ->
                    com.lastwave.app.playback.PlayableTrack(
                        title = track.name,
                        artist = track.artist,
                        album = track.album,
                        artworkUrl = track.artworkUrl,
                    )
                }
                if (playable.isNotEmpty()) {
                    musicPlayer.playQueue(
                        playable,
                        startIndex = 0,
                        sourceLabel = "${genre.replaceFirstChar { it.uppercase() }} ${if (isDiscover) "Discovery" else "Mix"}",
                    )
                }
                val finalTracks = generateRepository.precheck(tracks).take(35).ifEmpty { tracks.take(35) }
                val title = PlaylistNamer.generateUniqueName(playlistRepository.titles())
                val subtitle = PlaylistNamer.subtitleFor("tag", tagInput = genre)
                playlistRepository.save(title, subtitle, "tag", finalTracks)
                _uiState.update { it.copy(detailGenre = null, detailLoading = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(detailLoading = false, error = e.message) }
            }
        }
    }

    /** §5.5 "Discover More" — directly loads and displays 30-35 fresh undiscovered genre recommendations. */
    fun discoverMore(genre: String) {
        if (_uiState.value.detailGenre != genre) return
        detailJob?.cancel()
        _uiState.update { it.copy(detailLoading = true, isDiscoverMode = true) }
        detailJob = viewModelScope.launch {
            try {
                val fresh = genresRepository.discoverMore(genre)
                coroutineContext.ensureActive()
                val tracks = fresh.ifEmpty { _uiState.value.detailTracks }.byPopularity()
                detailPopularTracks = tracks
                detailAzTracks = tracks.sortedBy { it.name.lowercase() }
                _uiState.update { s ->
                    val ordered = if (s.detailSort == GenreDetailSort.AZ) detailAzTracks else tracks
                    s.copy(
                        detailTracks = ordered,
                        detailLoading = false,
                        detailHasMore = false,
                    )
                }
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _uiState.update { it.copy(detailLoading = false, error = e.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_failed_to_discover_genre_tracks)) }
            }
        }
    }

    /** §5.4 "Explore This Genre" — reachable from any track's context menu app-wide. */
    fun exploreGenre(genre: String) {
        viewModelScope.launch {
            try {
                val tracks = genresRepository.explorePersonalizedGenre(genre)
                val title = PlaylistNamer.generateUniqueName(playlistRepository.titles())
                val subtitle = PlaylistNamer.subtitleFor("tag", tagInput = genre)
                playlistRepository.save(title, subtitle, "tag", tracks)
                _uiState.update { it.copy(navigateToPlaylist = true) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun consumeNavigateToPlaylist() = _uiState.update { it.copy(navigateToPlaylist = false) }
    fun dismissError() = _uiState.update { it.copy(error = null) }
}

private fun List<GeneratedTrack>.byPopularity(): List<GeneratedTrack> =
    mergeGenreTrackPopularity().sortedWith(
        compareByDescending<GeneratedTrack> { it.playcount ?: 0L }
            .thenByDescending { it.listeners ?: 0L }
            .thenBy { it.sourceRank ?: Int.MAX_VALUE },
    )
