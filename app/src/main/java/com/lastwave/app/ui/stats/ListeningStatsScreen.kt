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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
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
                    subtitle = state.selectedSource.label,
                    onBack = onBack,
                    backdrop = headerBackdrop,
                    modifier = headerModifier,
                )
            },
        ) { headerInset ->
            Column(
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding().padding(top = headerInset),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    ListeningSourceMenu(
                        options = state.sources,
                        selected = state.selectedSource,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        onSelect = viewModel::selectSource,
                    )
                    FilledTonalIconButton(
                        onClick = viewModel::refresh,
                        enabled = !state.isRefreshing && !state.isLoading,
                    ) {
                        if (state.isRefreshing) {
                            ExpressiveInlineLoadingIndicator(size = 20.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, "Refresh statistics")
                        }
                    }
                }
                if (state.isLoading) {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(message = "Reading your listening history")
                    }
                    return@Column
                }
                val error = state.error
                if (error != null) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(error, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = viewModel::refresh) { Text("Try again") }
                    }
                    return@Column
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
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
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        ) {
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
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStatCard(
                                label = "Plays",
                                value = (if (state.totalsAreLowerBounds) "≥" else "") + state.totalPlays,
                                modifier = Modifier.weight(1f),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            SummaryStatCard(
                                label = "Recorded time",
                                value = state.totalListeningLabel,
                                modifier = Modifier.weight(1f),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InsightMetric("Tracks", state.uniqueTracks.toString(), Modifier.weight(1f))
                            InsightMetric("Artists", state.uniqueArtists.toString(), Modifier.weight(1f))
                            InsightMetric("Active days", state.activeDays.toString(), Modifier.weight(1f))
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
                                            text = if (state.isSyncingListenBrainz) "Syncing ListenBrainz history" else "ListenBrainz -> Local data",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Text(
                                            text = state.syncStatus ?: "Import your ListenBrainz listens directly into Local stats.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    if (state.isSyncingListenBrainz) {
                                        ExpressiveInlineLoadingIndicator(size = 20.dp)
                                    } else {
                                        Button(onClick = viewModel::syncListenBrainzToLocal) {
                                            Text("Sync")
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
                                    Text("Your next listen starts the story", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        if (state.selectedSource == HomeStatsSource.LOCAL)
                                            "Play music in LastWave, or save your ListenBrainz history from Settings -> Scrobblers -> ListenBrainz."
                                        else "There are no dated listens in this range. Try All Time or choose another source.",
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
                                Text("Listening timeline", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                                            "Tap a bar to see its value",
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
                                    HabitItemRow("Avg session", habits.avgSessionLabel, Icons.Rounded.Timer, Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    HabitItemRow("Longest", habits.longestSessionLabel, Icons.Rounded.TrendingUp, Modifier.weight(1f))
                                    HabitItemRow("Best day", "${habits.mostActiveDay} · ${habits.peakTimelineSlot}", Icons.Rounded.CalendarMonth, Modifier.weight(1f))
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
                            Text("On repeat", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                                "No ${state.selectedCategory.label.lowercase()} rankings available for this range.",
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
                Text(selected.label.substringBefore(" ("), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, "Choose statistics provider", modifier = Modifier.size(18.dp))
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
