package com.lastwave.app.ui.stats

import com.lastwave.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.home.HomeStatsOption
import com.lastwave.app.ui.home.HomeStatsSource

@Composable
fun ListeningStatsScreen(
    onBack: () -> Unit,
    viewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        GlassHeaderLayout(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 860.dp),
            header = { headerModifier, headerBackdrop ->
                ExpressiveHeader(
                    title = stringResource(R.string.nav_stats),
                    onBack = onBack,
                    backdrop = headerBackdrop,
                    modifier = headerModifier,
                )
            },
        ) { headerInset ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = headerInset + 8.dp,
                    bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    val colors = FilledTonalToggleButtonDefaults.filledTonalToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        ) {
                            ListeningSourceMenu(
                                options = state.sources,
                                selected = state.selectedSource,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onSelect = viewModel::selectSource,
                            )
                            Spacer(Modifier.width(8.dp))
                            StatsTimeRange.entries.forEachIndexed { index, range ->
                                FilledTonalToggleButton(
                                    checked = state.selectedRange == range,
                                    onCheckedChange = { viewModel.setTimeRange(range) },
                                    shapes = when (index) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        StatsTimeRange.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = colors,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(range.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }
                        }
                        IconButton(
                            onClick = viewModel::refresh,
                            enabled = !state.isRefreshing && !state.isLoading,
                        ) {
                            if (state.isRefreshing) {
                                ExpressiveInlineLoadingIndicator(size = 20.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, stringResource(R.string.stats_refresh))
                            }
                        }
                    }
                }
                if (state.isLoading) {
                    item {
                        Box(
                            Modifier.fillMaxWidth().fillParentMaxHeight(0.6f),
                            contentAlignment = Alignment.Center,
                        ) {
                            ExpressiveLoadingIndicator(message = stringResource(R.string.stats_loading))
                        }
                    }
                    return@LazyColumn
                }
                val error = state.error
                if (error != null) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().fillParentMaxHeight(0.6f).padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(error, style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = viewModel::refresh) { Text(stringResource(R.string.stats_retry)) }
                        }
                    }
                    return@LazyColumn
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryStatCard(
                            label = stringResource(R.string.stats_plays),
                            value = (if (state.totalsAreLowerBounds) "≥" else "") + state.totalPlays,
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        SummaryStatCard(
                            label = stringResource(R.string.stats_recorded_time),
                            value = state.totalListeningLabel,
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InsightMetric(stringResource(R.string.pd_tracks_label), state.uniqueTracks.toString(), Modifier.weight(1f))
                        InsightMetric(stringResource(R.string.local_tab_artists), state.uniqueArtists.toString(), Modifier.weight(1f))
                        InsightMetric(stringResource(R.string.stats_active_days), state.activeDays.toString(), Modifier.weight(1f))
                    }
                }
                item {
                    Text(
                        state.scopeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.canSyncListenBrainz && (state.selectedSource == HomeStatsSource.LOCAL || state.isSyncingListenBrainz || !state.syncStatus.isNullOrBlank())) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Rounded.Sync, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (state.isSyncingListenBrainz) stringResource(R.string.stats_syncing) else stringResource(R.string.stats_import_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = state.syncStatus ?: stringResource(R.string.stats_import_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                                if (state.isSyncingListenBrainz) {
                                    ExpressiveInlineLoadingIndicator(size = 20.dp)
                                } else {
                                    Button(onClick = viewModel::syncListenBrainzToLocal) {
                                        Text(stringResource(R.string.common_sync))
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.totalPlays == 0) {
                    item {
                        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.BarChart, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                Text(stringResource(R.string.stats_empty), style = MaterialTheme.typography.titleLarge)
                                Text(
                                    if (state.selectedSource == HomeStatsSource.LOCAL)
                                        stringResource(R.string.stats_empty_local)
                                    else stringResource(R.string.stats_empty_remote),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
                state.consistency?.let { consistency ->
                    item { ConsistencyScoreCard(consistency) }
                }
                if (state.timelineBars.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.stats_timeline), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(TimelineMetric.PLAY_COUNT, TimelineMetric.LISTENING_TIME)) { metric ->
                                    StatsFilterChip(metric.label, state.selectedTimelineMetric == metric, onClick = {
                                        viewModel.setTimelineMetric(metric)
                                    })
                                }
                            }
                            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.padding(20.dp)) {
                                    Text(state.selectedRange.label, style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(12.dp))
                                    ListeningStatsBarChart(state.timelineBars)
                                    Text(
                                        stringResource(R.string.stats_bar_hint),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.hourlyRhythm.isNotEmpty()) {
                    item { HourlyRhythmChart(state.hourlyRhythm) }
                }
                state.weeklyRhythm?.let { rhythm ->
                    item { WeeklyRhythmCard(rhythm) }
                }
                state.monthComparison?.let { cmp ->
                    item { MonthComparisonCard(cmp) }
                }
                if (state.activityHeatmap.isNotEmpty()) {
                    item { ActivityHeatmapGrid(state.activityHeatmap) }
                }
                state.records?.let { records ->
                    item { PersonalRecordsCard(records) }
                }
                state.stages?.let { stages ->
                    item { ListeningStagesCard(stages) }
                }
                state.habits?.let { habits ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.stats_sessions_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HabitItemRow(stringResource(R.string.stats_sessions), stringResource(R.string.stats_session_rate, habits.totalSessions, habits.sessionsPerDay), Icons.Rounded.History, Modifier.weight(1f))
                                HabitItemRow(stringResource(R.string.stats_avg_session), habits.avgSessionLabel, Icons.Rounded.Timer, Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HabitItemRow(stringResource(R.string.stats_longest), habits.longestSessionLabel, Icons.Rounded.TrendingUp, Modifier.weight(1f))
                                HabitItemRow(stringResource(R.string.stats_best_day), "${habits.mostActiveDay} · ${habits.peakTimelineSlot}", Icons.Rounded.CalendarMonth, Modifier.weight(1f))
                            }
                        }
                    }
                }
                state.concentration?.let { concentration ->
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                DonutConcentrationChart(concentration.top3SharePercent)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(R.string.stats_rotation), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        stringResource(R.string.stats_rotation_count, concentration.uniqueTracksCount, concentration.avgPlaysPerTrack),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    HabitItemRow(stringResource(R.string.stats_top_track, concentration.top1Percent), concentration.top1DurationLabel, Icons.Rounded.MusicNote)
                                }
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.stats_on_repeat), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(CategoryFilter.SONG, CategoryFilter.ARTIST, CategoryFilter.ALBUM)) { category ->
                                StatsFilterChip(category.label, state.selectedCategory == category, onClick = {
                                    viewModel.setCategory(category)
                                })
                            }
                        }
                    }
                }
                if (state.categoryItems.isEmpty()) {
                    item {
                        Text(
                            stringResource(when (state.selectedCategory) {
                                CategoryFilter.SONG -> R.string.stats_no_songs
                                CategoryFilter.ARTIST -> R.string.stats_no_artists
                                CategoryFilter.ALBUM -> R.string.stats_no_albums
                                CategoryFilter.GENRE -> R.string.stats_no_genres
                            }),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(state.categoryItems) { item -> RankedCategoryRow(item) }
                }
            }
        }
    }
}

@Composable
private fun InsightMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ListeningSourceMenu(
    options: List<HomeStatsOption>,
    selected: HomeStatsSource,
    containerColor: Color,
    onSelect: (HomeStatsSource) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(24.dp),
            color = containerColor,
        ) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(selected.label.substringBefore(" ("), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, stringResource(R.string.stats_provider), modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.source.label)
                            if (option.username.isNotBlank()) Text(option.username, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    trailingIcon = {
                        if (option.source == selected) Icon(Icons.Rounded.Check, null)
                    },
                    onClick = { expanded = false; onSelect(option.source) },
                )
            }
        }
    }
}
