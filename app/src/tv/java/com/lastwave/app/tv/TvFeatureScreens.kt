@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.discover.DiscoverViewModel
import com.lastwave.app.ui.genres.GENRE_PERIODS
import com.lastwave.app.ui.genres.GenreDetailSort
import com.lastwave.app.ui.genres.GenresViewModel
import com.lastwave.app.ui.newreleases.NewReleasesViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.stats.*

@Composable
internal fun TvDiscoverScreen(onNavigate: (String) -> Unit, viewModel: DiscoverViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val queue = remember(state.tracks) { state.tracks.map { it.toPlayableTrack() } }
    val play: (Int) -> Unit = { index ->
        player.playDiscoverQueue(queue, index)
        onNavigate("tv_player")
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item("title") { TvHeading("Discover") }
        item("actions") { FeatureActions("Refresh" to viewModel::refresh, "Surprise me" to viewModel::surpriseMe) }
        if (queue.isNotEmpty()) item("queue_actions") {
            FeatureActions("Play all" to { play(0) }, "Save as playlist" to viewModel::saveAsPlaylist)
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvLoading("Loading recommendations") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::loadInitial) } }
        if (!state.isLoading && state.tracks.isEmpty() && state.error == null) item("empty") { TvMessage("No recommendations yet.", viewModel::refresh) }
        featureTracks(state.tracks, "discover", play)
        if (state.isLoadingMore) item("paging") { TvLoading("Loading more recommendations", TvLoadingShape.LINE) }
        if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
            item("more") { TvButton("More recommendations", viewModel::loadMore) }
        }
    }
    state.saveResultMessage?.let { TvNoticeDialog(it, viewModel::dismissSaveResult) }
}

@Composable
internal fun TvGenresScreen(onNavigate: (String) -> Unit, viewModel: GenresViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val genre = state.detailGenre
    BackHandler(genre != null) { viewModel.closeDetail() }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item("title") { TvHeading(genre ?: "Your genres") }
        if (genre == null) {
            item("periods") {
                FeatureChoices(GENRE_PERIODS.map { it.first }, state.period, viewModel::setPeriod) { period ->
                    GENRE_PERIODS.first { it.first == period }.second
                }
            }
            if (state.isLoading) item("loading") { TvLoading("Loading your genre profile") }
            if (!state.isLoading && state.stats.isEmpty()) item("empty") { TvMessage("No genres for this period. Try another period or listen to more music.") }
            itemsIndexed(state.stats, key = { index, stat -> "$index:${stat.name}" }) { _, stat ->
                TvButton("${stat.name} · ${stat.count}", { viewModel.openDetail(stat.name) }, Modifier.fillMaxWidth())
            }
        } else {
            item("back") { TvButton("Back to genres", viewModel::closeDetail) }
            if (!state.detailLoading) item("actions") {
                FeatureActions(
                    "Start mix" to { viewModel.startMix(genre) },
                    (if (state.isDiscoverMode) "Songs" else "Discover more") to {
                        if (state.isDiscoverMode) viewModel.showYourTracks() else viewModel.discoverMore(genre)
                    },
                )
            }
            item("sort") {
                FeatureChoices(GenreDetailSort.entries, state.detailSort, viewModel::setDetailSort) {
                    it.name.lowercase().replaceFirstChar(Char::uppercase)
                }
            }
            if (state.detailLoading) item("loading") { TvLoading("Loading $genre tracks") }
            if (!state.detailLoading && state.detailTracks.isEmpty()) item("empty") {
                TvMessage("No tracks found.") { viewModel.loadDetailPage(reset = true) }
            }
            featureTracks(state.detailTracks, "genre") { index ->
                player.playQueue(state.detailTracks.map { it.toPlayableTrack() }, startIndex = index, sourceLabel = genre)
                onNavigate("tv_player")
            }
            if (state.detailHasMore && !state.detailLoading && !state.isDiscoverMode && state.detailTracks.isNotEmpty()) {
                item("more") { TvButton("More tracks", { viewModel.loadDetailPage() }) }
            }
        }
        state.error?.let { error -> item("error") {
            TvMessage(error)
            TvButton("Dismiss", viewModel::dismissError)
        } }
    }
}

@Composable
internal fun TvNewReleasesScreen(onNavigate: (String) -> Unit, viewModel: NewReleasesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item("title") { TvHeading("New releases") }
        item("refresh") { TvButton("Refresh", viewModel::refresh) }
        if (state.tracks.isNotEmpty()) item("actions") {
            FeatureActions(
                "Play all" to { viewModel.playAll(); onNavigate("tv_player") },
                "Shuffle all" to { viewModel.shuffle(); onNavigate("tv_player") },
            )
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvLoading("Loading new releases") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::refresh) } }
        if (!state.isLoading && state.tracks.isEmpty() && state.error == null) item("empty") { TvMessage("No new releases available.", viewModel::refresh) }
        itemsIndexed(state.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
            val playable = PlayableTrack(
                title = track.title, artist = track.artist, album = track.album, artworkUrl = track.artworkUrl,
                videoId = track.videoId.takeIf(String::isNotBlank), durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
            )
            TvTrackRow(track.title, track.artist, track.artworkUrl, {
                viewModel.playTrack(index)
                onNavigate("tv_player")
            }, track = playable)
        }
        if (state.isLoadingMore) item("paging") { TvLoading("Loading more releases", TvLoadingShape.LINE) }
        if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
            item("more") { TvButton("More releases", viewModel::loadMore) }
        }
    }
}

