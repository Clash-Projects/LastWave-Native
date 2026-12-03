package com.lastwave.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.ui.home.HomeStatsOption
import com.lastwave.app.ui.home.HomeStatsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ListeningStatsViewModel @Inject constructor(
    private val localStatsRepository: LocalStatsRepository,
    private val homeRepository: HomeRepository,
    private val sessionPreferences: SessionPreferences,
    private val accounts: ExtraScrobblerPreferences,
    private val extraStats: ExtraStatsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ListeningStatsUiState())
    val uiState = _uiState.asStateFlow()
    private data class StatsSnapshot(
        val generation: Long,
        val source: HomeStatsSource,
        val history: List<ListeningHistoryEntity>,
        val overall: HomeStats,
        val tracks: List<HomeTrack>,
        val albums: List<HomeAlbum>,
        val local: LocalStatsRepository.LocalStats? = null,
    )
    private var dataSnapshot: StatsSnapshot? = null
    private var loadGeneration = 0L
    private var loadJob: Job? = null
    private var calculationJob: Job? = null

    init {
        viewModelScope.launch {
            combine(sessionPreferences.session, accounts.account(ExtraService.LISTENBRAINZ), accounts.account(ExtraService.LIBREFM)) { session, brainz, libre ->
                buildList {
                    add(HomeStatsOption(HomeStatsSource.LOCAL))
                    if (session.isAuthenticated && session.hasApiKey) add(HomeStatsOption(HomeStatsSource.LAST_FM, session.username))
                    if (brainz.connected) add(HomeStatsOption(HomeStatsSource.LISTENBRAINZ, brainz.user))
                    if (libre.connected) add(HomeStatsOption(HomeStatsSource.LIBREFM, libre.user))
                }
            }.collect { options ->
                val selected = _uiState.value.selectedSource.takeIf { source -> options.any { it.source == source } } ?: HomeStatsSource.LOCAL
                _uiState.update { it.copy(sources = options, selectedSource = selected) }
                loadData()
            }
        }
        viewModelScope.launch {
            localStatsRepository.observeChanges().collect {
                if (_uiState.value.selectedSource == HomeStatsSource.LOCAL && !_uiState.value.isLoading) {
                    loadData()
                }
            }
        }
    }

    fun selectSource(source: HomeStatsSource) {
        if (_uiState.value.selectedSource == source || _uiState.value.sources.none { it.source == source }) return
        _uiState.update { it.copy(selectedSource = source, isRefreshing = false, isLoading = true) }
        loadData()
    }
    fun setTimeRange(range: StatsTimeRange) { _uiState.update { it.copy(selectedRange = range) }; recalculate() }
    fun setTimelineMetric(metric: TimelineMetric) { _uiState.update { it.copy(selectedTimelineMetric = metric) }; recalculate() }
    fun setCategory(category: CategoryFilter) { _uiState.update { it.copy(selectedCategory = category) }; recalculate() }
    fun refresh() { _uiState.update { it.copy(isRefreshing = true) }; loadData() }

    private fun loadData() {
        loadJob?.cancel()
        calculationJob?.cancel()
        val generation = ++loadGeneration
        val source = _uiState.value.selectedSource
        _uiState.update { it.copy(isLoading = !it.isRefreshing, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    when (source) {
                        HomeStatsSource.LOCAL -> {
                            val loaded = localStatsRepository.load()
                            StatsSnapshot(generation, source, loaded.history, loaded.stats, loaded.topTracks, loaded.topAlbums, loaded)
                        }
                        HomeStatsSource.LAST_FM -> {
                            val username = sessionPreferences.session.value.username
                            // The home repository already coalesces and caches this payload. A forced
                            // refresh made opening stats wait for a second full Last.fm round trip.
                            val data = homeRepository.fetchInitialData(username, forceRefresh = false).getOrThrow()
                            val albums = homeRepository.fetchTopAlbums(username = username).getOrDefault(emptyList())
                            val events = data.recent.tracks.mapNotNull { row ->
                                val timestamp = row.date?.uts?.toLongOrNull()?.times(1000L) ?: return@mapNotNull null
                                event(row.name, row.artist.displayName, timestamp, source).copy(album = row.album.displayName)
                            }
                            StatsSnapshot(generation, source, events, data.stats, data.topTracks, albums)
                        }
                        else -> {
                            val service = requireNotNull(source.service)
                            val data = extraStats.fetch(service, accounts.current(service)).getOrThrow()
                            val events = data.recent.mapNotNull { row -> row.timestampMillis?.let { event(row.name, row.artist, it, source) } }
                            StatsSnapshot(generation, source, events, data.stats, data.topTracks, data.topAlbums)
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                if (generation != loadGeneration || _uiState.value.selectedSource != source) return@launch
                dataSnapshot = snapshot
                recalculate()
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                if (generation == loadGeneration && _uiState.value.selectedSource == source) {
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false,
                        error = "Couldn't load ${source.label} statistics. Check the connection and try again.") }
                }
            }
        }
    }

    private fun event(title: String, artist: String, timestamp: Long, source: HomeStatsSource) = ListeningHistoryEntity(
        eventId = "$timestamp|$title|$artist", trackKey = listeningTrackKey(title, artist),
        title = title, artist = artist, listenedAtMillis = timestamp, source = source.name,
    )

    private fun recalculate() {
        calculationJob?.cancel()
        val snapshot = dataSnapshot ?: return
        val state = _uiState.value
        if (snapshot.generation != loadGeneration || snapshot.source != state.selectedSource) return
        calculationJob = viewModelScope.launch(Dispatchers.Default) {
            val calculated = calculate(state, snapshot)
            currentCoroutineContext().ensureActive()
            withContext(Dispatchers.Main.immediate) {
                val current = _uiState.value
                if (dataSnapshot === snapshot && snapshot.generation == loadGeneration &&
                    current.selectedSource == state.selectedSource && current.selectedRange == state.selectedRange &&
                    current.selectedCategory == state.selectedCategory && current.selectedTimelineMetric == state.selectedTimelineMetric
                ) {
                    _uiState.value = calculated.copy(sources = current.sources, isLoading = false, isRefreshing = false, error = null)
                }
            }
        }
    }

    private suspend fun calculate(state: ListeningStatsUiState, snapshot: StatsSnapshot): ListeningStatsUiState {
        val context = currentCoroutineContext()
        val history = snapshot.history
        val overall = snapshot.overall
        val overallTracks = snapshot.tracks
        val overallAlbums = snapshot.albums
        val local = snapshot.local
        val cutoff = statsRangeCutoff(state.selectedRange)
        val events = history.filter { context.ensureActive(); it.listenedAtMillis >= cutoff }
        val allTime = state.selectedRange == StatsTimeRange.ALL_TIME
        val artworkByTrack = overallTracks.asSequence().filter { !it.artworkUrl.isNullOrBlank() }
            .associate { it.key to it.artworkUrl }
        val ranked = if (allTime) overallTracks else events.groupBy { it.trackKey }.values.map { rows ->
            val first = rows.first()
            HomeTrack(first.title, first.artist, artworkByTrack[first.trackKey], first.listenedAtMillis, rows.size)
        }.sortedByDescending { it.playCount }
        data class CategoryRow(val title: String, val subtitle: String, val plays: Int, val artworkUrl: String? = null)
        val rows = when (state.selectedCategory) {
            CategoryFilter.SONG -> ranked.map { CategoryRow(it.name, it.artist, it.playCount, it.artworkUrl) }
            CategoryFilter.ARTIST -> ranked.groupBy { it.artist }.map { (artist, tracks) ->
                CategoryRow(artist, "${tracks.size} tracks", tracks.sumOf { it.playCount }, tracks.firstNotNullOfOrNull { it.artworkUrl })
            }.sortedByDescending { it.plays }
            CategoryFilter.ALBUM -> if (allTime) overallAlbums.map {
                CategoryRow(it.name, it.artist, it.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), it.artworkUrl)
            } else events.filter { it.album.isNotBlank() }.groupBy { it.artist to it.album }.map { (key, listens) ->
                CategoryRow(key.second, key.first, listens.size, listens.firstNotNullOfOrNull { artworkByTrack[it.trackKey] })
            }.sortedByDescending { it.plays }
            CategoryFilter.GENRE -> emptyList()
        }
        val max = rows.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
        val knownMs = if (allTime) local?.knownListeningMs ?: events.sumOf { it.durationMs } else events.sumOf { it.durationMs }
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val days = events.map { dayFormat.format(Date(it.listenedAtMillis)) }.distinct()
        val timelineFormat = SimpleDateFormat(when (state.selectedRange) {
            StatsTimeRange.ALL_TIME -> "yyyy"
            StatsTimeRange.YEAR_TO_DATE -> "MMM"
            StatsTimeRange.MONTH_TO_DATE -> "dd"
            StatsTimeRange.TODAY -> "HH:00"
            StatsTimeRange.WEEK -> "EEE"
        }, Locale.getDefault())
        val groups = events.groupBy {
            context.ensureActive()
            timelineFormat.format(Date(it.listenedAtMillis))
        }.entries.toList().reversed()
        val values = groups.map { (_, listens) -> if (state.selectedTimelineMetric == TimelineMetric.LISTENING_TIME) listens.sumOf { it.durationMs }.toDouble() else listens.size.toDouble() }
        val maxValue = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val peakIndex = values.indices.maxByOrNull { values[it] }
        val bars = groups.mapIndexed { index, (label, listens) -> TimelineBar(label,
            (values[index] / maxValue).toFloat(),
            if (state.selectedTimelineMetric == TimelineMetric.LISTENING_TIME) durationLabel(listens.sumOf { it.durationMs }) else "${listens.size}",
            isPeak = index == peakIndex && values[index] > 0.0)
        }
        val scope = when {
            state.selectedSource != HomeStatsSource.LOCAL -> "All-time totals and rankings come from ${state.selectedSource.label}. Dated charts and shorter ranges show the latest ${history.size} available listens."
            local?.hasLegacyTotals == true -> "Local plays and imported history, with their original dates. Listening time includes known durations only."
            else -> "Recorded local plays and imported history, with their original dates. Listening time includes known durations only."
        }
        context.ensureActive()
        val streak = longestListeningStreak(events.map { event -> event.listenedAtMillis })
        context.ensureActive()
        val heatmap = activityHeatmap(history)
        context.ensureActive()
        return state.copy(
            totalListeningLabel = durationLabel(knownMs),
            totalPlays = if (allTime) (overall?.scrobbles ?: 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else events.size,
            totalsAreLowerBounds = allTime && overall?.countsAreLowerBounds == true,
            activeDays = days.size,
            uniqueTracks = if (allTime) (overall?.trackCount ?: ranked.size.toLong()).toInt() else ranked.size,
            uniqueArtists = if (allTime) (overall?.artistCount ?: 0L).toInt() else ranked.map { track -> track.artist }.distinct().size,
            longestStreak = streak,
            timelineBars = bars,
            categoryItems = rows.take(20).mapIndexed { index, row -> RankedCategoryItem(index + 1, row.title, row.subtitle, "${row.plays} plays", row.plays.toFloat() / max, row.artworkUrl) },
            activityHeatmap = heatmap,
            scopeLabel = scope,
        )
    }
}

