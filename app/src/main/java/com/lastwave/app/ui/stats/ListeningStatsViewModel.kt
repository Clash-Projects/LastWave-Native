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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
                            val fast = localStatsRepository.loadFast(historyLimit = 120)
                            val fastSnapshot = StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = fast.history,
                                overall = fast.stats,
                                tracks = fast.topTracks,
                                artists = fast.topArtists,
                                albums = fast.topAlbums,
                                heatmap = activityHeatmap(fast.history),
                                artworkByTrackKey = buildTrackArtMap(fast.topTracks),
                                local = fast,
                            )
                            currentCoroutineContext().ensureActive()
                            if (generation == loadGeneration && _uiState.value.selectedSource == source) {
                                dataSnapshot = fastSnapshot
                                recalculate()
                            }
                            val full = localStatsRepository.loadStatsScreenData()
                            StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = full.history,
                                overall = full.stats,
                                tracks = full.topTracks,
                                artists = full.topArtists,
                                albums = full.topAlbums,
                                heatmap = activityHeatmap(full.history),
                                artworkByTrackKey = buildTrackArtMap(full.topTracks),
                                local = full,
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
                            val (data, localBrainz) = coroutineScope {
                                val remoteDef = async {
                                    (if (forceRefresh) extraStats.fetchFresh(service, account) else extraStats.fetch(service, account)).getOrThrow()
                                }
                                val localDef = if (service == ExtraService.LISTENBRAINZ) {
                                    async { runCatching { localStatsRepository.loadSourceSummary("listenbrainz", historyLimit = 5000) }.getOrNull() }
                                } else null
                                remoteDef.await() to localDef?.await()
                            }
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
                                val importedLb = localBrainz?.history.orEmpty()
                                if (importedLb.isEmpty()) recentEvents
                                else distinctListeningHistory(recentEvents + importedLb)
                            } else recentEvents

                            val enrichedTracks = if (localBrainz != null && (localBrainz.topTracks.size > data.topTracks.size || localBrainz.stats.trackCount > data.stats.trackCount)) {
                                localBrainz.topTracks
                            } else data.topTracks
                            val enrichedArtists = if (localBrainz != null && (localBrainz.topArtists.size > data.topArtists.size || localBrainz.stats.artistCount > data.stats.artistCount)) {
                                localBrainz.topArtists
                            } else data.topArtists
                            val enrichedAlbums = if (localBrainz != null && (localBrainz.topAlbums.size > data.topAlbums.size || localBrainz.stats.albumCount > data.stats.albumCount)) {
                                localBrainz.topAlbums
                            } else data.topAlbums

                            val artMap = buildTrackArtMap(enrichedTracks + data.recent)
                            val knownSecondsFromLocal = mergedEvents.sumOf { it.durationMs.coerceAtLeast(0L) } / 1000L
                            val mergedStats = data.stats.copy(
                                scrobbles = maxOf(data.stats.scrobbles, localBrainz?.stats?.scrobbles ?: 0L),
                                trackCount = maxOf(data.stats.trackCount, localBrainz?.stats?.trackCount ?: 0L, enrichedTracks.size.toLong()),
                                artistCount = maxOf(data.stats.artistCount, localBrainz?.stats?.artistCount ?: 0L, enrichedArtists.size.toLong()),
                                albumCount = maxOf(data.stats.albumCount, localBrainz?.stats?.albumCount ?: 0L, enrichedAlbums.size.toLong()),
                                knownListeningSeconds = maxOf(
                                    data.stats.knownListeningSeconds ?: 0L,
                                    localBrainz?.stats?.knownListeningSeconds ?: 0L,
                                    knownSecondsFromLocal,
                                ).takeIf { it > 0L },
                            )
                            StatsSnapshot(
                                generation = generation,
                                source = source,
                                history = mergedEvents,
                                overall = mergedStats,
                                tracks = enrichedTracks,
                                artists = enrichedArtists,
                                albums = enrichedAlbums,
                                heatmap = activityHeatmap(mergedEvents),
                                artworkByTrackKey = artMap,
                                local = localBrainz,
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
        val knownDurByTrack = HashMap<String, Long>(minOf(history.size, 1024))
        for (ev in history) {
            if (ev.durationMs > 0L) knownDurByTrack.putIfAbsent(ev.trackKey, ev.durationMs)
        }
        fun effectiveDurationMs(ev: ListeningHistoryEntity): Long =
            if (ev.durationMs > 0L) ev.durationMs else knownDurByTrack[ev.trackKey] ?: 0L

        var exactEventDurationMs = 0L
        var eventsWithDuration = 0
        for (ev in events) {
            val dur = effectiveDurationMs(ev)
            if (dur > 0L) {
                exactEventDurationMs += dur
                eventsWithDuration++
            }
        }
        val resolvedPlays = if (allTime) {
            maxOf(overall.scrobbles.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), events.size)
        } else {
            events.size
        }
        val legacyKnownMs = if (allTime) {
            maxOf(local?.knownListeningMs ?: 0L, (overall.knownListeningSeconds ?: 0L) * 1000L)
        } else 0L
        val baseKnownMs = maxOf(legacyKnownMs, exactEventDurationMs)
        val coveredByLegacy = if (legacyKnownMs > exactEventDurationMs) (legacyKnownMs / 180_000L).toInt() else 0
        val unmeasuredPlays = (resolvedPlays - maxOf(eventsWithDuration, coveredByLegacy)).coerceAtLeast(0)
        val totalDurationMs = baseKnownMs + unmeasuredPlays * ESTIMATED_TRACK_MS
        val isDurationEstimated = unmeasuredPlays > 0 && resolvedPlays > 0

        val cal = Calendar.getInstance()
        val monthNames = arrayOf(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_jan), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_feb), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_mar), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_apr), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_may), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_jun), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_jul), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_aug), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_sep), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_oct), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_nov), com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fr_month_dec))
        val dayNames = arrayOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val fullDayNames = arrayOf("", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        val activeDayKeys = HashSet<Int>(minOf(events.size + 1, 512))
        val buckets = HashMap<Int, Triple<String, Int, Long>>(32)
        val hourlyCounts = IntArray(24)
        val dayOfWeekCounts = IntArray(8)
        val dayTotals = HashMap<Long, Pair<Int, Long>>()
        val weekTotals = HashMap<Int, Pair<Int, Long>>()
        val monthTotals = HashMap<Int, Pair<Int, Long>>()

        for (i in events.indices) {
            if ((i and 255) == 0) context.ensureActive()
            val ev = events[i]
            val dur = effectiveDurationMs(ev).takeIf { it > 0L } ?: ESTIMATED_TRACK_MS
            cal.timeInMillis = ev.listenedAtMillis
            val year = cal.get(Calendar.YEAR)
            val doy = cal.get(Calendar.DAY_OF_YEAR)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            activeDayKeys.add(year * 400 + doy)
            hourlyCounts[hour]++
            dayOfWeekCounts[dow]++

            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            val dayStartMs = cal.timeInMillis
            val dCur = dayTotals[dayStartMs]
            dayTotals[dayStartMs] = ((dCur?.first ?: 0) + 1) to ((dCur?.second ?: 0L) + dur)

            val weekKey = year * 100 + cal.get(Calendar.WEEK_OF_YEAR)
            val wCur = weekTotals[weekKey]
            weekTotals[weekKey] = ((wCur?.first ?: 0) + 1) to ((wCur?.second ?: 0L) + dur)

            val monthKey = year * 12 + cal.get(Calendar.MONTH)
            val mCur = monthTotals[monthKey]
            monthTotals[monthKey] = ((mCur?.first ?: 0) + 1) to ((mCur?.second ?: 0L) + dur)

            val bucketKey: Int
            val label: String
            when (state.selectedRange) {
                StatsTimeRange.TODAY -> {
                    bucketKey = hour
                    label = "%02d:00".format(Locale.US, hour)
                }
                StatsTimeRange.WEEK -> {
                    bucketKey = year * 400 + doy
                    label = dayNames[dow]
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
                Triple(label, 1, dur)
            } else {
                Triple(prev.first, prev.second + 1, prev.third + dur)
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
                "All-time totals come from ${com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(state.selectedSource.labelRes)}. Timeline combines ${history.size} dated listens" +
                    if (isDurationEstimated) " (~3.5m/play assumed where track duration wasn't provided)." else "."
            local?.hasLegacyTotals == true ->
                "Local plays and imported history with original dates" +
                    if (isDurationEstimated) " (unmeasured plays estimated at ~3.5m each)." else "."
            else ->
                "Recorded local plays and imported history with original dates" +
                    if (isDurationEstimated) " (unmeasured plays estimated at ~3.5m each)." else "."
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

        // Session clustering (gaps > 30 min start a new listening session)
        var isDescending = true
        for (i in 1 until events.size) {
            if (events[i].listenedAtMillis > events[i - 1].listenedAtMillis) {
                isDescending = false
                break
            }
        }
        val sortedAsc = if (isDescending) events.asReversed() else events.sortedBy { it.listenedAtMillis }
        val sessionDurationsMs = ArrayList<Long>()
        var curSessionDur = 0L
        var lastEvMs = -1L
        for (ev in sortedAsc) {
            val dur = effectiveDurationMs(ev).takeIf { it > 0L } ?: ESTIMATED_TRACK_MS
            if (lastEvMs >= 0L && ev.listenedAtMillis - lastEvMs > SESSION_GAP_MS) {
                sessionDurationsMs += curSessionDur.coerceAtLeast(ESTIMATED_TRACK_MS)
                curSessionDur = dur
            } else {
                curSessionDur += dur
            }
            lastEvMs = ev.listenedAtMillis
        }
        if (sortedAsc.isNotEmpty()) sessionDurationsMs += curSessionDur.coerceAtLeast(ESTIMATED_TRACK_MS)

        val peakHour = hourlyCounts.indices.maxByOrNull { hourlyCounts[it] } ?: 0
        val peakHourCount = hourlyCounts.getOrElse(peakHour) { 0 }.coerceAtLeast(1)
        val hourlyRhythm = if (events.isNotEmpty()) {
            (0 until 24).map { h ->
                HourlyRhythmBar(
                    hour = h,
                    label = "%02d".format(Locale.US, h),
                    count = hourlyCounts[h],
                    fraction = hourlyCounts[h].toFloat() / peakHourCount,
                    isPeak = h == peakHour && hourlyCounts[h] > 0,
                )
            }
        } else emptyList()

        val habits = if (sessionDurationsMs.isNotEmpty()) {
            val avgSessMs = sessionDurationsMs.sum() / sessionDurationsMs.size
            val longestSessMs = sessionDurationsMs.maxOrNull() ?: 0L
            val activeDaysSafe = activeDayKeys.size.coerceAtLeast(1)
            val bestDow = (1..7).maxByOrNull { dayOfWeekCounts[it] } ?: 1
            ListeningHabitsData(
                totalSessions = sessionDurationsMs.size,
                avgSessionLabel = durationLabel(avgSessMs),
                longestSessionLabel = durationLabel(longestSessMs),
                sessionsPerDay = String.format(Locale.US, "%.1f", sessionDurationsMs.size.toDouble() / activeDaysSafe),
                mostActiveDay = if (dayOfWeekCounts[bestDow] > 0) fullDayNames[bestDow] else "—",
                peakTimelineSlot = "%02d:00".format(Locale.US, peakHour),
            )
        } else null

        val records = if (dayTotals.isNotEmpty()) {
            val bestDayEntry = dayTotals.entries.maxBy { it.value.first }
            val bestWeek = weekTotals.values.maxByOrNull { it.first } ?: (0 to 0L)
            val bestMonth = monthTotals.values.maxByOrNull { it.first } ?: (0 to 0L)
            val bestDayStr = android.text.format.DateFormat.format("MMM d, yyyy", bestDayEntry.key).toString()
            PersonalRecordsData(
                bestDayPlays = bestDayEntry.value.first,
                bestDayDurationLabel = durationLabel(bestDayEntry.value.second),
                bestDayDate = bestDayStr,
                bestWeekPlays = bestWeek.first,
                bestWeekDurationLabel = durationLabel(bestWeek.second),
                bestMonthPlays = bestMonth.first,
                bestMonthDurationLabel = durationLabel(bestMonth.second),
                longestStreakDays = streak,
            )
        } else null

        val weeklyRhythm = if (events.isNotEmpty()) {
            var wdPlays = 0
            var wePlays = 0
            val wdDays = HashSet<Long>()
            val weDays = HashSet<Long>()
            for ((dayMs, pair) in dayTotals) {
                cal.timeInMillis = dayMs
                val dow = cal.get(Calendar.DAY_OF_WEEK)
                if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) {
                    wePlays += pair.first
                    weDays.add(dayMs)
                } else {
                    wdPlays += pair.first
                    wdDays.add(dayMs)
                }
            }
            val wdAvg = if (wdDays.isNotEmpty()) wdPlays / wdDays.size else 0
            val weAvg = if (weDays.isNotEmpty()) wePlays / weDays.size else 0
            WeeklyRhythmData("$wdAvg plays/day", "$weAvg plays/day")
        } else null

        val nowCal = Calendar.getInstance()
        val thisMonthKey = nowCal.get(Calendar.YEAR) * 12 + nowCal.get(Calendar.MONTH)
        val lastMonthKey = thisMonthKey - 1
        val monthComparison = if (history.isNotEmpty()) {
            val thisMonthDur = monthTotals[thisMonthKey]?.second ?: 0L
            val lastMonthDur = monthTotals[lastMonthKey]?.second ?: 0L
            val thisPlays = monthTotals[thisMonthKey]?.first ?: 0
            val lastPlays = monthTotals[lastMonthKey]?.first ?: 0
            if (thisPlays > 0 || lastPlays > 0) {
                val maxDur = maxOf(thisMonthDur, lastMonthDur, 1L)
                MonthComparisonData(
                    thisMonthLabel = "$thisPlays plays (${durationLabel(thisMonthDur)})",
                    lastMonthLabel = "$lastPlays plays (${durationLabel(lastMonthDur)})",
                    progress = (thisMonthDur.toFloat() / maxDur).coerceIn(0f, 1f),
                )
            } else null
        } else null

        val consistency = if (habits != null) {
            val cutoff7d = System.currentTimeMillis() - 7L * 86_400_000L
            val recentActiveDays = events.asSequence()
                .filter { it.listenedAtMillis >= cutoff7d }
                .map {
                    cal.timeInMillis = it.listenedAtMillis
                    cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR)
                }.distinct().count()
            val avgMin = ((sessionDurationsMs.sum() / sessionDurationsMs.size) / 60_000L).toInt().coerceAtLeast(1)
            val rawScore = ((recentActiveDays * 9) + minOf(streak, 14) * 2 + minOf(avgMin / 3, 12)).coerceIn(10, 100)
            val rating = when {
                rawScore >= 85 -> "Locked In"
                rawScore >= 65 -> "Steady Flow"
                rawScore >= 40 -> "Warming Up"
                else -> "Casual"
            }
            ConsistencyScoreData(
                score = rawScore,
                rating = rating,
                subtitle = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.stats_weekly_active_days_streak, (recentActiveDays).toString(), (streak).toString()),
                avgSessionMinutes = avgMin,
                activeDaysThisWeek = recentActiveDays,
                streakDays = streak,
            )
        } else null

        val stages = if (sessionDurationsMs.isNotEmpty()) {
            var deepMs = 0L; var flowMs = 0L; var discMs = 0L
            for (d in sessionDurationsMs) {
                when {
                    d >= 45 * 60_000L -> deepMs += d
                    d >= 15 * 60_000L -> flowMs += d
                    else -> discMs += d
                }
            }
            val totMs = (deepMs + flowMs + discMs).coerceAtLeast(1L)
            val deepPct = ((deepMs * 100L) / totMs).toInt()
            val flowPct = ((flowMs * 100L) / totMs).toInt()
            val discPct = (100 - deepPct - flowPct).coerceAtLeast(0)
            ListeningStagesData(
                deepFocus = ListeningStage("Deep Immersion", deepPct, durationLabel(deepMs), "Sessions 45m+"),
                flowState = ListeningStage("Steady Flow", flowPct, durationLabel(flowMs), "Sessions 15–45m"),
                discovery = ListeningStage("Quick Hits", discPct, durationLabel(discMs), "Sessions under 15m"),
            )
        } else null

        val concentration = if (ranked.isNotEmpty()) {
            val totalRankedPlays = ranked.sumOf { it.playCount }.coerceAtLeast(1)
            val top1 = ranked.first().playCount
            val top2To3 = ranked.drop(1).take(2).sumOf { it.playCount }
            val top3 = top1 + top2To3
            val others = (totalRankedPlays - top3).coerceAtLeast(0)
            TrackConcentrationData(
                top3SharePercent = ((top3 * 100) / totalRankedPlays).coerceIn(0, 100),
                avgPlaysPerTrack = String.format(Locale.US, "%.1f", totalRankedPlays.toDouble() / ranked.size),
                uniqueTracksCount = ranked.size,
                top1Percent = ((top1 * 100) / totalRankedPlays).coerceIn(0, 100),
                top1DurationLabel = "$top1 plays",
                top2To3Percent = ((top2To3 * 100) / totalRankedPlays).coerceIn(0, 100),
                top2To3DurationLabel = "$top2To3 plays",
                othersPercent = ((others * 100) / totalRankedPlays).coerceIn(0, 100),
                othersDurationLabel = "$others plays",
            )
        } else null

        return state.copy(
            totalListeningLabel = durationLabel(totalDurationMs, estimated = isDurationEstimated),
            totalPlays = resolvedPlays,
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
            habits = habits,
            concentration = concentration,
            records = records,
            weeklyRhythm = weeklyRhythm,
            monthComparison = monthComparison,
            hourlyRhythm = hourlyRhythm,
            activityHeatmap = snapshot.heatmap,
            consistency = consistency,
            stages = stages,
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

private const val ESTIMATED_TRACK_MS = 210_000L
private const val SESSION_GAP_MS = 30 * 60_000L

private fun durationLabel(ms: Long, estimated: Boolean = false): String = when {
    ms <= 0L -> "0m"
    ms >= 3_600_000L -> "${if (estimated) "~" else ""}${ms / 3_600_000L}h ${(ms % 3_600_000L) / 60_000L}m"
    else -> "${if (estimated) "~" else ""}${(ms / 60_000L).coerceAtLeast(1L)}m"
}
