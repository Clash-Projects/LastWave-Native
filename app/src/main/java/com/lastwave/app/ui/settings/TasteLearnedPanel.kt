package com.lastwave.app.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.taste.ActivityLearned
import com.lastwave.app.data.taste.Insights
import com.lastwave.app.data.taste.JwActivity
import com.lastwave.app.data.taste.Learned
import com.lastwave.app.data.taste.LearnedItem
import com.lastwave.app.data.taste.TasteEngine

/** "What I've learned": one card per topic, each opening to more detail, and again for each item inside it. */
@Composable
fun TasteLearnedPanel(taste: TasteEngine) {
    var refresh by remember { mutableIntStateOf(0) }
    val data by produceState<Pair<Learned, Insights>?>(null, refresh) {
        value = runCatching {
            val l = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { taste.learned() }
            l to Insights.load(taste)
        }.getOrNull()
    }
    val d = data
    if (d == null) {
        Text("Reading your history…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val (l, ins) = d
    val changed: () -> Unit = { refresh++ }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard(
            "Overview",
            "${l.plays} plays over ${l.days} day${if (l.days == 1) "" else "s"}" + if (l.ready) "" else " · still too little to be sure",
        ) {
            ins.overview().forEach { Body(it) }
            if (!l.ready) Muted("Suggestions stay broad until there are a few more plays.")
        }

        InfoCard("When you listen", ins.busiest()) {
            Muted("Plays by day of the week")
            Bars(ins.weekday.toList(), listOf("M", "T", "W", "T", "F", "S", "S"))
            Muted("Plays by hour of the day")
            Bars(ins.hours.toList(), (0..23).map { if (it % 6 == 0) "$it" else "" })
        }

        InfoCard("How you listen", "${Insights.pct(ins.rows.count { it.outcome == 2 }, ins.rows.size)}% of songs finished") {
            val sk = ins.skipTable()
            if (sk.isEmpty()) Muted("Needs a few more plays in each part of the day.") else sk.forEach { Body(it) }
            ins.lines(ins.rows, genres = false, artists = false, parts = false).drop(1).take(2).forEach { Muted(it) }
        }

        l.dayParts.forEach { dp ->
            val rows = ins.forPart(dp.part)
            InfoCard(
                "${dp.part.label} · ${dp.part.hours}",
                if (dp.plays == 0) "No plays yet" else "${dp.plays} plays" + (dp.genres.firstOrNull()?.let { " · mostly ${it.name}" } ?: ""),
            ) {
                ins.lines(rows).forEach { Body(it) }
                ItemList("Leans towards", (dp.genres + dp.artists), taste, ins, changed)
            }
        }

        ActivityCard(l.activities, ins, taste, changed)

        ItemCard("Things you clearly like", l.loved, "Not enough plays yet", taste, ins, changed)
        ItemCard("Things it avoids", l.avoided, "Nothing skipped often enough yet", taste, ins, changed)
        ItemCard("Category skips", l.categorySkips, "None. Appears when you skip a whole DJ category", taste, ins, changed)
        ItemCard("Skipped, then came back", l.returned, "None yet. These count as the wrong moment, not a dislike", taste, ins, changed)

        InfoCard("DJ thumbs", "${l.thumbsUp} up, ${l.thumbsDown} down") {
            Body("A thumb up pushes that artist or genre up, a thumb down pushes it away, for a while.")
            if (l.thumbsUp + l.thumbsDown == 0) Muted("No thumbs given yet.")
        }

        if (l.forgotten.isNotEmpty()) {
            InfoCard("Forgotten", "${l.forgotten.size} item${if (l.forgotten.size == 1) "" else "s"} ignored") {
                Body("These no longer shape suggestions. The play history itself is untouched.")
                l.forgotten.sorted().forEach { Muted(com.lastwave.app.data.taste.pretty(it) { g -> g }) }
                TextButton(onClick = { taste.restoreForgotten(); refresh++ }) { Text("Restore all") }
            }
        }
    }
}

// ---- building blocks ------------------------------------------------------------------------------------------

@Composable
private fun InfoCard(title: String, summary: String, header: (@Composable () -> Unit)? = null, detail: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().clip(shape).clickable { open = !open }) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(summary, style = MaterialTheme.typography.bodyMedium)
                }
                header?.invoke()
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open) detail()
        }
    }
}

