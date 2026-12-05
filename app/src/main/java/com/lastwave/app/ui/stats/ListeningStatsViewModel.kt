package com.lastwave.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.distinctListeningHistory
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ListenBrainzHistoryImport
import com.lastwave.app.ui.home.HomeStatsOption
import com.lastwave.app.ui.home.HomeStatsSource
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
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
    private val listenBrainzImport: ListenBrainzHistoryImport,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ListeningStatsUiState())
    val uiState = _uiState.asStateFlow()
    private data class StatsSnapshot(
        val generation: Long,
        val source: HomeStatsSource,
        val history: List<ListeningHistoryEntity>,
        val overall: HomeStats,
        val tracks: List<HomeTrack>,
        val artists: List<HomeArtistItem>,
        val albums: List<HomeAlbum>,
        val heatmap: List<HeatmapDay>,
        val artworkByTrackKey: Map<String, String>,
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
                } to brainz.connected
            }.collect { (options, brainzConnected) ->
                val selected = _uiState.value.selectedSource.takeIf { source -> options.any { it.source == source } } ?: HomeStatsSource.LOCAL
                _uiState.update { it.copy(sources = options, selectedSource = selected, canSyncListenBrainz = brainzConnected) }
                loadData(forceRefresh = false)
            }
        }
        viewModelScope.launch {
            listenBrainzImport.state.collect { importState ->
                val wasSyncing = _uiState.value.isSyncingListenBrainz
                _uiState.update {
                    it.copy(
                        isSyncingListenBrainz = importState.running,
                        syncStatus = importState.message,
                    )
                }
                if (wasSyncing && !importState.running && importState.imported > 0 &&
                    _uiState.value.selectedSource == HomeStatsSource.LISTENBRAINZ
                ) {
                    loadData(forceRefresh = false)
                }
            }
        }
        viewModelScope.launch {
            localStatsRepository.observeChanges().collect {
                if (_uiState.value.selectedSource == HomeStatsSource.LOCAL && !_uiState.value.isLoading) {
                    loadData(forceRefresh = false)
                }
            }
        }
    }

    fun selectSource(source: HomeStatsSource) {
        if (_uiState.value.selectedSource == source || _uiState.value.sources.none { it.source == source }) return
        _uiState.update { it.copy(selectedSource = source, isRefreshing = false, isLoading = true) }
        loadData(forceRefresh = false)
    }

    fun setTimeRange(range: StatsTimeRange) { _uiState.update { it.copy(selectedRange = range) }; recalculate() }
    fun setTimelineMetric(metric: TimelineMetric) { _uiState.update { it.copy(selectedTimelineMetric = metric) }; recalculate() }
    fun setCategory(category: CategoryFilter) { _uiState.update { it.copy(selectedCategory = category) }; recalculate() }
    fun refresh() { _uiState.update { it.copy(isRefreshing = true) }; loadData(forceRefresh = true) }

    fun syncListenBrainzToLocal() {
        viewModelScope.launch(Dispatchers.IO) {
            val account = accounts.current(ExtraService.LISTENBRAINZ)
            if (!account.connected) return@launch
            _uiState.update { it.copy(isSyncingListenBrainz = true, syncStatus = "Syncing ListenBrainz listens...") }
            val recent = extraStats.fetchFresh(ExtraService.LISTENBRAINZ, account)
                .getOrNull()?.recent.orEmpty()
            val added = listenBrainzImport.syncRecentTracks(account, recent)
            if (account.user.isNotBlank()) {
                listenBrainzImport.start(account)
            }
            if (added > 0 && _uiState.value.selectedSource == HomeStatsSource.LOCAL) {
                loadData(forceRefresh = false)
            }
        }
    }

    private fun loadData(forceRefresh: Boolean = false) {
        loadJob?.cancel()
        calculationJob?.cancel()
        val generation = ++loadGeneration
        val source = _uiState.value.selectedSource
        _uiState.update { it.copy(isLoading = !it.isRefreshing && dataSnapshot?.source != source, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    when (source) {
                        HomeStatsSource.LOCAL -> {
                            val loaded = localStatsRepository.load()
                            val artMap = buildTrackArtMap(loaded.topTracks)
                            StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = loaded.history,
                                overall = loaded.stats,
                                tracks = loaded.topTracks,
                                artists = loaded.topArtists,
                                albums = loaded.topAlbums,
                                heatmap = activityHeatmap(loaded.history),
                                artworkByTrackKey = artMap,
                                local = loaded,
                            )
                        }
                        HomeStatsSource.LAST_FM -> {
                            val username = sessionPreferences.session.value.username
                            val data = homeRepository.fetchInitialData(username, forceRefresh = forceRefresh).getOrThrow()
                            val albums = homeRepository.fetchTopAlbums(username = username).getOrDefault(emptyList())
                            val events = data.recent.tracks.mapNotNull { row ->
                                val timestamp = row.date?.uts?.toLongOrNull()?.times(1000L) ?: return@mapNotNull null
                                event(row.name, row.artist.displayName, timestamp, source, album = row.album.displayName)
                            }
                            val artMap = buildTrackArtMap(data.topTracks)
                            StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = events,
                                overall = data.stats,
                                tracks = data.topTracks,
                                artists = emptyList(),
                                albums = albums,
                                heatmap = activityHeatmap(events),
                                artworkByTrackKey = artMap,
                            )
                        }
                        else -> {
                            val service = requireNotNull(source.service)
                            val account = accounts.current(service)
                            val data = (if (forceRefresh) extraStats.fetchFresh(service, account) else extraStats.fetch(service, account)).getOrThrow()
                            val recentEvents = data.recent.mapNotNull { row ->
                                row.timestampMillis?.let {
                                    event(row.name, row.artist, it, source, album = row.album, durationMs = row.durationMs)
                                }
                            }
                            val mergedEvents = if (service == ExtraService.LISTENBRAINZ) {
                                if (data.recent.isNotEmpty()) {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        runCatching { listenBrainzImport.syncRecentTracks(account, data.recent) }
                                    }
                                }
                                val importedLb = runCatching {
                                    localStatsRepository.load().history.filter { it.source == "listenbrainz" }
                                }.getOrDefault(emptyList())
                                if (importedLb.isEmpty()) recentEvents
                                else distinctListeningHistory(recentEvents + importedLb)
                            } else recentEvents

                            val artMap = buildTrackArtMap(data.topTracks + data.recent)
                            val knownSecondsFromLocal = mergedEvents.sumOf { it.durationMs.coerceAtLeast(0L) } / 1000L
                            val mergedStats = if ((data.stats.knownListeningSeconds ?: 0L) <= 0L && knownSecondsFromLocal > 0L) {
                                data.stats.copy(knownListeningSeconds = knownSecondsFromLocal)
                            } else data.stats
                            StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = mergedEvents,
                                overall = mergedStats,
                                tracks = data.topTracks,
                                artists = data.topArtists,
                                albums = data.topAlbums,
                                heatmap = activityHeatmap(mergedEvents),
                                artworkByTrackKey = artMap,
                            )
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
                        error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_load_1_s_statistics_check_the_connection_and_try_ag, (com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(source.labelRes)).toString())) }
                }
            }
        }
    }

    private fun buildTrackArtMap(tracks: List<HomeTrack>): Map<String, String> {
        val map = HashMap<String, String>(tracks.size)
        for (t in tracks) {
            val art = t.artworkUrl
            if (!art.isNullOrBlank()) {
                map.putIfAbsent(listeningTrackKey(t.name, t.artist), art)
                map.putIfAbsent(t.key, art)
            }
        }
        return map
    }

    private fun event(
        title: String,
        artist: String,
        timestamp: Long,
        source: HomeStatsSource,
        album: String = "",
        durationMs: Long = 0L,
    ) = ListeningHistoryEntity(
        eventId = "$timestamp|$title|$artist",
        trackKey = listeningTrackKey(title, artist),
        title = title,
        artist = artist,
        album = album,
        listenedAtMillis = timestamp,
        durationMs = durationMs.coerceAtLeast(0L),
        source = source.name,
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
                    _uiState.value = calculated.copy(
                        sources = current.sources,
                        canSyncListenBrainz = current.canSyncListenBrainz,
                        isSyncingListenBrainz = current.isSyncingListenBrainz,
                        syncStatus = current.syncStatus,
                        isLoading = false,
                        isRefreshing = false,
                        error = null,
                    )
                }
            }
        }
    }

    private suspend fun calculate(state: ListeningStatsUiState, snapshot: StatsSnapshot): ListeningStatsUiState {
        val context = currentCoroutineContext()
        val history = snapshot.history
        val overall = snapshot.overall
        val overallTracks = snapshot.tracks
        val overallArtists = snapshot.artists
        val overallAlbums = snapshot.albums
        val local = snapshot.local
        val cutoff = statsRangeCutoff(state.selectedRange)
        val events = if (cutoff <= 0L) history else history.filter { it.listenedAtMillis >= cutoff }
        val allTime = state.selectedRange == StatsTimeRange.ALL_TIME
        val artworkByTrack = snapshot.artworkByTrackKey

        val ranked = if (allTime && overallTracks.isNotEmpty()) overallTracks else {
            val grouped = HashMap<String, Pair<ListeningHistoryEntity, Int>>()
            for (ev in events) {
                val cur = grouped[ev.trackKey]
                grouped[ev.trackKey] = if (cur == null) ev to 1 else cur.first to (cur.second + 1)
            }
            grouped.values.map { (first, count) ->
                HomeTrack(first.title, first.artist, artworkByTrack[first.trackKey], first.listenedAtMillis, count, album = first.album)
            }.sortedByDescending { it.playCount }
        }

        data class CategoryRow(
            val title: String,
            val subtitle: String,
            val plays: Int,
            val artworkUrl: String? = null,
            val artworkName: String = title,
            val artworkArtist: String = subtitle,
        )

        val rows = when (state.selectedCategory) {
            CategoryFilter.SONG -> ranked.map {
                CategoryRow(it.name, it.artist, it.playCount, it.artworkUrl ?: artworkByTrack[it.key], it.name, it.artist)
            }
            CategoryFilter.ARTIST -> if (allTime && overallArtists.isNotEmpty()) {
                overallArtists.map { artist ->
                    CategoryRow(
                        title = artist.name,
                        subtitle = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.details_plays_count, (artist.playCount).toString()),
                        plays = artist.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        artworkUrl = artist.artworkUrl,
                        artworkName = "artist:${artist.name}",
                        artworkArtist = artist.name,
                    )
                }
            } else {
                val byArtist = HashMap<String, Triple<String, Int, String?>>()
                val trackCountByArtist = HashMap<String, Int>()
                for (t in ranked) {
                    val cleanArtist = ArtistHelper.primaryArtist(t.artist).ifBlank { t.artist }.trim()
                    if (cleanArtist.isBlank()) continue
                    val key = cleanArtist.lowercase(Locale.ROOT)
                    val cur = byArtist[key]
                    val art = cur?.third ?: t.artworkUrl ?: artworkByTrack[t.key]
                    byArtist[key] = Triple(cur?.first ?: cleanArtist, (cur?.second ?: 0) + t.playCount, art)
                    trackCountByArtist[key] = (trackCountByArtist[key] ?: 0) + 1
                }
                byArtist.entries.map { (key, triple) ->
                    val trackCount = trackCountByArtist[key] ?: 1
                    CategoryRow(
                        title = triple.first,
                        subtitle = "$trackCount ${if (trackCount == 1) "track" else "tracks"}",
                        plays = triple.second,
                        artworkUrl = triple.third,
                        artworkName = "artist:${triple.first}",
                        artworkArtist = triple.first,
                    )
                }.sortedByDescending { it.plays }
            }
            CategoryFilter.ALBUM -> if (allTime && overallAlbums.isNotEmpty()) {
                overallAlbums.map {
                    CategoryRow(
                        title = it.name,
                        subtitle = it.artist,
                        plays = it.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        artworkUrl = it.artworkUrl,
                        artworkName = it.name,
                        artworkArtist = it.artist,
                    )
                }
            } else {
                val byAlbum = HashMap<String, Triple<String, String, Pair<Int, String?>>>()
                for (ev in events) {
                    if (ev.album.isBlank()) continue
                    val albKey = "${ev.artist.trim()}|${ev.album.trim()}".lowercase(Locale.ROOT)
                    val cur = byAlbum[albKey]
                    val art = cur?.third?.second ?: artworkByTrack[ev.trackKey]
                    byAlbum[albKey] = Triple(ev.album, ev.artist, ((cur?.third?.first ?: 0) + 1) to art)
                }
                byAlbum.values.map { (album, artist, countAndArt) ->
                    CategoryRow(album, artist, countAndArt.first, countAndArt.second, album, artist)
                }.sortedByDescending { it.plays }
            }
            CategoryFilter.GENRE -> emptyList()
        }

        val max = rows.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
        val eventDurationSum = events.sumOf { it.durationMs.coerceAtLeast(0L) }
        val knownMs = if (allTime) {
            maxOf(local?.knownListeningMs ?: 0L, eventDurationSum, (overall.knownListeningSeconds ?: 0L) * 1000L)
        } else {
            eventDurationSum
        }

        val cal = Calendar.getInstance()
        val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val dayNames = arrayOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val activeDayKeys = HashSet<Int>(minOf(events.size + 1, 512))
        val buckets = HashMap<Int, Triple<String, Int, Long>>(32)

        for (i in events.indices) {
            if ((i and 255) == 0) context.ensureActive()
            val ev = events[i]
            cal.timeInMillis = ev.listenedAtMillis
            val year = cal.get(Calendar.YEAR)
            val doy = cal.get(Calendar.DAY_OF_YEAR)
            activeDayKeys.add(year * 400 + doy)

            val bucketKey: Int
            val label: String
            when (state.selectedRange) {
                StatsTimeRange.TODAY -> {
                    val hour = cal.get(Calendar.HOUR_OF_DAY)
                    bucketKey = hour
                    label = "%02d:00".format(Locale.US, hour)
                }
                StatsTimeRange.WEEK -> {
                    bucketKey = year * 400 + doy
                    label = dayNames[cal.get(Calendar.DAY_OF_WEEK)]
                }
                StatsTimeRange.MONTH_TO_DATE -> {
                    val dom = cal.get(Calendar.DAY_OF_MONTH)
                    bucketKey = dom
                    label = "%02d".format(Locale.US, dom)
                }
                StatsTimeRange.YEAR_TO_DATE -> {
                    val month = cal.get(Calendar.MONTH)
                    bucketKey = month
                    label = monthNames[month]
                }
                StatsTimeRange.ALL_TIME -> {
                    bucketKey = year
                    label = year.toString()
                }
            }
            val prev = buckets[bucketKey]
            buckets[bucketKey] = if (prev == null) {
                Triple(label, 1, ev.durationMs.coerceAtLeast(0L))
            } else {
                Triple(prev.first, prev.second + 1, prev.third + ev.durationMs.coerceAtLeast(0L))
            }
        }

        val sortedBuckets = buckets.entries.sortedBy { it.key }
        val useTime = state.selectedTimelineMetric == TimelineMetric.LISTENING_TIME
        val values = sortedBuckets.map { (_, data) -> if (useTime) data.third.toDouble() else data.second.toDouble() }
        val maxValue = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val peakIndex = values.indices.maxByOrNull { values[it] }
        val bars = sortedBuckets.mapIndexed { index, (_, data) ->
            TimelineBar(
                label = data.first,
                value = (values[index] / maxValue).toFloat(),
                valueLabel = if (useTime) durationLabel(data.third) else "${data.second}",
                isPeak = index == peakIndex && values[index] > 0.0,
            )
        }

        val scope = when {
            state.selectedSource != HomeStatsSource.LOCAL ->
                "All-time totals come from ${com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(state.selectedSource.labelRes)}. Timeline and range breakdowns combine ${history.size} dated listens."
            local?.hasLegacyTotals == true ->
                "Local plays and imported ListenBrainz history, with their original dates. Listening time sums recorded durations."
            else ->
                "Recorded local plays and imported history, with their original dates. Listening time sums recorded durations."
        }
        context.ensureActive()
        val streak = longestListeningStreak(events.map { it.listenedAtMillis })
        context.ensureActive()
        val uniqueArtistCount = if (allTime) {
            maxOf(overall.artistCount.toInt(), overallArtists.size, rows.takeIf { state.selectedCategory == CategoryFilter.ARTIST }?.size ?: 0)
        } else {
            val set = HashSet<String>()
            ranked.forEach { t ->
                val a = ArtistHelper.primaryArtist(t.artist).ifBlank { t.artist }.trim().lowercase(Locale.ROOT)
                if (a.isNotEmpty()) set.add(a)
            }
            set.size
        }
        return state.copy(
            totalListeningLabel = durationLabel(knownMs),
            totalPlays = if (allTime) maxOf(overall.scrobbles.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), events.size) else events.size,
            totalsAreLowerBounds = allTime && overall.countsAreLowerBounds,
            activeDays = activeDayKeys.size,
            uniqueTracks = if (allTime) maxOf(overall.trackCount.toInt(), ranked.size) else ranked.size,
            uniqueArtists = uniqueArtistCount,
            longestStreak = streak,
            timelineBars = bars,
            categoryItems = rows.take(20).mapIndexed { index, row ->
                RankedCategoryItem(
                    rank = index + 1,
                    title = row.title,
                    subtitle = row.subtitle,
                    durationLabel = "${row.plays} plays",
                    progress = row.plays.toFloat() / max,
                    artworkUrl = row.artworkUrl,
                    artworkName = row.artworkName,
                    artworkArtist = row.artworkArtist,
                )
            },
            activityHeatmap = snapshot.heatmap,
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
    if (timestamps.isEmpty()) return 0
    val calendar = Calendar.getInstance()
    val uniqueDays = HashSet<Long>(minOf(timestamps.size, 512))
    for (timestamp in timestamps) {
        calendar.timeInMillis = timestamp
        calendar.set(Calendar.HOUR_OF_DAY, 0); calendar.set(Calendar.MINUTE, 0); calendar.set(Calendar.SECOND, 0); calendar.set(Calendar.MILLISECOND, 0)
        uniqueDays.add(calendar.timeInMillis)
    }
    val sorted = uniqueDays.toLongArray()
    sorted.sort()
    var longest = 0
    var current = 0
    var previous = Long.MIN_VALUE
    for (day in sorted) {
        if (previous != Long.MIN_VALUE) {
            calendar.timeInMillis = previous
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            current = if (calendar.timeInMillis == day) current + 1 else 1
        } else {
            current = 1
        }
        if (current > longest) longest = current
        previous = day
    }
    return longest
}

