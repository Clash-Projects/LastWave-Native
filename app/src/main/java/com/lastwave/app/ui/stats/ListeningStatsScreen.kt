package com.lastwave.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.wrapped.isMusicServiceCover
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.home.HomeStatsOption
import com.lastwave.app.ui.home.HomeStatsSource
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.wrapped.components.Xp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListeningStatsScreen(
    onBack: () -> Unit,
    onOpenInsights: () -> Unit = {},
    viewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        GlassHeaderLayout(
            modifier = Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 860.dp),
            header = { headerModifier, headerBackdrop ->
                ExpressiveHeader(
                    title = stringResource(R.string.nav_stats),
                    onBack = onBack,
                    backdrop = headerBackdrop,
                    modifier = headerModifier,
                )
            },
        ) { headerInset ->
            val pullState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = state.isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = headerInset),
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().safeHorizontalContentPadding(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = headerInset + 8.dp,
                        bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Segmented(
                            options = StatsTimeRange.entries,
                            selected = state.selectedRange,
                            label = { it.label },
                            onSelect = viewModel::setTimeRange,
                        )
                    }
                    // JellyWave: Reverb (year in review) and Insights entry points.
                    item { ReverbEntry() }
                    item {
                        Surface(
                            onClick = onOpenInsights,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                                Text("Insights", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("Genres, time of day, skips and more from your listening", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                            }
                        }
                    }
                    when {
                        state.isLoading -> item {
                            Box(Modifier.fillMaxWidth().fillParentMaxHeight(0.6f), contentAlignment = Alignment.Center) {
                                ExpressiveLoadingIndicator()
                            }
                        }
                        state.error != null -> item {
                            Column(
                                Modifier.fillMaxWidth().fillParentMaxHeight(0.6f).padding(horizontal = 8.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(state.error.orEmpty(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = viewModel::refresh) { Text(stringResource(R.string.stats_retry)) }
                            }
                        }
                        else -> statsContent(state, viewModel)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.statsContent(state: ListeningStatsUiState, viewModel: ListeningStatsViewModel) {
    item { HeroCard(state, viewModel::selectSource) }
    item {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(stringResource(R.string.pd_tracks_label), state.uniqueTracks.toString(), Modifier.weight(1f))
            CountTile(stringResource(R.string.local_tab_artists), state.uniqueArtists.toString(), Modifier.weight(1f))
            CountTile(stringResource(R.string.stats_active_days), state.activeDays.toString(), Modifier.weight(1f))
        }
    }
    if (state.canSyncListenBrainz && state.selectedSource == HomeStatsSource.LOCAL) {
        item { ImportCard(state, viewModel::syncListenBrainzToLocal) }
    }
    if (state.totalPlays == 0) {
        item { EmptyCard(state.selectedSource) }
        return
    }

    if (state.timelineBars.isNotEmpty()) {
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stats_timeline), style = Xp.title, modifier = Modifier.weight(1f))
                    Segmented(
                        options = listOf(TimelineMetric.PLAY_COUNT, TimelineMetric.LISTENING_TIME),
                        selected = state.selectedTimelineMetric,
                        label = { if (it == TimelineMetric.PLAY_COUNT) "Plays" else "Time" },
                        onSelect = viewModel::setTimelineMetric,
                        fill = false,
                    )
                }
                Spacer(Modifier.height(12.dp))
                ListeningStatsBarChart(state.timelineBars, height = 200.dp)
            }
        }
    }

    if (state.hourlyRhythm.isNotEmpty()) {
        item { RhythmCard(state.hourlyRhythm, state.weeklyRhythm) }
    }

    item {
        val highlights = highlightsOf(state)
        if (highlights.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(stringResource(R.string.stats_records))
                highlights.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { HighlightTile(it, Modifier.weight(1f).fillMaxHeight()) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (state.activityHeatmap.isNotEmpty()) {
        item { ActivityHeatmapGrid(state.activityHeatmap) }
    }

    item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle(stringResource(R.string.stats_on_repeat))
            Segmented(
                options = listOf(CategoryFilter.SONG, CategoryFilter.ARTIST, CategoryFilter.ALBUM),
                selected = state.selectedCategory,
                label = { it.label + "s" },
                onSelect = viewModel::setCategory,
            )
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
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    } else {
        item {
            // One block with 2dp gaps reads as a single segmented list.
            val rows = state.categoryItems
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEachIndexed { index, row -> TopRow(row, first = index == 0, last = index == rows.lastIndex) }
            }
        }
    }
}