@Composable
internal fun TvStatsScreen(onNavigate: (String) -> Unit, viewModel: ListeningStatsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var section by rememberSaveable { mutableStateOf("Overview") }
    var metricDetail by remember { mutableStateOf<String?>(null) }
    val inspect: (String) -> Unit = { metricDetail = it }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize().focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp),
    ) {
        wide("title") { TvHeading("Listening stats") }
        wide("refresh") { TvButton("Refresh", viewModel::refresh) }
        wide("ranges") { FeatureChoices(StatsTimeRange.entries, state.selectedRange, viewModel::setTimeRange) { it.label } }
        wide("sections") {
            FeatureChoices(listOf("Overview", "Timeline", "Rankings", "Habits", "Activity"), section, { section = it }) { it }
        }
        if (state.isLoading || state.isRefreshing) wide("loading") { TvLoading("Loading listening stats", TvLoadingShape.LINE) }
        when (section) {
            "Overview" -> {
                featureStat("listening", "Listening time", state.totalListeningLabel, inspect)
                featureStat("plays", "Plays", state.totalPlays.toString(), inspect)
                state.consistency?.let { consistency ->
                    featureStat("consistency", "Consistency", "${consistency.score}/100 · ${consistency.rating} · ${consistency.subtitle}", inspect)
                    featureStat("session", "Average session", "${consistency.avgSessionMinutes} min", inspect)
                    featureStat("active_days", "Active days this week", consistency.activeDaysThisWeek.toString(), inspect)
                    featureStat("streak", "Current streak", "${consistency.streakDays} days", inspect)
                }
                state.stages?.let { stages ->
                    listOf(stages.deepFocus, stages.flowState, stages.discovery).forEachIndexed { index, stage ->
                        featureStat("stage:$index", stage.name, "${stage.percent}% · ${stage.durationLabel} · ${stage.description}", inspect)
                    }
                }
                state.weeklyRhythm?.let { rhythm ->
                    featureStat("weekday", "Weekday average", rhythm.weekdayAvgLabel, inspect)
                    featureStat("weekend", "Weekend average", rhythm.weekendAvgLabel, inspect)
                }
                state.monthComparison?.let { months ->
                    featureStat("this_month", "This month", months.thisMonthLabel, inspect)
                    featureStat("last_month", "Last month", months.lastMonthLabel, inspect)
                }
                state.records?.let { records ->
                    featureStat("best_day", "Best day", "${records.bestDayDate} · ${records.bestDayPlays} plays · ${records.bestDayDurationLabel}", inspect)
                    featureStat("best_week", "Best week", "${records.bestWeekPlays} plays · ${records.bestWeekDurationLabel}", inspect)
                    featureStat("best_month", "Best month", "${records.bestMonthPlays} plays · ${records.bestMonthDurationLabel}", inspect)
                    featureStat("longest_streak", "Longest streak", "${records.longestStreakDays} days", inspect)
                }
            }
            "Timeline" -> {
                wide("metrics") { FeatureChoices(TimelineMetric.entries, state.selectedTimelineMetric, viewModel::setTimelineMetric) { it.label } }
                featureStat("peak", "Peak", "${state.peakSegmentName} · ${state.peakSegmentDuration}", inspect)
                if (state.timelineBars.isNotEmpty()) wide("timeline") {
                    val top = state.timelineBars.maxOf { it.value }.coerceAtLeast(0.001f)
                    TvBars(state.timelineBars.map { TvBar(it.label, it.valueLabel, it.value / top, it.isPeak) })
                }
            }
            "Rankings" -> {
                wide("categories") { FeatureChoices(CategoryFilter.entries, state.selectedCategory, viewModel::setCategory) { it.label } }
                state.categoryItems.forEachIndexed { index, ranked ->
                    featureStat("category:$index", "${ranked.rank}. ${ranked.title}", "${ranked.subtitle} · ${ranked.durationLabel}", inspect)
                }
                wide("tracks_title") { TvHeading("Tracks in this period") }
                itemsIndexed(state.tracksInRange, span = { _, _ -> GridItemSpan(maxLineSpan) }, key = { index, track -> "rank:$index:${track.title}:${track.artist}" }) { _, track ->
                    val playable = PlayableTrack(track.title, track.artist, artworkUrl = track.artworkUrl)
                    TvTrackRow(track.title, "${track.artist} · ${track.playCount} plays · ${track.durationLabel}", track.artworkUrl, {
                        player.play(playable)
                        onNavigate("tv_player")
                    }, track = playable)
                }
            }
            "Habits" -> {
                state.habits?.let { habits ->
                    featureStat("sessions", "Sessions", habits.totalSessions.toString(), inspect)
                    featureStat("average", "Average session", habits.avgSessionLabel, inspect)
                    featureStat("longest", "Longest session", habits.longestSessionLabel, inspect)
                    featureStat("per_day", "Sessions per day", habits.sessionsPerDay, inspect)
                    featureStat("most_active", "Most active day", habits.mostActiveDay, inspect)
                    featureStat("peak_slot", "Peak listening period", habits.peakTimelineSlot, inspect)
                }
                state.concentration?.let { concentration ->
                    featureStat("top3", "Top three share", "${concentration.top3SharePercent}%", inspect)
                    featureStat("avg_plays", "Average plays per track", concentration.avgPlaysPerTrack, inspect)
                    featureStat("unique", "Unique tracks", concentration.uniqueTracksCount.toString(), inspect)
                    featureStat("top1", "Top track", "${concentration.top1Percent}% · ${concentration.top1DurationLabel}", inspect)
                    featureStat("top23", "Tracks two and three", "${concentration.top2To3Percent}% · ${concentration.top2To3DurationLabel}", inspect)
                    featureStat("others", "Other tracks", "${concentration.othersPercent}% · ${concentration.othersDurationLabel}", inspect)
                }
            }
            "Activity" -> {
                wide("hourly_title") { TvHeading("Hourly rhythm") }
                if (state.hourlyRhythm.isNotEmpty()) wide("hourly") {
                    TvBars(state.hourlyRhythm.map { TvBar(it.label, "${it.count} plays", it.fraction, it.isPeak) })
                }
                wide("daily_title") { TvHeading("Listening activity") }
                state.activityHeatmap.forEach { day -> featureStat("day:${day.dateString}", day.dateString, day.durationLabel, inspect) }
            }
        }
    }
    metricDetail?.let { TvNoticeDialog(it) { metricDetail = null } }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