private fun activityHeatmap(events: List<ListeningHistoryEntity>): List<HeatmapDay> {
    if (events.isEmpty()) return emptyList()
    val calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -(get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY))
        add(Calendar.WEEK_OF_YEAR, -11)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val startMs = calendar.timeInMillis
    val countsByDayKey = HashMap<Int, Int>(96)
    val evCal = Calendar.getInstance()
    for (ev in events) {
        if (ev.listenedAtMillis < startMs) continue
        evCal.timeInMillis = ev.listenedAtMillis
        val dayKey = evCal.get(Calendar.YEAR) * 400 + evCal.get(Calendar.DAY_OF_YEAR)
        countsByDayKey[dayKey] = (countsByDayKey[dayKey] ?: 0) + 1
    }
    val max = countsByDayKey.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    return (0 until 84).map { index ->
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val dom = calendar.get(Calendar.DAY_OF_MONTH)
        val dayKey = year * 400 + calendar.get(Calendar.DAY_OF_YEAR)
        val count = countsByDayKey[dayKey] ?: 0
        val label = "%04d-%02d-%02d".format(Locale.US, year, month, dom)
        HeatmapDay(
            dateString = label,
            dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK) - 1,
            weekIndex = index / 7,
            intensity = if (count == 0) 0 else (count * 4f / max).toInt().coerceIn(1, 4),
            durationLabel = "$count plays",
        ).also { calendar.add(Calendar.DAY_OF_YEAR, 1) }
    }
}

private fun durationLabel(ms: Long): String = when {
    ms <= 0L -> "—"
    ms >= 3_600_000L -> "${ms / 3_600_000L}h ${(ms % 3_600_000L) / 60_000L}m"
    else -> "${ms / 60_000L}m"
}
