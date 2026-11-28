package com.lastwave.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.taste.Ranked
import com.lastwave.app.data.taste.StatsReport
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.shell.FloatingNavDefaults

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MONTHS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

/** Taste-engine stats: what you play, when, and what you skip. Built on [StatsReport] so a year in review can reuse it. */
@Composable
fun InsightsScreen(onBack: () -> Unit, viewModel: InsightsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val report = state.report
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().adaptiveContentWidth(maxWidth = 860.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "Insights", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 8.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 860.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = FloatingNavDefaults.contentBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.ranges.size) { i ->
                        StatsFilterChip(state.ranges[i].label, state.selected == i, { viewModel.select(i) })
                    }
                }
            }
            if (report == null || (state.loading && report.plays == 0)) {
                item { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator() } }
                return@LazyColumn
            }
            if (report.plays == 0) {
                item {
                    Text(
                        "Nothing logged for this period yet. Insights fill in as you listen.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryStatCard("Listening", formatListening(report.totalMs), Modifier.weight(1f),
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        SummaryStatCard("Plays", report.plays.toString(), Modifier.weight(1f),
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryStatCard("Skip rate", "${report.skipRate}%", Modifier.weight(1f))
                        SummaryStatCard("New artists", report.newArtists.toString(), Modifier.weight(1f))
                    }
                }
            }
            item { HourCard(report) }
            item { Section("Day and night") { DayPartsCard(report) } }
            item {
                Section("Days of the week") {
                    Bars(report.weekdayMs, WEEKDAYS, null, {})
                }
            }
            if (report.topGenres.isNotEmpty()) item { Section("Top genres") { RankedList(report.topGenres, "plays") } }
            if (report.topArtists.isNotEmpty()) item { Section("Top artists") { RankedList(report.topArtists, "plays") } }
            if (report.topTracks.isNotEmpty()) item { Section("Top songs") { RankedList(report.topTracks, "plays", showSub = true) } }
            if (report.topAlbums.isNotEmpty()) item { Section("Top albums") { RankedList(report.topAlbums, "plays", showSub = true) } }
            if (report.mostSkipped.isNotEmpty()) item {
                Section("Skipped the most") {
                    RankedList(report.mostSkipped.map { it.copy(ms = it.plays.toLong()) }, "skips", byCount = true)
                }
            }
            item { Section("Highlights") { Highlights(report) } }
            if (report.monthMs.count { it > 0 } > 1) item { Section("Month by month") { Bars(report.monthMs, MONTHS, null, {}) } }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) { content() }
    }
}

private fun hourLabel(h: Int): String = when {
    h == 0 -> "12am"
    h < 12 -> "${h}am"
    h == 12 -> "12pm"
    else -> "${h - 12}pm"
}

/** Listening by hour. Tap a bar to see the artist you play most then. */
@Composable
private fun HourCard(report: StatsReport) {
    var picked by remember { mutableIntStateOf(report.hourMs.indices.maxByOrNull { report.hourMs[it] } ?: 0) }
    Card {
        Text("When you listen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Tap an hour to see what you play then.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        Bars(report.hourMs, List(24) { if (it % 6 == 0) hourLabel(it) else "" }, picked, { picked = it })
        Spacer(Modifier.height(12.dp))
        val top = report.topArtistByHour.getOrNull(picked)
        Text(
            if (top == null) "${hourLabel(picked)}: nothing yet" else "${hourLabel(picked)}: ${top.name} (${formatListening(report.hourMs[picked])} in total)",
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DayPartsCard(report: StatsReport) {
    val total = report.dayParts.sumOf { it.ms }.coerceAtLeast(1L)
    Card {
        report.dayParts.forEachIndexed { i, p ->
            if (i > 0) Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${p.part.label}  ·  ${p.part.hours}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val detail = listOfNotNull(p.topGenres.takeIf { it.isNotEmpty() }?.joinToString(", "), p.topArtist).joinToString("  ·  ")
                    if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text("${(p.ms * 100 / total)}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun Highlights(report: StatsReport) {
    Card {
        val lines = listOfNotNull(
            report.peakPart?.let { "You listen most in the ${it.label.lowercase()}" },
            "${report.activeDays} days with music, longest streak ${report.longestStreakDays} days",
            report.busiestDay?.let { "Busiest day: $it (${formatListening(report.busiestDayMs)})" },
            "${report.distinctArtists} artists and ${report.distinctTracks} different songs",
        )
        lines.forEachIndexed { i, l ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            Text(l, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RankedList(items: List<Ranked>, unit: String, showSub: Boolean = false, byCount: Boolean = false) {
    val max = items.maxOfOrNull { it.ms }?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, r ->
            RankedCategoryRow(
                RankedCategoryItem(
                    rank = i + 1, title = r.name,
                    subtitle = listOfNotNull(r.sub.takeIf { showSub && it.isNotBlank() }, if (byCount) null else "${r.plays} $unit").joinToString("  ·  "),
                    durationLabel = if (byCount) "${r.ms} $unit" else formatListening(r.ms),
                    progress = (r.ms.toFloat() / max).coerceIn(0.03f, 1f),
                ),
            )
        }
    }
}

/** A small column chart. Pass [selected] and [onSelect] to make the bars tappable. */
@Composable
private fun Bars(values: List<Long>, labels: List<String>, selected: Int?, onSelect: (Int) -> Unit) {
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val top = values.indices.maxByOrNull { values[it] }
    Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            val on = if (selected != null) i == selected else i == top
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable(enabled = selected != null) { onSelect(i) },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight((v.toFloat() / max).coerceAtLeast(0.03f))
                        .background(
                            if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                        ),
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        labels.forEach {
            Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
