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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        PlacesCard()
        DriftCard()
        TogetherCard()
        PredictCard()
        ScenesCard()
        DiscoverCard()
        MoodCard()
        MapCard()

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

/** Where you listen: a coarse place per cluster of plays, nameable, with the weather there. Everything stays on the phone. */
@Composable
private fun PlacesCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var on by remember { mutableStateOf(com.lastwave.app.data.taste.JwContext.placesOn(context)) }
    var weather by remember { mutableStateOf(com.lastwave.app.data.taste.JwContext.weatherOn(context)) }
    var version by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf<com.lastwave.app.data.taste.JwPlaces.Place?>(null) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        on = ok; com.lastwave.app.data.taste.JwContext.setPlaces(context, ok)
    }
    val places = remember(version, on) { com.lastwave.app.data.taste.JwPlaces.all(context).filter { it.visits >= 2 }.sortedByDescending { it.visits } }
    InfoCard(
        "Where you listen",
        if (!on) "Off" else if (places.isEmpty()) "On, no places yet" else places.joinToString(", ") { (it.label.ifBlank { "Unnamed" }) + " " + it.visits },
        header = {
            Switch(checked = on, onCheckedChange = { want ->
                if (!want) { on = false; com.lastwave.app.data.taste.JwContext.setPlaces(context, false) }
                else if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    on = true; com.lastwave.app.data.taste.JwContext.setPlaces(context, true)
                } else ask.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            })
        },
    ) {
        Body("Remembers roughly where each play happened (about 100 m, from the phone's coarse location) and groups them into places. Name the ones you visit often, like Home or Work, so suggestions can fit each place.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Also note the weather there", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = weather, onCheckedChange = { weather = it; com.lastwave.app.data.taste.JwContext.setWeather(context, it) })
        }
        if (on && places.isEmpty()) Muted("Nothing yet. Places appear after a couple of plays in the same spot.")
        places.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.label.ifBlank { "Unnamed place" }, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Muted("${p.visits} plays")
                }
                TextButton(onClick = { naming = p }) { Text(if (p.label.isBlank()) "Name" else "Rename") }
            }
        }
    }
    naming?.let { p ->
        var text by remember(p.id) { mutableStateOf(p.label) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text("Name this place") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Home", "Work", "Uni").forEach { s -> androidx.compose.material3.AssistChip(onClick = { text = s }, label = { Text(s) }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { com.lastwave.app.data.taste.JwPlaces.rename(context, p.id, text); naming = null; version++ }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancel") } },
        )
    }
}

/** Whether the DJ may wander from one mood into a neighbouring one during a session. */
@Composable
private fun DriftCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var on by remember { mutableStateOf(com.lastwave.app.data.dj.DjDrift.enabled(context)) }
    InfoCard(
        "DJ moods can drift",
        if (on) "On" else "Off",
        header = { Switch(checked = on, onCheckedChange = { on = it; com.lastwave.app.data.dj.DjDrift.setEnabled(context, it) }) },
    ) {
        Body("In a mood session the DJ may, after a few songs, move into a nearby mood (happy into energetic or chill, now and then a contrast) and tells you when it does. It learns which moves you listen through and picks those more, and moves sooner when you start skipping.")
    }
}

/** What goes together in your listening: for your top artists, who they sit alongside and who usually follows them. */
@Composable
private fun TogetherCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val rows by produceState<List<Triple<String, List<String>, List<String>>>?>(null) {
        value = withContext(kotlinx.coroutines.Dispatchers.Default) {
            val g = com.lastwave.app.data.taste.listeningGraph(context)
            if (!runCatching { g.ensure() }.getOrDefault(false)) emptyList()
            else g.topArtists(8).map { a -> Triple(a, g.similar(a, 4).map { it.first }, g.after(a, 3).map { it.first }) }
        }
    }
    InfoCard(
        "What goes together",
        when { rows == null -> "Working it out…"; rows!!.isEmpty() -> "Needs more listening history"; else -> "Found in your own listening, not from tags" },
    ) {
        Body("Artists you play close together in a session are linked, and the order is remembered. The DJ uses this when you ask for an artist or a song and more like it, and it will feed the recommendations later.")
        rows?.forEach { (a, similar, after) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(a, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                if (similar.isNotEmpty()) Muted("Goes with: " + similar.joinToString(", "))
                if (after.isNotEmpty()) Muted("Often next: " + after.joinToString(", "))
            }
        }
    }
}