private fun LazyGridScope.featureStat(key: String, title: String, value: String, inspect: (String) -> Unit) {
    item(key = key) { TvStatTile(title, value) { inspect("$title\n$value") } }
}

/** The figure large, the rest of [value] (after its first " · ") small. */
@Composable
internal fun TvStatTile(title: String, value: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    TvAction(title, onClick, Modifier.fillMaxWidth().height(116.dp), focusScale = 1.03f, color = colors.surfaceContainerLow) { focused ->
        val soft = if (focused) colors.surface else colors.onSurfaceVariant
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                value.substringBefore(" · "), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = if (focused) colors.surface else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(value.substringAfter(" · ", ""), style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal class TvBar(val label: String, val value: String, val fraction: Float, val peak: Boolean)

/** A bar per entry. The remote moves along the bars and the focused one says its value. */
@Composable
internal fun TvBars(bars: List<TvBar>) {
    val colors = MaterialTheme.colorScheme
    var shown by remember(bars) { mutableIntStateOf(bars.indexOfFirst { it.peak }.coerceAtLeast(0)) }
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        bars.getOrNull(shown)?.let { Text("${it.label} · ${it.value}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            bars.forEachIndexed { index, bar ->
                TvAction(
                    "bar:$index", { shown = index },
                    Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.isFocused) shown = index }.semantics { contentDescription = "${bar.label}: ${bar.value}" },
                    shape = RoundedCornerShape(8.dp), focusScale = 1f, color = Color.Transparent,
                    focusedColor = colors.surfaceContainerHighest, focusedContentColor = colors.onSurface,
                ) { focused ->
                    Box(Modifier.fillMaxSize().padding(horizontal = 3.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight(bar.fraction.coerceIn(0.02f, 1f))
                                .background(if (focused) colors.onSurface else if (bar.peak) colors.primary else colors.onSurface.copy(alpha = 0.35f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Too many labels do not fit under their bars: name every third one.
            val step = if (bars.size > 12) 3 else 1
            bars.forEachIndexed { index, bar ->
                Text(
                    if (index % step == 0) bar.label else "", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                )
            }
        }
    }
}

private fun LazyListScope.featureTracks(tracks: List<GeneratedTrack>, prefix: String, play: (Int) -> Unit) {
    itemsIndexed(tracks, key = { index, track -> "$prefix:$index:${track.key}" }) { index, track ->
        TvTrackRow(track.name, track.artist, track.artworkUrl, { play(index) }, track = track.toPlayableTrack())
    }
}

@Composable
private fun FeatureActions(vararg actions: Pair<String, () -> Unit>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(actions.toList()) { _, action -> TvButton(action.first, action.second) }
    }
}

@Composable
private fun <T> FeatureChoices(options: List<T>, selected: T, select: (T) -> Unit, label: @Composable (T) -> String) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(options) { _, option ->
            val text = label(option)
            TvButton(text, { select(option) }, selected = selected == option)
        }
    }
}
