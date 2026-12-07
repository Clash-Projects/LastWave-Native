package com.lastwave.app.ui.stats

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported

@Composable
fun ListeningStatsScreen(
    onBack: () -> Unit,
    viewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val useGlassPill = LocalLiquidGlass.current && isLiquidGlassBackdropSupported()
    val isDark = LocalIsDarkTheme.current
    val pillColor = if (useGlassPill) {
        Color.White.copy(alpha = if (isDark) 0.12f else 0.20f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }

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
                    title = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.common_listening_stats),
                    subtitle = androidx.compose.ui.res.stringResource(state.selectedSource.labelRes),
                    onBack = onBack,
                    backdrop = headerBackdrop,
                    modifier = headerModifier,
                    actions = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ListeningSourceMenu(
                                options = state.sources,
                                selected = state.selectedSource,
                                containerColor = pillColor,
                                onSelect = viewModel::selectSource,
                            )
                            FilledTonalIconButton(
                                onClick = viewModel::refresh,
                                enabled = !state.isRefreshing,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = pillColor),
                            ) {
                                if (state.isRefreshing) {
                                    ExpressiveInlineLoadingIndicator(size = 20.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, "Refresh statistics")
                                }
                            }
                        }
                    },
                )
            },
        ) { headerInset ->
            if (state.isLoading) {
                Box(
                    Modifier.fillMaxSize().safeHorizontalContentPadding().padding(top = headerInset),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(message = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_reading_your_listening_history))
                }
                return@GlassHeaderLayout
            }
            val error = state.error
            if (error != null) {
                Column(
                    Modifier.fillMaxSize().safeHorizontalContentPadding().padding(top = headerInset, start = 24.dp, end = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = viewModel::refresh) { Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.fpd_retry)) }
                }
                return@GlassHeaderLayout
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp + headerInset,
                    bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StatsTimeRange.entries) { range ->
                            StatsFilterChip(androidx.compose.ui.res.stringResource(range.labelRes), state.selectedRange == range, onClick = { viewModel.setTimeRange(range) })
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryStatCard(
                            label = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.common_plays),
                            value = (if (state.totalsAreLowerBounds) "≥" else "") + state.totalPlays,
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        SummaryStatCard(
                            label = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_recorded_time),
                            value = state.totalListeningLabel,
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InsightMetric(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.pd_tracks_label), state.uniqueTracks.toString(), Modifier.weight(1f))
                        InsightMetric(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.local_tab_artists), state.uniqueArtists.toString(), Modifier.weight(1f))
                        InsightMetric(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_active_days), state.activeDays.toString(), Modifier.weight(1f))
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
                                        text = if (state.isSyncingListenBrainz) com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_syncing_listenbrainz_history) else com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_listenbrainz_local_data),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = state.syncStatus ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_import_your_listenbrainz_listens_directly_into_local_stats),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                                if (state.isSyncingListenBrainz) {
                                    ExpressiveInlineLoadingIndicator(size = 20.dp)
                                } else {
                                    Button(onClick = viewModel::syncListenBrainzToLocal) {
                                        Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.common_sync))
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
                                Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_your_next_listen_starts_the_story), style = MaterialTheme.typography.titleLarge)
                                Text(
                                    if (state.selectedSource == HomeStatsSource.LOCAL)
                                        "Play music in LastWave, or save your ListenBrainz history from Settings -> Scrobblers -> ListenBrainz."
                                    else com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_there_are_no_dated_listens_in_this_range_try_all_time_or_cho),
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
                            Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.stats_listening_timeline), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(TimelineMetric.PLAY_COUNT, TimelineMetric.LISTENING_TIME)) { metric ->
                                    StatsFilterChip(androidx.compose.ui.res.stringResource(metric.labelRes), state.selectedTimelineMetric == metric, onClick = {
                                        viewModel.setTimelineMetric(metric)
                                    })
                                }
                            }
                            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.padding(20.dp)) {
                                    Text(androidx.compose.ui.res.stringResource(state.selectedRange.labelRes), style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(12.dp))
                                    ListeningStatsBarChart(state.timelineBars)
                                    Text(
                                        com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_tap_a_bar_to_see_its_value),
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
                            Text("Session insights", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HabitItemRow("Sessions", "${habits.totalSessions} (${habits.sessionsPerDay}/day)", Icons.Rounded.History, Modifier.weight(1f))
                                HabitItemRow(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.stats_average_session_short), habits.avgSessionLabel, Icons.Rounded.Timer, Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HabitItemRow("Longest", habits.longestSessionLabel, Icons.Rounded.TrendingUp, Modifier.weight(1f))
                                HabitItemRow(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.stats_best_day), "${habits.mostActiveDay} · ${habits.peakTimelineSlot}", Icons.Rounded.CalendarMonth, Modifier.weight(1f))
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
                                    Text("Rotation focus", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${concentration.uniqueTracksCount} tracks · ${concentration.avgPlaysPerTrack} avg plays",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    HabitItemRow("Top track (${concentration.top1Percent}%)", concentration.top1DurationLabel, Icons.Rounded.MusicNote)
                                }
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_on_repeat), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(CategoryFilter.SONG, CategoryFilter.ARTIST, CategoryFilter.ALBUM)) { category ->
                                StatsFilterChip(androidx.compose.ui.res.stringResource(category.labelRes), state.selectedCategory == category, onClick = {
                                    viewModel.setCategory(category)
                                })
                            }
                        }
                    }
                }
                if (state.categoryItems.isEmpty()) {
                    item {
                        Text(
                            com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_no_1_s_rankings_available_for_this_range, (androidx.compose.ui.res.stringResource(state.selectedCategory.labelRes).lowercase()).toString()),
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
            Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(androidx.compose.ui.res.stringResource(selected.labelRes).substringBefore(" ("), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, "Choose statistics provider", modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(androidx.compose.ui.res.stringResource(option.source.labelRes))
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