@Composable private fun Body(t: String) = Text(t, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Muted(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Bars(values: List<Int>, labels: List<String>) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Column {
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            values.forEach { v ->
                Box(Modifier.weight(1f).fillMaxHeight(((v.toFloat() / max)).coerceAtLeast(0.04f)).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = if (v == 0) 0.2f else 1f)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false) }
        }
    }
}

/** A card listing things (artists, genres, songs) with Forget, each opening to its own numbers. */
@Composable
private fun ItemCard(title: String, items: List<LearnedItem>, empty: String, taste: TasteEngine, ins: Insights, onChanged: () -> Unit) {
    InfoCard(title, if (items.isEmpty()) empty else items.take(3).joinToString(", ") { it.name } + if (items.size > 3) " and ${items.size - 3} more" else "") {
        ItemList(null, items, taste, ins, onChanged)
    }
}

@Composable
private fun ItemList(heading: String?, items: List<LearnedItem>, taste: TasteEngine, ins: Insights, onChanged: () -> Unit) {
    if (items.isEmpty()) return
    if (heading != null) Text(heading, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    items.forEach { item -> ItemRow(item, taste, ins, onChanged) }
}

@Composable
private fun ItemRow(item: LearnedItem, taste: TasteEngine, ins: Insights, onChanged: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(item.detail)
            }
            item.entity?.let { e -> TextButton(onClick = { taste.forget(e); onChanged() }) { Text("Forget") } }
        }
        if (open) {
            val e = item.entity
            val lines = remember(e, item.name) {
                if (e != null) ins.lines(ins.forEntity(e), genres = e.startsWith("a:"), artists = e.startsWith("g:"))
                else ins.lines(ins.rows.filter { it.title == item.name })
            }
            lines.forEach { Muted(it) }
        }
    }
}

/** Switch for learning from what you're doing (driving, walking, running, sitting) and what was learned for each. */
@Composable
private fun ActivityCard(activities: List<ActivityLearned>, ins: Insights, taste: TasteEngine, onChange: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var on by remember { mutableStateOf(JwActivity.enabled(context) && JwActivity.granted(context)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        on = ok; JwActivity.setEnabled(context, ok); onChange()
    }
    val seen = activities.filter { it.plays > 0 }
    InfoCard(
        "What you do while listening",
        if (!on) "Off" else if (seen.isEmpty()) "On, nothing recorded yet" else seen.joinToString(", ") { "${it.label} ${it.plays}" },
        header = {
            Switch(checked = on, onCheckedChange = { want ->
                if (!want) { on = false; JwActivity.setEnabled(context, false); onChange() }
                else if (JwActivity.granted(context)) { on = true; JwActivity.setEnabled(context, true); onChange() }
                else ask.launch(JwActivity.PERMISSION)
            })
        },
    ) {
        Body(
            "Notices if you're driving, cycling, walking, running or sitting still, using the phone's motion sensors (nothing leaves the phone), " +
                "and remembers what you pick for each.",
        )
        if (on && seen.isEmpty()) Muted("Nothing yet. Plays are tagged from now on.")
        seen.forEach { a ->
            var open by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${a.label} · ${a.plays} plays", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                val g = a.genres.joinToString(", ") { it.name }
                val ar = a.artists.joinToString(", ") { it.name }
                if (g.isNotBlank()) Muted("Genres: $g")
                if (ar.isNotBlank()) Muted("Artists: $ar")
                if (open) ins.lines(ins.forActivity(a.id)).forEach { Muted(it) } else Muted("Tap for more")
            }
        }
    }
}
