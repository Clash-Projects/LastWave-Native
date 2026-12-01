@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.RECOMMENDATION_TRACK_COUNT
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.generate.GenerateMode
import com.lastwave.app.ui.generate.GenerateViewModel
import com.lastwave.app.ui.generate.GenerateNavEvent
import com.lastwave.app.ui.generate.GENERATE_PERIODS
import com.lastwave.app.ui.generate.GENRE_QUICK_CHIPS
import com.lastwave.app.ui.discover.DiscoverViewModel
import com.lastwave.app.ui.genres.GENRE_PERIODS
import com.lastwave.app.ui.genres.GenreDetailSort
import com.lastwave.app.ui.genres.GenresViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.newreleases.NewReleasesViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.stats.*
import kotlinx.coroutines.flow.collect

@Composable
internal fun TvDiscoverScreen(onNavigate: (String) -> Unit, viewModel: DiscoverViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val queue = remember(state.tracks) { state.tracks.map { it.toPlayableTrack() } }
    val play: (Int) -> Unit = { index ->
        player.playDiscoverQueue(queue, index)
        onNavigate("tv_player")
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("Discover") }
        item("actions") { FeatureActions("Refresh" to viewModel::refresh, "Surprise me" to viewModel::surpriseMe) }
        if (queue.isNotEmpty()) item("queue_actions") {
            FeatureActions("Play all" to { play(0) }, "Save as playlist" to viewModel::saveAsPlaylist)
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading recommendations…") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::loadInitial) } }
        if (!state.isLoading && state.tracks.isEmpty() && state.error == null) item("empty") { TvMessage("No recommendations yet.", viewModel::refresh) }
        featureTracks(state.tracks, "discover", play)
        if (state.isLoadingMore) item("paging") { TvMessage("Loading more recommendations…") }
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
    LaunchedEffect(state.navigateToPlaylist) {
        if (state.navigateToPlaylist) {
            viewModel.consumeNavigateToPlaylist()
            onNavigate(Screen.Playlist.route)
        }
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading(genre ?: "Your genres") }
        if (genre == null) {
            item("periods") {
                FeatureChoices(GENRE_PERIODS.map { it.first }, state.period, viewModel::setPeriod) { period ->
                    GENRE_PERIODS.first { it.first == period }.second
                }
            }
            if (state.isLoading) item("loading") { TvMessage("Loading your genre profile…") }
            if (!state.isLoading && state.stats.isEmpty()) item("empty") { TvMessage("No genres for this period. Try another period or listen to more music.") }
            itemsIndexed(state.stats, key = { index, stat -> "$index:${stat.name}" }) { _, stat ->
                TvButton("${stat.name} · ${stat.count}", { viewModel.openDetail(stat.name) }, Modifier.fillMaxWidth())
            }
        } else {
            item("back") { TvButton("Back to genres", viewModel::closeDetail) }
            if (!state.detailLoading) item("actions") {
                FeatureActions(
                    "Start mix" to { viewModel.startMix(genre) },
                    (if (state.isDiscoverMode) "Your tracks" else "Discover more") to {
                        if (state.isDiscoverMode) viewModel.showYourTracks() else viewModel.discoverMore(genre)
                    },
                    "Save genre playlist" to { viewModel.exploreGenre(genre) },
                )
            }
            item("sort") {
                FeatureChoices(GenreDetailSort.entries, state.detailSort, viewModel::setDetailSort) {
                    it.name.lowercase().replaceFirstChar(Char::uppercase)
                }
            }
            if (state.detailLoading) item("loading") { TvMessage("Loading $genre tracks…") }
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
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("New releases") }
        item("refresh") { TvButton("Refresh", viewModel::refresh) }
        if (state.tracks.isNotEmpty()) item("actions") {
            FeatureActions(
                "Play all" to { viewModel.playAll(); onNavigate("tv_player") },
                "Shuffle all" to { viewModel.shuffle(); onNavigate("tv_player") },
            )
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading new releases…") }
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
            }, trailing = { TvTrackActionsButton(playable) })
        }
        if (state.isLoadingMore) item("paging") { TvMessage("Loading more releases…") }
        if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
            item("more") { TvButton("More releases", viewModel::loadMore) }
        }
    }
}