/** How well it predicts what you play (tested on your own history, never on songs it already learned from) and what it expects next. */
@Composable
private fun PredictCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ranker = remember { com.lastwave.app.data.taste.ranker(context) }
    var ready by remember { mutableStateOf<Boolean?>(null) }
    val picks by produceState<List<com.lastwave.app.data.taste.Ranker.Pick>>(emptyList(), ready) { value = if (ready == true) ranker.now(8) else emptyList() }
    androidx.compose.runtime.LaunchedEffect(Unit) { ready = withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { ranker.refresh() }.getOrDefault(false) } }
    val r = ranker.report
    fun pct(x: Double) = "${Math.round(x * 100)}%"
    InfoCard(
        "How well it predicts you",
        when {
            ready == null -> "Testing on your history…"
            ready == false || r == null -> "Needs about 200 plays of history"
            else -> "Right song in its top 5: ${pct(r.model.hit5)} (guessing: ${pct(r.random.hit5)})"
        },
    ) {
        if (r != null && ready == true) {
            Body(
                "For each of your last ${r.tested} replays of songs you'd played before, it was shown the real song hidden among ${r.candidates - 1} others from your library and asked to rank them, knowing only what happened before that moment. Then it learned from the answer.",
            )
            Row(Modifier.fillMaxWidth()) {
                listOf("", "Top 1", "Top 5", "Top 10").forEach { Text(it, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall) }
            }
            listOf("This engine" to r.model, "Just most played" to r.popular, "Just most recent" to r.recent, "Guessing" to r.random).forEach { (name, m) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(pct(m.hit1), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(pct(m.hit5), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(pct(m.hit10), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                }
            }
            r.lately?.let { Muted("Lately (last 300 plays): top 1 ${pct(it.hit1)}, top 5 ${pct(it.hit5)}, top 10 ${pct(it.hit10)}") }
            Muted("${pct(r.newShare)} of your plays are songs you hadn't played before, which nothing can predict from history; those aren't counted above.")
            if (picks.isNotEmpty()) {
                Text("Expected right now", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                picks.forEach { Muted("${it.title} · ${it.artist} (${it.why})") }
            }
            var keep by remember { mutableStateOf(com.lastwave.app.data.taste.JwPredict.enabled(context)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Keep songs it expects me to want on the phone (Wi-Fi only, up to 60, in the \"Predicted for you\" download)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = keep, onCheckedChange = { keep = it; com.lastwave.app.data.taste.JwPredict.setEnabled(context, it) })
            }
            Muted("It already orders shuffle and the DJ's picks with this model once it has learned from your history.")
        }
    }
}

/** The mood check-in: the Home bar, an optional notification, and how well it guesses so far. */
@Composable
private fun MoodCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val J = com.lastwave.app.data.taste.JwMood
    var bar by remember { mutableStateOf(J.barOn(context)) }
    var prompt by remember { mutableStateOf(J.promptOn(context)) }
    var every by remember { mutableIntStateOf(J.everyMin(context)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        prompt = ok; J.setPrompt(context, ok)
    }
    val info by produceState(Triple(0, null as com.lastwave.app.data.taste.JwMood.Eval?, emptyMap<String, List<String>>())) {
        value = withContext(kotlinx.coroutines.Dispatchers.Default) { Triple(J.all(context).size, J.eval(context), J.artistsByMood(context)) }
    }
    fun pct(x: Double) = "${Math.round(x * 100)}%"
    InfoCard(
        "Mood check-ins",
        "${info.first} taps" + (info.second?.let { " · guessed right ${pct(it.hit)} (always your usual: ${pct(it.baseline)})" } ?: ""),
    ) {
        Body("Tap how you feel on the Home bar and it remembers the time, headphones, place and what you were playing, then learns what each mood looks like. After about 12 taps it starts guessing, and it checks each guess against your next real tap.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show the bar on Home", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = bar, onCheckedChange = { bar = it; J.setBar(context, it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Also ask while I listen (notification with one-tap buttons)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = prompt, onCheckedChange = { want ->
                if (!want) { prompt = false; J.setPrompt(context, false) }
                else if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else { prompt = true; J.setPrompt(context, true) }
            })
        }
        if (prompt) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(60 to "1 h", 120 to "2 h", 240 to "4 h", 480 to "8 h").forEach { (m, l) ->
                androidx.compose.material3.AssistChip(onClick = { every = m; J.setEvery(context, m) }, label = { Text(if (every == m) "✓ $l" else l) })
            }
        }
        if (prompt) Muted("At most one question per interval, only after a song starts.")
        info.third.forEach { (id, names) -> J.mood(id)?.let { Muted("${it.emoji} ${it.label}: you tend to play ${names.joinToString(", ")}") } }
    }
}

/** Which map the listening map uses; add a Mapbox or MapTiler key to use theirs instead of OpenStreetMap. */
@Composable
private fun MapCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val S = com.lastwave.app.ui.map.MapSettings
    var provider by remember { mutableStateOf(S.provider(context)) }
    var key by remember { mutableStateOf(S.key(context)) }
    InfoCard("Listening map", "Uses " + if (key.isBlank() || provider == "osm") "OpenStreetMap" else if (provider == "mapbox") "Mapbox" else "MapTiler") {
        Body("The map on the Home bar shows your plays as cover art; tap a cluster for its songs. It uses OpenStreetMap with no setup. For a different look, pick Mapbox or MapTiler and paste your own free key.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("osm" to "OpenStreetMap", "mapbox" to "Mapbox", "maptiler" to "MapTiler").forEach { (id, l) ->
                androidx.compose.material3.AssistChip(onClick = { provider = id; S.set(context, id, key) }, label = { Text(if (provider == id) "✓ $l" else l) })
            }
        }
        if (provider != "osm") {
            androidx.compose.material3.OutlinedTextField(value = key, onValueChange = { key = it }, singleLine = true, label = { Text("API key") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { S.set(context, provider, key) }) { Text("Save key") }
        }
    }
}

/** New songs to try: by artists next to your favourites, never played, plus how often you keep what you try. */
@Composable
private fun DiscoverCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val disc = remember { com.lastwave.app.data.taste.discovery(context) }
    val rep by produceState<com.lastwave.app.data.taste.Discovery.Report?>(null) { value = withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { disc.report() }.getOrNull() } }
    var list by remember { mutableStateOf<List<com.lastwave.app.data.taste.Discovery.Suggestion>?>(null) }
    var busy by remember { mutableStateOf(false) }
    InfoCard(
        "Try something new",
        rep?.takeIf { it.tried >= 5 }?.let { "You kept ${Math.round(it.kept * 100.0 / it.tried)}% of ${it.tried} new songs lately" } ?: "Songs by artists next to your favourites",
    ) {
        Body("Songs on your server that you've never played, by artists that sit close to your favourites in your own listening. The DJ's \"new to you\" picks now check your whole play history too, and a song can come back later the same day, but not within 6 hours, and one you skipped stays away for 4 days.")
        TextButton(enabled = !busy, onClick = {
            busy = true
            scope.launch { list = runCatching { disc.suggest(10) }.getOrDefault(emptyList()); busy = false }
        }) { Text(if (busy) "Looking…" else if (list == null) "Find new songs" else "Find more") }
        list?.let { l ->
            if (l.isEmpty()) Muted("Nothing yet. This needs some history and the server to be reachable.")
            else {
                TextButton(onClick = { player.playQueue(l.map { it.track }, 0, "New for you") }) { Text("Play all") }
                l.forEachIndexed { i, sg ->
                    Row(Modifier.fillMaxWidth().clickable { player.playQueue(l.map { it.track }, i, "New for you") }, verticalAlignment = Alignment.CenterVertically) {
                        Muted("${sg.track.title} · ${sg.track.artist} (${sg.why})")
                    }
                }
            }
        }
    }
}

/** Radios and playlists for a moment: pick a scene (or "right now", from the time and what you're doing) and play it or save it. */
@Composable
private fun ScenesCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val dj = remember { com.lastwave.app.data.dj.DjController.get(context) }
    val S = com.lastwave.app.data.dj.Scenes
    val fit = remember { S.fit(context) }
    var chosen by remember { mutableStateOf<com.lastwave.app.data.dj.Scenes.Scene?>(null) }
    var busy by remember { mutableStateOf(false) }
    val mood = chosen?.mood ?: fit.mood
    val label = chosen?.label ?: "Right now"
    fun cap(m: String) = m.replaceFirstChar { it.uppercase() }
    InfoCard("Radios and playlists for a moment", "Right now fits ${fit.label}: ${fit.mood}") {
        Body("Pick a moment, or leave it on \"Right now\" to use the time and what you're doing. Radio keeps going and may drift to a fitting mood; a playlist is saved to your server.")
        listOf(listOf(null) + S.ALL.take(3), S.ALL.drop(3)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { sc ->
                    val on = chosen?.id == sc?.id
                    androidx.compose.material3.AssistChip(onClick = { chosen = sc }, label = { Text((if (on) "✓ " else "") + (sc?.label ?: "Right now")) })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = !busy, onClick = { dj.start(player, com.lastwave.app.data.dj.DjRequest.Mood(cap(mood))) }) { Text("Play radio") }
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val n = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val picked = ArrayList<com.lastwave.app.playback.PlayableTrack>()
                            repeat(4) {
                                if (picked.size < 30) picked += dj.engine.plan(com.lastwave.app.data.dj.DjRequest.Mood(cap(mood)), picked.toList(), emptySet(), 12, false).picks.map { it.track }.filter { t -> picked.none { it.internalTrackId == t.internalTrackId } }
                            }
                            val ids = picked.mapNotNull { it.internalTrackId }.distinct()
                            val repo = dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, com.lastwave.app.ui.common.JellyRepoEntry::class.java).repo()
                            val date = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date())
                            if (ids.isNotEmpty()) repo.createPlaylist("$label · $date", ids)
                            ids.size
                        }.getOrDefault(0)
                    }
                    android.widget.Toast.makeText(context, if (n > 0) "Saved \"$label\" with $n songs" else "Couldn't make one (server unreachable?)", android.widget.Toast.LENGTH_LONG).show()
                    busy = false
                }
            }) { Text(if (busy) "Making…" else "Save as playlist") }
        }
    }
}