/** Full-width connected button group; every option gets an equal share so no label is cut. */
@Composable
private fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    fill: Boolean = true,
) {
    val colors = FilledTonalToggleButtonDefaults.filledTonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primary,
        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
    )
    Row(
        modifier = if (fill) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            FilledTonalToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = colors,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = (if (fill) Modifier.weight(1f) else Modifier).heightIn(min = if (fill) 48.dp else 40.dp),
            ) {
                Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun HeroCard(state: ListeningStatsUiState, onSelectSource: (HomeStatsSource) -> Unit) {
    val onColor = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = onColor) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 18.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (state.selectedRange) {
                        StatsTimeRange.TODAY -> "TODAY"
                        StatsTimeRange.WEEK -> "THIS WEEK"
                        StatsTimeRange.MONTH_TO_DATE -> "THIS MONTH"
                        StatsTimeRange.YEAR_TO_DATE -> "THIS YEAR"
                    },
                    style = Xp.overline,
                    color = onColor.copy(alpha = 0.75f),
                    modifier = Modifier.weight(1f),
                )
                if (state.sources.size > 1) SourcePill(state.sources, state.selectedSource, onSelectSource, onColor)
            }
            Spacer(Modifier.height(12.dp))
            Text(state.totalListeningLabel, style = Xp.hero(60.sp), maxLines = 1, softWrap = false)
            Text(stringResource(R.string.stats_recorded_time), style = Xp.label, color = onColor.copy(alpha = 0.75f))
            Spacer(Modifier.height(16.dp))
            Text(
                (if (state.totalsAreLowerBounds) "≥ " else "") + "${state.totalPlays} " +
                    stringResource(R.string.stats_plays).lowercase(),
                style = Xp.soft(24.sp),
            )
        }
    }
}

@Composable
private fun SourcePill(
    options: List<HomeStatsOption>,
    selected: HomeStatsSource,
    onSelect: (HomeStatsSource) -> Unit,
    onColor: Color,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, shape = CircleShape, color = onColor.copy(alpha = 0.1f), contentColor = onColor) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(selected.label.substringBefore(" ("), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                Icon(Icons.Rounded.ExpandMore, stringResource(R.string.stats_provider), Modifier.size(20.dp))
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
                    trailingIcon = { if (option.source == selected) Icon(Icons.Rounded.Check, null) },
                    onClick = { expanded = false; onSelect(option.source) },
                )
            }
        }
    }
}

@Composable
private fun CountTile(label: String, value: String, modifier: Modifier) {
    Surface(modifier.fillMaxHeight(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Text(value, style = Xp.number(28.sp), maxLines = 1, softWrap = false)
            Spacer(Modifier.height(2.dp))
            Text(label, style = Xp.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) { content() }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = Xp.title, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp))
}