@Composable
internal fun TvGenerateScreen(onNavigate: (String) -> Unit, viewModel: GenerateViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.navEvents.collect { event ->
            when (event) {
                is GenerateNavEvent.NavigateToPlaylistLoading -> onNavigate(
                    event.playlistId?.let(Screen.PlaylistDetail::createRoute) ?: Screen.Playlist.route,
                )
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("Playlist generator") }
        if (state.isGenerating) {
            item("generating") { TvMessage(state.loadingMessage) }
        } else {
            item("modes") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                    items(GenerateMode.entries, key = { it.storageValue }) { mode ->
                        val label = stringResource(mode.labelRes)
                        TvButton(if (state.selectedMode == mode) "Selected: $label" else label, { viewModel.selectMode(mode) })
                    }
                }
            }
            state.selectedMode?.let { mode ->
                item("description") { Text(stringResource(mode.descriptionRes), style = MaterialTheme.typography.bodyLarge) }
                when (mode) {
                    GenerateMode.TOP, GenerateMode.LIBRARY -> item("periods") {
                        FeatureChoices(GENERATE_PERIODS.map { it.first }, state.period, viewModel::setPeriod) { period ->
                            stringResource(GENERATE_PERIODS.first { it.first == period }.second)
                        }
                    }
                    GenerateMode.SIMILAR_TRACKS -> {
                        item("song") {
                            OutlinedTextField(state.seedTrackName, viewModel::setSeedTrackName, Modifier.fillMaxWidth(), label = { Text("Seed song") }, singleLine = true)
                        }
                        item("artist") {
                            OutlinedTextField(state.seedArtistName, viewModel::setSeedArtistName, Modifier.fillMaxWidth(), label = { Text("Seed artist") }, singleLine = true)
                        }
                        item("seed_search") { FeatureActions("Search songs" to viewModel::searchSeedTrack, "Your top songs" to viewModel::loadTopTracksForSeed) }
                        itemsIndexed(state.seedTrackResults, key = { index, track -> "seed:$index:${track.key}" }) { _, track ->
                            TvTrackRow(track.name, track.artist, track.artworkUrl, { viewModel.pickSeedTrack(track) })
                        }
                    }
                    GenerateMode.SIMILAR_ARTISTS -> {
                        item("artist") {
                            OutlinedTextField(state.seedArtistQuery, viewModel::setSeedArtistQuery, Modifier.fillMaxWidth(), label = { Text("Seed artist") }, singleLine = true)
                        }
                        item("seed_search") { FeatureActions("Search artists" to viewModel::searchSeedArtist, "Your top artists" to viewModel::loadTopArtistsForSeed) }
                        itemsIndexed(state.seedArtistResults, key = { index, name -> "artist:$index:$name" }) { _, name ->
                            TvButton(name, { viewModel.pickSeedArtist(name) }, Modifier.fillMaxWidth())
                        }
                    }
                    GenerateMode.TAG -> {
                        item("tag") {
                            OutlinedTextField(state.tagInput, viewModel::setTagInput, Modifier.fillMaxWidth(), label = { Text("Genre or tag") }, singleLine = true)
                        }
                        item("suggested_tags") { FeatureChoices(GENRE_QUICK_CHIPS, state.tagInput, viewModel::setGenreChip) { it } }
                    }
                    else -> Unit
                }
                if (state.isSearchingSeed) item("seed_loading") { TvMessage("Finding seeds…") }
                item("count") {
                    if (mode == GenerateMode.RECOMMENDATIONS) {
                        Text("$RECOMMENDATION_TRACK_COUNT tracks", style = MaterialTheme.typography.titleMedium)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${state.trackCount} tracks", style = MaterialTheme.typography.titleMedium)
                            FeatureActions(*buildList {
                                if (state.trackCount > 5) add("Fewer tracks" to { viewModel.setTrackCount(state.trackCount - 1) })
                                if (state.trackCount < 35) add("More tracks" to { viewModel.setTrackCount(state.trackCount + 1) })
                            }.toTypedArray())
                        }
                    }
                }
                item("generate") { TvButton("Generate playlist", viewModel::generate) }
            }
        }
        state.error?.let { error -> item("error") {
            TvMessage(error)
            TvButton("Dismiss", viewModel::dismissError)
        } }
    }
}