internal fun statsRangeCutoff(range: StatsTimeRange): Long {
    if (range == StatsTimeRange.ALL_TIME) return 0L
    return Calendar.getInstance().apply {
        when (range) {
            StatsTimeRange.TODAY -> set(Calendar.DAY_OF_YEAR, get(Calendar.DAY_OF_YEAR))
            StatsTimeRange.WEEK -> set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            StatsTimeRange.MONTH_TO_DATE -> set(Calendar.DAY_OF_MONTH, 1)
            StatsTimeRange.YEAR_TO_DATE -> set(Calendar.DAY_OF_YEAR, 1)
            StatsTimeRange.ALL_TIME -> Unit
        }
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

internal fun longestListeningStreak(timestamps: List<Long>): Int {
    val calendar = Calendar.getInstance()
    val days = timestamps.map { timestamp -> calendar.timeInMillis = timestamp
        calendar.set(Calendar.HOUR_OF_DAY, 0); calendar.set(Calendar.MINUTE, 0); calendar.set(Calendar.SECOND, 0); calendar.set(Calendar.MILLISECOND, 0)
        calendar.timeInMillis
    }.distinct().sorted()
    var longest = 0
    var current = 0
    var previous: Long? = null
    days.forEach { day ->
        val prior = previous
        calendar.timeInMillis = prior ?: day
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        current = if (prior != null && calendar.timeInMillis == day) current + 1 else 1
        longest = maxOf(longest, current); previous = day
    }
    return longest
}

private fun activityHeatmap(events: List<ListeningHistoryEntity>): List<HeatmapDay> {
    if (events.isEmpty()) return emptyList()
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    val calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -(get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY))
        add(Calendar.WEEK_OF_YEAR, -11)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val counts = events.filter { it.listenedAtMillis >= calendar.timeInMillis }
        .groupingBy { format.format(Date(it.listenedAtMillis)) }.eachCount()
    val max = counts.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    return (0 until 84).map { index ->
        val label = format.format(calendar.time)
        HeatmapDay(label, calendar.get(Calendar.DAY_OF_WEEK) - 1, index / 7,
            if ((counts[label] ?: 0) == 0) 0 else ((counts[label] ?: 0) * 4f / max).toInt().coerceIn(1, 4), "${counts[label] ?: 0} plays")
            .also { calendar.add(Calendar.DAY_OF_YEAR, 1) }
    }
}

private fun durationLabel(ms: Long): String = when {
    ms <= 0L -> "—"
    ms >= 3_600_000L -> "${ms / 3_600_000L}h ${(ms % 3_600_000L) / 60_000L}m"
    else -> "${ms / 60_000L}m"
}
