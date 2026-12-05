package com.lastwave.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.home.HomeStatsOption
import com.lastwave.app.ui.home.HomeStatsSource
import com.lastwave.app.ui.shell.FloatingNavDefaults

@Composable
fun ListeningStatsScreen(
    onBack: () -> Unit,
    viewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().adaptiveContentWidth(maxWidth = 860.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.storage_back)) }
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_listening_stats_a760b2), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ListeningSourceMenu(state.sources, state.selectedSource, viewModel::selectSource)
                    IconButton(onClick = viewModel::refresh, enabled = !state.isRefreshing) {
                        if (state.isRefreshing) ExpressiveInlineLoadingIndicator(size = 24.dp)
                        else Icon(Icons.Rounded.Refresh, "Refresh statistics")
                    }
                }
            }
        },
    ) { insets ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.Center) {
                ExpressiveLoadingIndicator(message = localizationContext.getString(com.lastwave.app.R.string.ui_reading_your_listening_history))
            }
            return@Scaffold
        }
        val error = state.error
        if (error != null) {
            Column(Modifier.fillMaxSize().padding(insets).padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                Button(onClick = viewModel::refresh) { Text(localizationContext.getString(com.lastwave.app.R.string.fpd_retry)) }
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets).adaptiveContentWidth(maxWidth = 860.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp,
                top = 8.dp, bottom = FloatingNavDefaults.contentBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_your_listening_in_focus), style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold)
                    Text(androidx.compose.ui.res.stringResource(state.selectedSource.labelRes), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StatsTimeRange.entries) { range ->
                        StatsFilterChip(androidx.compose.ui.res.stringResource(range.labelRes), state.selectedRange == range, { viewModel.setTimeRange(range) })
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStatCard(localizationContext.getString(com.lastwave.app.R.string.ui_plays_a6bc73), (if (state.totalsAreLowerBounds) "≥" else "") + state.totalPlays, Modifier.weight(1f),
                        MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    SummaryStatCard(localizationContext.getString(com.lastwave.app.R.string.ui_recorded_time), state.totalListeningLabel, Modifier.weight(1f),
                        MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsightMetric(localizationContext.getString(com.lastwave.app.R.string.pd_tracks_label), state.uniqueTracks.toString(), Modifier.weight(1f))
                    InsightMetric(localizationContext.getString(com.lastwave.app.R.string.local_tab_artists), state.uniqueArtists.toString(), Modifier.weight(1f))
                    InsightMetric(localizationContext.getString(com.lastwave.app.R.string.ui_active_days), state.activeDays.toString(), Modifier.weight(1f))
                }
            }
            item {
                Text(state.scopeLabel, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    text = if (state.isSyncingListenBrainz) localizationContext.getString(com.lastwave.app.R.string.ui_syncing_listenbrainz_history) else localizationContext.getString(com.lastwave.app.R.string.ui_listenbrainz_local_data),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = state.syncStatus ?: localizationContext.getString(com.lastwave.app.R.string.ui_import_your_listenbrainz_listens_directly_into_local_stats),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                )
                            }
                            if (state.isSyncingListenBrainz) {
                                ExpressiveInlineLoadingIndicator(size = 20.dp)
                            } else {
                                Button(onClick = viewModel::syncListenBrainzToLocal) {
                                    Text(localizationContext.getString(com.lastwave.app.R.string.common_sync))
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
                            Text(localizationContext.getString(com.lastwave.app.R.string.ui_your_next_listen_starts_the_story), style = MaterialTheme.typography.titleLarge)
                            Text(if (state.selectedSource == HomeStatsSource.LOCAL)
                                localizationContext.getString(com.lastwave.app.R.string.ui_play_music_in_lastwave_or_save_your_listenbrainz_history_fro)
                                else localizationContext.getString(com.lastwave.app.R.string.ui_there_are_no_dated_listens_in_this_range_try_all_time_or_cho),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (state.timelineBars.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(localizationContext.getString(com.lastwave.app.R.string.ui_listening_timeline_88101f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(TimelineMetric.PLAY_COUNT, TimelineMetric.LISTENING_TIME)) { metric ->
                                StatsFilterChip(androidx.compose.ui.res.stringResource(metric.labelRes), state.selectedTimelineMetric == metric,
                                    { viewModel.setTimelineMetric(metric) })
                            }
                        }
                        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.padding(20.dp)) {
                                Text(androidx.compose.ui.res.stringResource(state.selectedRange.labelRes), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(12.dp))
                                ListeningStatsBarChart(state.timelineBars)
                                Text(localizationContext.getString(com.lastwave.app.R.string.ui_tap_a_bar_to_see_its_value), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (state.activityHeatmap.isNotEmpty()) {
                item { ActivityHeatmapGrid(state.activityHeatmap) }
                item {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(localizationContext.getString(com.lastwave.app.R.string.ui_longest_recorded_streak), style = MaterialTheme.typography.titleMedium)
                                Text(localizationContext.getString(com.lastwave.app.R.string.ui_consecutive_days_with_a_dated_listen), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${state.longestStreak}d", style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_on_repeat), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(CategoryFilter.SONG, CategoryFilter.ARTIST, CategoryFilter.ALBUM)) { category ->
                            StatsFilterChip(androidx.compose.ui.res.stringResource(category.labelRes), state.selectedCategory == category,
                                { viewModel.setCategory(category) })
                        }
                    }
                }
            }
            if (state.categoryItems.isEmpty()) {
                item { Text(localizationContext.getString(com.lastwave.app.R.string.ui_no_1_s_rankings_available_for_this_range, (androidx.compose.ui.res.stringResource(state.selectedCategory.labelRes).lowercase()).toString()),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items(state.categoryItems) { item -> RankedCategoryRow(item) }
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
private fun ListeningSourceMenu(options: List<HomeStatsOption>, selected: HomeStatsSource, onSelect: (HomeStatsSource) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(androidx.compose.ui.res.stringResource(selected.labelRes).substringBefore(" ("), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, "Choose statistics provider", modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = {
                    Column {
                        Text(androidx.compose.ui.res.stringResource(option.source.labelRes))
                        if (option.username.isNotBlank()) Text(option.username, style = MaterialTheme.typography.bodySmall)
                    }
                }, trailingIcon = {
                    if (option.source == selected) Icon(Icons.Rounded.Check, null)
                }, onClick = { expanded = false; onSelect(option.source) })
            }
        }
    }
}
