package com.lastwave.app.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.util.cleanScrobbleMetadata
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
import javax.inject.Inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stats always come from plays saved on this phone; scrobblers only receive plays. */
@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val stats: HomeStats? = null,
    val nowPlaying: HomeTrack? = null,
    val sortMode: HomeSortMode = HomeSortMode.RECENT,
    val allTracks: List<HomeTrack> = emptyList(),
    val topTracksOverall: List<HomeTrack> = emptyList(),
    val topTracks7Days: List<HomeTrack> = emptyList(),
    val topTracks30Days: List<HomeTrack> = emptyList(),
    val topArtists: List<HomeArtistItem> = emptyList(),
    val topAlbums: List<HomeAlbum> = emptyList(),
    val error: String? = null,
)

@Immutable
sealed interface HomeRow {
    @Immutable
    data class DateHeader(val label: String) : HomeRow
    @Immutable
    data class Track(val track: HomeTrack, val badge: String?) : HomeRow
    @Immutable
    data class Album(val album: HomeAlbum, val badge: String?) : HomeRow
    @Immutable
    data class Artist(val artist: HomeArtistItem, val badge: String?) : HomeRow
}

/** Derives the display list for the current tab — instant, smooth, and accurate. */
fun HomeUiState.visibleRows(): List<HomeRow> {
    return when (sortMode) {
        HomeSortMode.RECENT -> {
            val dated = allTracks.filter { it.timestampMillis != null }.sortedByDescending { it.timestampMillis }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }

            val cal = Calendar.getInstance()
            val todayYear = cal.get(Calendar.YEAR)
            val todayDay = cal.get(Calendar.DAY_OF_YEAR)
            cal.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayYear = cal.get(Calendar.YEAR)
            val yesterdayDay = cal.get(Calendar.DAY_OF_YEAR)
            val months = arrayOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")

            val dayGroups = dated.groupBy {
                cal.timeInMillis = it.timestampMillis ?: 0L
                cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR)
            }
            dayGroups.forEach { (_, tracksInDay) ->
                val firstTrackInDay = tracksInDay.firstOrNull()
                if (firstTrackInDay != null && firstTrackInDay.timestampMillis != null) {
                    cal.timeInMillis = firstTrackInDay.timestampMillis
                    val yr = cal.get(Calendar.YEAR)
                    val dy = cal.get(Calendar.DAY_OF_YEAR)
                    val header = when {
                        yr == todayYear && dy == todayDay -> null
                        yr == yesterdayYear && dy == yesterdayDay -> "Yesterday"
                        else -> "${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]} $yr"
                    }
                    header?.let { rows += HomeRow.DateHeader(it) }
                }
                val seenKeysInDay = mutableSetOf<String>()
                val countMap = tracksInDay.groupingBy { it.key }.eachCount()
                tracksInDay.forEach { t ->
                    if (seenKeysInDay.add(t.key)) {
                        val count = countMap[t.key] ?: 1
                        rows += HomeRow.Track(t, badge = if (count > 1) "${count}\u00d7" else null)
                    }
                }
            }
            rows
        }
        HomeSortMode.MOST_PLAYED -> {
            val candidateList = if (topTracksOverall.isNotEmpty()) topTracksOverall else allTracks
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.LAST_7_DAYS -> {
            val candidateList = if (topTracks7Days.isNotEmpty()) topTracks7Days else {
                val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                allTracks.filter { it.timestampMillis != null && it.timestampMillis >= cutoff }
            }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.LAST_30_DAYS -> {
            val candidateList = if (topTracks30Days.isNotEmpty()) topTracks30Days else {
                val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                allTracks.filter { it.timestampMillis != null && it.timestampMillis >= cutoff }
            }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.TOP_ALBUMS -> {
            val rows = mutableListOf<HomeRow>()
            topAlbums.forEach { a ->
                rows += HomeRow.Album(a, badge = playCountBadge(a.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            }
            rows
        }
        HomeSortMode.TOP_ARTISTS -> {
            val rows = mutableListOf<HomeRow>()
            topArtists.forEach { a ->
                rows += HomeRow.Artist(a, badge = playCountBadge(a.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            }
            rows
        }
    }
}

private fun playCountBadge(count: Int): String? {
    if (count <= 0) return null
    return if (count >= 1000) "%.1fk".format(count / 1000.0) else count.toString()
}

/** Bundles just the fields [HomeUiState.visibleRows] actually reads, so the
 *  background row-computation below only re-runs when one of them changes —
 *  not on every unrelated uiState update. */
private data class RowsKey(
    val allTracks: List<HomeTrack>,
    val sortMode: HomeSortMode,
    val nowPlaying: HomeTrack?,
    val topTracksOverall: List<HomeTrack>,
    val topTracks7Days: List<HomeTrack>,
    val topTracks30Days: List<HomeTrack>,
    val topArtists: List<HomeArtistItem>,
    val topAlbums: List<HomeAlbum>,
)


@HiltViewModel
class HomeViewModel @Inject constructor(
    private val localStatsRepository: com.lastwave.app.data.repository.LocalStatsRepository,
    private val themeRepository: ThemeRepository,
    private val scrobbleRepository: com.lastwave.app.data.repository.ScrobbleRepository,
    private val artworkRepository: com.lastwave.app.data.artwork.ArtworkRepository,
    private val musicPlayer: com.lastwave.app.playback.MusicPlayer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var profileLoadJob: Job? = null
    @Volatile private var pendingSilentRefresh: Boolean = false

    private val _rows = MutableStateFlow<List<HomeRow>>(emptyList())

    /** The current tab's rows, pre-computed off the main thread: grouping thousands of plays
     *  inline in a Compose `remember` stuttered Home every time a new play came in. */
    val rows: StateFlow<List<HomeRow>> = _rows.asStateFlow()

    init {
        loadLocalStats()
        viewModelScope.launch {
            musicPlayer.stateWithoutProgress
                .map { Triple(it.current, it.isPlaying, it.current?.artworkUrl) }
                .distinctUntilChanged()
                .collect {
                    val state = _uiState.value
                    val np = localNowPlayingTrack(musicPlayer.stateWithoutProgress.value, state.nowPlaying)
                    if (np != state.nowPlaying) {
                        notifyNowPlayingArtwork(np)
                        _uiState.update { current -> current.copy(nowPlaying = np) }
                    }
                }
        }
        viewModelScope.launch { localStatsRepository.observeChanges().collect { refreshSilently() } }
        viewModelScope.launch { scrobbleRepository.scrobbleEvents.collect { refreshSilently() } }
        viewModelScope.launch {
            uiState
                .map {
                    RowsKey(
                        allTracks = it.allTracks,
                        sortMode = it.sortMode,
                        nowPlaying = it.nowPlaying,
                        topTracksOverall = it.topTracksOverall,
                        topTracks7Days = it.topTracks7Days,
                        topTracks30Days = it.topTracks30Days,
                        topArtists = it.topArtists,
                        topAlbums = it.topAlbums,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val computed = withContext(Dispatchers.Default) {
                        HomeUiState(
                            allTracks = key.allTracks,
                            sortMode = key.sortMode,
                            nowPlaying = key.nowPlaying,
                            topTracksOverall = key.topTracksOverall,
                            topTracks7Days = key.topTracks7Days,
                            topTracks30Days = key.topTracks30Days,
                            topArtists = key.topArtists,
                            topAlbums = key.topAlbums,
                        ).visibleRows()
                    }
                    _rows.value = computed
                }
        }
    }

    /** Lets ThemeRepository take an accent from the playing track's artwork; it dedupes per track. */
    private fun notifyNowPlayingArtwork(track: HomeTrack?) {
        // The playback service owns the accent while the app plays.
        if (musicPlayer.stateWithoutProgress.value.current != null) return
        themeRepository.updateNowPlayingArtwork(track?.name, track?.artist)
    }

    private data class LocalUiLists(
        val recent: List<HomeTrack>,
        val week: List<HomeTrack>,
        val month: List<HomeTrack>,
        val nowPlaying: HomeTrack?,
    )

    private fun localNowPlayingTrack(
        playerState: MusicPlayerState,
        previous: HomeTrack? = _uiState.value.nowPlaying,
    ): HomeTrack? {
        val track = playerState.current ?: return null
        if (!playerState.isPlaying) return null
        val isEpisode = track.mediaType != MediaType.SONG ||
            !track.showId.isNullOrBlank() ||
            track.artist.equals("Podcast", ignoreCase = true)
        if (isEpisode) return null
        val (cleanTitle, cleanArtist) = cleanScrobbleMetadata(track.title, track.artist)
        val title = cleanTitle.ifBlank { track.title }.trim()
        val artist = cleanArtist.ifBlank { track.artist }.trim()
        if (title.isBlank()) return null
        val sameTrack = previous != null && previous.isNowPlaying &&
            previous.name.equals(title, ignoreCase = true) &&
            previous.artist.equals(artist, ignoreCase = true)
        return HomeTrack(
            name = title,
            artist = artist,
            artworkUrl = track.artworkUrl ?: previous?.takeIf { sameTrack }?.artworkUrl,
            timestampMillis = if (sameTrack) previous!!.timestampMillis else System.currentTimeMillis(),
            playCount = 0,
            isNowPlaying = true,
            videoId = track.videoId,
        )
    }

    private fun buildLocalUiLists(
        local: com.lastwave.app.data.repository.LocalStatsRepository.LocalStats,
        previousNowPlaying: HomeTrack?,
        includeNowPlaying: Boolean,
    ): LocalUiLists {
        val topByKey = local.topTracks.associateBy { it.key }
        val recentFromHistory = local.history.map { event ->
            val meta = topByKey[event.trackKey]
            HomeTrack(
                name = event.title,
                artist = event.artist,
                artworkUrl = meta?.artworkUrl,
                timestampMillis = event.listenedAtMillis,
                playCount = meta?.playCount ?: 1,
                videoId = meta?.videoId,
                album = event.album,
                durationMs = event.durationMs,
            )
        }
        val seenInHistory = local.history.mapTo(HashSet()) { it.trackKey }
        val legacyOnly = local.topTracks.filter { it.key !in seenInHistory }
        val recent = recentFromHistory + legacyOnly
        val now = System.currentTimeMillis()
        fun rankedSince(days: Long): List<HomeTrack> =
            local.history.filter { it.listenedAtMillis >= now - days * 86_400_000L }
                .groupBy { it.trackKey }.values.map { events ->
                    val first = events.first()
                    val meta = topByKey[first.trackKey]
                    HomeTrack(
                        name = first.title,
                        artist = first.artist,
                        artworkUrl = meta?.artworkUrl,
                        timestampMillis = first.listenedAtMillis,
                        playCount = events.size,
                        videoId = meta?.videoId,
                        album = first.album,
                        durationMs = events.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L,
                    )
                }.sortedByDescending { it.playCount }
        val nowPlaying = if (includeNowPlaying) {
            localNowPlayingTrack(musicPlayer.stateWithoutProgress.value, previousNowPlaying)
        } else null
        return LocalUiLists(
            recent = recent,
            week = rankedSince(7L),
            month = rankedSince(30L),
            nowPlaying = nowPlaying,
        )
    }

    /** Aggregates recorded local playback and imported dated history. */
    private suspend fun tryLoadLocalStats(): Boolean {
        val local = runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (local == null) return false
        val lists = withContext(Dispatchers.Default) {
            buildLocalUiLists(
                local = local,
                previousNowPlaying = _uiState.value.nowPlaying,
                includeNowPlaying = true,
            )
        }
        currentCoroutineContext().ensureActive()
        val onlyUndatedLegacy = lists.recent.none { it.timestampMillis != null } && local.topTracks.isNotEmpty()
        notifyNowPlayingArtwork(lists.nowPlaying)
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isRefreshing = false,
                stats = local.stats,
                nowPlaying = lists.nowPlaying,
                sortMode = if (onlyUndatedLegacy && state.sortMode == HomeSortMode.RECENT) HomeSortMode.MOST_PLAYED else state.sortMode,
                allTracks = lists.recent,
                topTracksOverall = local.topTracks,
                topTracks7Days = lists.week,
                topTracks30Days = lists.month,
                topArtists = local.topArtists.take(10),
                topAlbums = local.topAlbums.take(10),
                error = null,
            )
        }
        enrichArtistArtworks(local.topArtists.take(10))
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val (week, month) = coroutineScope {
                val w = async { runCatching { localStatsRepository.loadPeriodTracks(now - 7L * 86_400_000L) }.getOrNull() }
                val m = async { runCatching { localStatsRepository.loadPeriodTracks(now - 30L * 86_400_000L) }.getOrNull() }
                w.await() to m.await()
            }
            currentCoroutineContext().ensureActive()
            _uiState.update { state ->
                state.copy(
                    topTracks7Days = week ?: state.topTracks7Days,
                    topTracks30Days = month ?: state.topTracks30Days,
                )
            }
        }
        return true
    }

    private fun enrichArtistArtworks(artists: List<HomeArtistItem>) {
        if (artists.isEmpty()) return
        val expectedNames = artists.map { it.name }
        viewModelScope.launch(Dispatchers.IO) {
            val updated = artists.map { artist ->
                if (artist.artworkUrl.isNullOrBlank()) {
                    val resolved = artworkRepository.resolveArtist(artist.name)
                    if (resolved != null) artist.copy(artworkUrl = resolved) else artist
                } else artist
            }
            currentCoroutineContext().ensureActive()
            _uiState.update { state ->
                if (state.topArtists.map { it.name } == expectedNames) {
                    state.copy(topArtists = updated)
                } else {
                    state
                }
            }
        }
    }

    private fun flushQueuedSilentRefresh(finishedJob: Job?) {
        if (profileLoadJob === finishedJob && pendingSilentRefresh) {
            pendingSilentRefresh = false
            refreshSilently()
        }
    }

    private fun loadLocalStats(refresh: Boolean = false, silent: Boolean = false) {
        if (silent && profileLoadJob?.isActive == true) {
            pendingSilentRefresh = true
            return
        }
        pendingSilentRefresh = false
        profileLoadJob?.cancel()
        if (refresh && !silent) _uiState.update { it.copy(isRefreshing = true, error = null) }
        val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            try {
                if (!tryLoadLocalStats()) {
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false, error = "Couldn't load local stats") }
                }
            } finally {
                if (profileLoadJob === self && _uiState.value.isRefreshing) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
        profileLoadJob = job
        job.invokeOnCompletion { flushQueuedSilentRefresh(job) }
        job.start()
    }

    fun refresh() = loadLocalStats(refresh = true)

    fun refreshSilently() = loadLocalStats(refresh = true, silent = true)

    fun setSortMode(mode: HomeSortMode) = _uiState.update { it.copy(sortMode = mode) }

    /** Call from a lifecycle-aware LaunchedEffect(repeatOnLifecycle(STARTED)) so it stops
     *  the moment the screen backgrounds. */
    suspend fun pollWhileActive() {
        if (!_uiState.value.isLoading) refreshSilently()
        while (true) {
            delay(30_000L)
            if (!_uiState.value.isLoading && !_uiState.value.isRefreshing) refreshSilently()
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }
}