@Composable
internal fun TvStatsScreen(onNavigate: (String) -> Unit, viewModel: ListeningStatsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var section by rememberSaveable { mutableStateOf("Overview") }
    var metricDetail by remember { mutableStateOf<String?>(null) }
    val inspect: (String) -> Unit = { metricDetail = it }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("Listening stats") }
        item("refresh") { TvButton("Refresh", viewModel::refresh) }
        item("ranges") { FeatureChoices(StatsTimeRange.entries, state.selectedRange, viewModel::setTimeRange) { it.label } }
        item("sections") {
            FeatureChoices(listOf("Overview", "Timeline", "Rankings", "Habits", "Activity"), section, { section = it }) { it }
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading listening stats…") }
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
                item("metrics") { FeatureChoices(TimelineMetric.entries, state.selectedTimelineMetric, viewModel::setTimelineMetric) { it.label } }
                featureStat("peak", "Peak", "${state.peakSegmentName} · ${state.peakSegmentDuration}", inspect)
                state.timelineBars.forEachIndexed { index, bar ->
                    featureStat("timeline:$index", bar.label, bar.valueLabel, inspect)
                }
            }
            "Rankings" -> {
                item("categories") { FeatureChoices(CategoryFilter.entries, state.selectedCategory, viewModel::setCategory) { it.label } }
                state.categoryItems.forEachIndexed { index, ranked ->
                    featureStat("category:$index", "${ranked.rank}. ${ranked.title}", "${ranked.subtitle} · ${ranked.durationLabel}", inspect)
                }
                item("tracks_title") { TvHeading("Tracks in this period") }
                itemsIndexed(state.tracksInRange, key = { index, track -> "rank:$index:${track.title}:${track.artist}" }) { _, track ->
                    val playable = PlayableTrack(track.title, track.artist, artworkUrl = track.artworkUrl)
                    TvTrackRow(track.title, "${track.artist} · ${track.playCount} plays · ${track.durationLabel}", track.artworkUrl, {
                        player.play(playable)
                        onNavigate("tv_player")
                    }, trailing = { TvTrackActionsButton(playable) })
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
                item("hourly_title") { TvHeading("Hourly rhythm") }
                state.hourlyRhythm.forEach { hour ->
                    featureStat("hour:${hour.hour}", "${hour.label}:00", "${hour.count} plays${if (hour.isPeak) " · Peak" else ""}", inspect)
                }
                item("daily_title") { TvHeading("Listening activity") }
                state.activityHeatmap.forEach { day -> featureStat("day:${day.dateString}", day.dateString, day.durationLabel, inspect) }
            }
        }
    }
    metricDetail?.let { TvNoticeDialog(it) { metricDetail = null } }
}

private fun LazyListScope.featureStat(key: String, title: String, value: String, inspect: (String) -> Unit) {
    item(key) { TvButton("$title · $value", { inspect("$title\n$value") }, Modifier.fillMaxWidth()) }
}

private fun LazyListScope.featureTracks(tracks: List<GeneratedTrack>, prefix: String, play: (Int) -> Unit) {
    itemsIndexed(tracks, key = { index, track -> "$prefix:$index:${track.key}" }) { index, track ->
        TvTrackRow(track.name, track.artist, track.artworkUrl, { play(index) }, trailing = { TvTrackActionsButton(track.toPlayableTrack()) })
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
            TvButton(if (selected == option) "Selected: $text" else text, { select(option) })
        }
    }
}
