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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.taste.Detail
import com.lastwave.app.ui.common.ArtistImage
import com.lastwave.app.data.taste.Ranked
import com.lastwave.app.data.taste.StatsReport
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.shell.FloatingNavDefaults

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WEEKDAYS_LONG = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val MONTHS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
private val MONTHS_LONG = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** Taste-engine stats: what you play, when, and what you skip. Everything tappable opens the songs and artists behind it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(onBack: () -> Unit, viewModel: InsightsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val report = state.report
    val vm = viewModel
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
                        StatsFilterChip(state.ranges[i].label, state.selected == i, { vm.select(i) })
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
                        SummaryStatCard("Listening", formatListening(report.totalMs), Modifier.weight(1f).tap { vm.open("Time listened", vm.listening()) },
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        SummaryStatCard("Plays", report.plays.toString(), Modifier.weight(1f).tap { vm.open("Everything you played", vm.everything()) },
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryStatCard("Skip rate", "${report.skipRate}%", Modifier.weight(1f).tap { vm.open("What you skipped", vm.skipped()) })
                        SummaryStatCard("New artists", report.newArtists.toString(), Modifier.weight(1f).tap { vm.open("New artists", vm.newArtists(report.newArtistNames)) })
                    }
                }
            }
            item { HourCard(report) { h -> vm.open(hourLabel(h), vm.hour(h)) } }
            item {
                Section("Day and night") {
                    DayPartsCard(report) { p -> vm.open("${p.label}, ${p.hours}", vm.dayPart(p)) }
                }
            }
            item {
                Section("Days of the week") {
                    Bars(report.weekdayMs, WEEKDAYS, null) { vm.open(WEEKDAYS_LONG[it], vm.weekday(it)) }
                }
            }
            if (report.topGenres.isNotEmpty()) item { TopSection("Top genres", report.topGenres, "plays") { vm.open(it.name, vm.genre(it.key.ifBlank { it.name })) } }
            if (report.topArtists.isNotEmpty()) item { TopSection("Top artists", report.topArtists, "plays", artists = true) { vm.open(it.name, vm.artist(it.name)) } }
            if (report.topTracks.isNotEmpty()) item { TopSection("Top songs", report.topTracks, "plays") { vm.open(it.name, vm.song(it.key)) } }
            if (report.topAlbums.isNotEmpty()) item { TopSection("Top albums", report.topAlbums, "plays") { vm.open(it.name, vm.album(it.key)) } }
            if (report.mostSkipped.isNotEmpty()) item {
                Section("Skipped the most") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        report.mostSkipped.forEachIndexed { i, r ->
                            InsightRow(
                                i + 1, r, "", "${r.plays} skips", (r.plays.toFloat() / report.mostSkipped.first().plays).coerceIn(0.05f, 1f), true,
                                Modifier.tap { vm.open("Skipped: ${r.name}", vm.artistSkips(r.name)) },
                            )
                        }
                    }
                }
            }
            item {
                Section("Highlights") {
                    Highlights(report, onBusiest = { d -> vm.open(d, vm.date(d)) }, onAll = { vm.open("Everything you played", vm.everything()) })
                }
            }
            if (report.monthMs.count { it > 0 } > 1) item {
                Section("Month by month") { Bars(report.monthMs, MONTHS, null) { vm.open(MONTHS_LONG[it], vm.month(it)) } }
            }
            state.trackedSince?.let { since ->
                item {
                    Text(
                        "Times of day, genres and skips are logged from $since. Earlier plays only appear in All Time totals and top lists.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    state.detail?.let { DetailSheet(it, onDismiss = vm::closeDetail) }
}

private fun Modifier.tap(onClick: () -> Unit): Modifier = this.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)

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

/** Listening by hour. Tap a bar for the songs and artists from then. */
@Composable
private fun HourCard(report: StatsReport, onOpen: (Int) -> Unit) {
    var picked by remember { mutableIntStateOf(report.hourMs.indices.maxByOrNull { report.hourMs[it] } ?: 0) }
    Card {
        Text("When you listen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Tap an hour to see what you play then.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        Bars(report.hourMs, List(24) { if (it % 6 == 0) hourLabel(it) else "" }, picked) { picked = it; onOpen(it) }
        Spacer(Modifier.height(12.dp))
        val top = report.topArtistByHour.getOrNull(picked)
        Text(
            if (top == null) "${hourLabel(picked)}: nothing yet" else "${hourLabel(picked)}: ${top.name} (${formatListening(report.hourMs[picked])} in total)",
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DayPartsCard(report: StatsReport, onOpen: (com.lastwave.app.data.taste.DayPart) -> Unit) {
    val total = report.dayParts.sumOf { it.ms }.coerceAtLeast(1L)
    Card {
        report.dayParts.forEachIndexed { i, p ->
            if (i > 0) Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(p.part) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
private fun Highlights(report: StatsReport, onBusiest: (String) -> Unit, onAll: () -> Unit) {
    Card {
        report.peakPart?.let { Text("You listen most in the ${it.label.lowercase()}", style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(8.dp))
        Text("${report.activeDays} days with music, longest streak ${report.longestStreakDays} days", style = MaterialTheme.typography.bodyMedium)
        report.busiestDay?.let { d ->
            Spacer(Modifier.height(8.dp))
            Text(
                "Busiest day: $d (${formatListening(report.busiestDayMs)})",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { onBusiest(d) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${report.distinctArtists} artists and ${report.distinctTracks} different songs",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { onAll() },
        )
    }
}

/** Top 3 as a podium with covers, then a "See more" for the rest. */
@Composable
private fun TopSection(title: String, items: List<Ranked>, unit: String, artists: Boolean = false, onTap: (Ranked) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Section(title) {
        Podium(items.take(3), unit, artists, onTap)
        if (items.size > 3) {
            if (expanded) {
                val max = items.first().ms.coerceAtLeast(1L)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.drop(3).forEachIndexed { i, r ->
                        InsightRow(
                            i + 4, r, listOfNotNull(r.sub.takeIf { it.isNotBlank() }, "${r.plays} $unit").joinToString("  ·  "), formatListening(r.ms),
                            (r.ms.toFloat() / max).coerceIn(0.03f, 1f), artists, Modifier.tap { onTap(r) },
                        )
                    }
                }
            }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "Show less" else "See more")
            }
        }
    }
}

/** #1 centred and big, #2 and #3 either side, a little smaller and tucked behind it. */
@Composable
private fun Podium(items: List<Ranked>, unit: String, artists: Boolean, onTap: (Ranked) -> Unit) {
    Box(Modifier.fillMaxWidth().height(206.dp), contentAlignment = Alignment.TopCenter) {
        items.getOrNull(1)?.let { PodiumItem(it, 2, 96.dp, Modifier.offset(x = (-104).dp, y = 34.dp).alpha(0.92f).scale(0.96f), unit, artists, onTap) }
        items.getOrNull(2)?.let { PodiumItem(it, 3, 96.dp, Modifier.offset(x = 104.dp, y = 34.dp).alpha(0.92f).scale(0.96f), unit, artists, onTap) }
        items.getOrNull(0)?.let { PodiumItem(it, 1, 136.dp, Modifier, unit, artists, onTap) }
    }
}

@Composable
private fun PodiumItem(item: Ranked, rank: Int, size: Dp, modifier: Modifier, unit: String, artists: Boolean, onTap: (Ranked) -> Unit) {
    Column(
        modifier.width(size + 8.dp).clip(RoundedCornerShape(16.dp)).clickable { onTap(item) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Cover(item.art, size, item.name.takeIf { artists })
            Surface(
                shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            ) {
                Text(
                    "$rank", Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(
            "${formatListening(item.ms)} · ${item.plays} $unit", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Cover(url: String?, size: Dp, artistName: String? = null) {
    if (artistName != null) { ArtistImage(artistName, Modifier.size(size), RoundedCornerShape(18.dp), fallbackUrl = url); return }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The songs and artists behind a number you tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailSheet(detail: Detail, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(detail.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text(
                "${formatListening(detail.totalMs)} · ${detail.plays} plays",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            detail.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (detail.songs.isNotEmpty() && !detail.artistsOnly) {
                Text("Songs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val songs = if (detail.byTime) detail.songs.sortedByDescending { it.ms } else detail.songs
                val max = (if (detail.byTime) songs.first().ms else songs.maxOf { it.plays.toLong() }).coerceAtLeast(1L)
                songs.forEachIndexed { i, r ->
                    val v = if (detail.byTime) r.ms else r.plays.toLong()
                    InsightRow(i + 1, r, r.sub, if (detail.byTime) formatListening(r.ms) else "${r.plays}×", (v.toFloat() / max).coerceIn(0.03f, 1f), false)
                }
            }
            if (detail.artists.size > 1 || (detail.artistsOnly && detail.artists.isNotEmpty())) {
                Text("Artists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val artists = if (detail.byTime) detail.artists.sortedByDescending { it.ms } else detail.artists
                val max = (if (detail.byTime) artists.first().ms else artists.maxOf { it.plays.toLong() }).coerceAtLeast(1L)
                (if (detail.artistsOnly) artists else artists.take(15)).forEachIndexed { i, r ->
                    val v = if (detail.byTime) r.ms else r.plays.toLong()
                    InsightRow(
                        i + 1, r, if (detail.byTime) "${r.plays} plays" else formatListening(r.ms),
                        if (detail.byTime) formatListening(r.ms) else "${r.plays}×", (v.toFloat() / max).coerceIn(0.03f, 1f), true,
                    )
                }
            }
        }
    }
}

/** One ranked line: rank number, picture (artist photo for artists), name, detail, value and a bar. */
@Composable
private fun InsightRow(rank: Int, item: Ranked, sub: String, label: String, progress: Float, artist: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$rank", Modifier.width(28.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.width(8.dp))
        if (artist) ArtistImage(item.name, Modifier.size(48.dp), androidx.compose.foundation.shape.CircleShape, fallbackUrl = item.art)
        else Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (!item.art.isNullOrBlank()) AsyncImage(model = item.art, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
}

/** A small column chart. Pass [selected] to highlight a bar; every bar is tappable. */
@Composable
private fun Bars(values: List<Long>, labels: List<String>, selected: Int?, onSelect: (Int) -> Unit) {
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val top = values.indices.maxByOrNull { values[it] }
    Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            val on = if (selected != null) i == selected else i == top
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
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
            Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
        }
    }
}
