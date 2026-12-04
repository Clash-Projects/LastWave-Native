package com.lastwave.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.taste.LearnedItem
import com.lastwave.app.data.taste.TasteEngine

/** Opens under "What I've learned": what the app picked up about you, and why, with a way to forget any of it. */
@Composable
fun TasteLearnedPanel(taste: TasteEngine) {
    var refresh by remember { mutableIntStateOf(0) }
    val learned by produceState<com.lastwave.app.data.taste.Learned?>(null, refresh) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { taste.learned() }.getOrNull() }
    }
    val l = learned
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (l == null) {
                Text("Reading your history…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Text(
                "${l.plays} plays over ${l.days} day${if (l.days == 1) "" else "s"}" +
                    if (l.ready) "." else ". Still too little to be sure, so suggestions stay broad.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (l.thumbsUp + l.thumbsDown > 0) Text("DJ thumbs: ${l.thumbsUp} up, ${l.thumbsDown} down", style = MaterialTheme.typography.bodySmall)

            Group("What you play, by time of day") {
                l.dayParts.filter { it.plays > 0 }.forEach { d ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${d.part.label} (${d.part.hours}) · ${d.plays} plays", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        val g = d.genres.joinToString(", ") { it.name }
                        val a = d.artists.joinToString(", ") { it.name }
                        if (g.isNotBlank()) Text("Genres: $g", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (a.isNotBlank()) Text("Artists: $a", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            ActivityGroup(l.activities) { refresh++ }
            Items("Things you clearly like", l.loved, "Not enough plays yet", taste) { refresh++ }
            Items("Things it avoids", l.avoided, "Nothing skipped often enough yet", taste) { refresh++ }
            Items("Category skips", l.categorySkips, "None. Appears when you skip a whole DJ category", taste) { refresh++ }
            Items("Skipped, then came back", l.returned, "None yet. These count as the wrong moment, not a dislike", taste) { refresh++ }
            if (l.forgotten.isNotEmpty()) {
                Group("Forgotten (${l.forgotten.size})") {
                    Text(
                        "These no longer shape suggestions.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { taste.restoreForgotten(); refresh++ }) { Text("Restore all") }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Items(title: String, items: List<LearnedItem>, empty: String, taste: TasteEngine, onChanged: () -> Unit) {
    Group(title) {
        if (items.isEmpty()) {
            Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item.entity?.let { e -> TextButton(onClick = { taste.forget(e); onChanged() }) { Text("Forget") } }
            }
        }
    }
}

/** Switch for learning from what you're doing (driving, walking, running, sitting) and what was learned for each. */
@androidx.compose.runtime.Composable
private fun ActivityGroup(activities: List<com.lastwave.app.data.taste.ActivityLearned>, onChange: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var on by remember { androidx.compose.runtime.mutableStateOf(com.lastwave.app.data.taste.JwActivity.enabled(context) && com.lastwave.app.data.taste.JwActivity.granted(context)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        on = ok; com.lastwave.app.data.taste.JwActivity.setEnabled(context, ok); onChange()
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("What you play, by activity", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                Text(
                    "Notices if you're driving, cycling, walking, running or sitting still, using the phone's motion sensors (nothing leaves the phone), " +
                        "and remembers what you pick for each.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { want ->
                if (!want) { on = false; com.lastwave.app.data.taste.JwActivity.setEnabled(context, false); onChange() }
                else if (com.lastwave.app.data.taste.JwActivity.granted(context)) { on = true; com.lastwave.app.data.taste.JwActivity.setEnabled(context, true); onChange() }
                else ask.launch(com.lastwave.app.data.taste.JwActivity.PERMISSION)
            })
        }
        if (on) {
            val seen = activities.filter { it.plays > 0 }
            if (seen.isEmpty()) Text("Nothing yet. Plays are tagged from now on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            seen.forEach { d ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${d.label} · ${d.plays} plays", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    val g = d.genres.joinToString(", ") { it.name }; val a = d.artists.joinToString(", ") { it.name }
                    if (g.isNotBlank()) Text("Genres: $g", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (a.isNotBlank()) Text("Artists: $a", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