@Composable
private fun RhythmCard(hours: List<HourlyRhythmBar>, weekly: WeeklyRhythmData?) {
    val peak = hours.firstOrNull { it.isPeak }
    Card {
        Text(stringResource(R.string.stats_hourly_rhythm), style = Xp.title)
        if (peak != null) {
            Text("Most listening around ${hourLabel(peak.hour)}", style = Xp.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            hours.forEach { bar ->
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight(bar.fraction.coerceIn(0.06f, 1f))
                        .clip(CircleShape)
                        .background(if (bar.isPeak) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("12am", "6am", "12pm", "6pm", "12am").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (weekly != null) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStat(stringResource(R.string.stats_weekday_avg), weekly.weekdayAvgLabel, Modifier.weight(1f))
                MiniStat(stringResource(R.string.stats_weekend_avg), weekly.weekendAvgLabel, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Surface(modifier.fillMaxHeight(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value, style = Xp.number(20.sp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun hourLabel(hour: Int): String = when {
    hour == 0 -> "12am"
    hour < 12 -> "${hour}am"
    hour == 12 -> "12pm"
    else -> "${hour - 12}pm"
}

private data class Highlight(val label: String, val value: String, val detail: String? = null, val accent: Boolean = false)

@Composable
private fun highlightsOf(state: ListeningStatsUiState): List<Highlight> = buildList {
    state.records?.let { r ->
        if (r.bestDayPlays > 0) {
            add(Highlight(stringResource(R.string.stats_best_day), "${r.bestDayPlays} plays",
                listOf(r.bestDayDate, r.bestDayDurationLabel).filter { it.isNotBlank() }.joinToString(" · "), accent = true))
        }
        if (r.longestStreakDays > 0) {
            add(Highlight(stringResource(R.string.stats_longest_streak), "${r.longestStreakDays} ${if (r.longestStreakDays == 1) "day" else "days"}"))
        }
        if (r.bestWeekPlays > 0) add(Highlight(stringResource(R.string.stats_best_week), "${r.bestWeekPlays} plays", r.bestWeekDurationLabel))
        if (r.bestMonthPlays > 0) add(Highlight(stringResource(R.string.stats_best_month), "${r.bestMonthPlays} plays", r.bestMonthDurationLabel))
    }
    state.habits?.let { h ->
        add(Highlight(stringResource(R.string.stats_avg_session), h.avgSessionLabel, "${h.totalSessions} ${stringResource(R.string.stats_sessions).lowercase()}"))
        add(Highlight(stringResource(R.string.stats_longest), h.longestSessionLabel))
        if (h.mostActiveDay.isNotBlank()) add(Highlight("Favourite day", h.mostActiveDay, h.peakTimelineSlot.takeIf { it.isNotBlank() }))
    }
    state.monthComparison?.let { m ->
        add(Highlight(stringResource(R.string.stats_this_month), m.thisMonthLabel, "${stringResource(R.string.stats_last_month)}: ${m.lastMonthLabel}"))
    }
}

@Composable
private fun HighlightTile(h: Highlight, modifier: Modifier) {
    val container = if (h.accent) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val onColor = if (h.accent) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = container, contentColor = onColor) {
        Column(Modifier.padding(16.dp)) {
            Text(h.label, style = Xp.label, color = onColor.copy(alpha = 0.72f))
            Spacer(Modifier.height(6.dp))
            Text(h.value, style = Xp.number(24.sp))
            if (!h.detail.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(h.detail, style = MaterialTheme.typography.bodySmall, color = onColor.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun TopRow(item: RankedCategoryItem, first: Boolean, last: Boolean) {
    val big = 24.dp
    val small = 6.dp
    val hero = item.rank == 1
    Surface(
        shape = RoundedCornerShape(
            topStart = if (first) big else small, topEnd = if (first) big else small,
            bottomStart = if (last) big else small, bottomEnd = if (last) big else small,
        ),
        color = if (hero) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (hero) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.rank.toString(),
                style = Xp.number(20.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.width(30.dp),
            )
            Spacer(Modifier.width(10.dp))
            ArtworkImage(
                name = item.artworkName,
                artist = item.artworkArtist,
                embeddedUrl = item.artworkUrl?.takeIf { isMusicServiceCover(it) },
                fallbackIcon = Icons.Rounded.MusicNote,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotBlank()) {
                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(item.durationLabel, style = Xp.number(15.sp), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun ImportCard(state: ListeningStatsUiState, onSync: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Sync, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (state.isSyncingListenBrainz) R.string.stats_syncing else R.string.stats_import_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                state.syncStatus?.takeIf { it.isNotBlank() }?.let {
                    Text(it.trimEnd('.', '…'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.isSyncingListenBrainz) {
                ExpressiveInlineLoadingIndicator(size = 22.dp, modifier = Modifier.padding(end = 12.dp))
            } else {
                TextButton(onClick = onSync) { Text(stringResource(R.string.common_sync)) }
            }
        }
    }
}

@Composable
private fun EmptyCard(source: HomeStatsSource) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.BarChart, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
            Text(stringResource(R.string.stats_empty), style = Xp.title, textAlign = TextAlign.Center)
            Text(
                stringResource(if (source == HomeStatsSource.LOCAL) R.string.stats_empty_local else R.string.stats_empty_remote),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
