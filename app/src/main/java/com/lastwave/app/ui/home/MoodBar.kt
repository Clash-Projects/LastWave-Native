package com.lastwave.app.ui.home

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lastwave.app.data.taste.JwMood
import com.lastwave.app.ui.map.ListenMapDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The full-width training bar on Home: one tap logs how you feel, and it shows what it thinks. Hidden by a switch in Settings. */
@Composable
fun MoodBar(navigator: com.lastwave.app.ui.navigation.ArtistAlbumNavigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) version++ }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    var current by remember { mutableStateOf<JwMood.Check?>(null) }
    var guesses by remember { mutableStateOf<List<JwMood.Guess>>(emptyList()) }
    var checks by remember { mutableIntStateOf(0) }
    var showMap by remember { mutableStateOf(false) }
    val on = remember(version) { JwMood.barOn(context) }
    LaunchedEffect(version) {
        if (!on) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val all = JwMood.all(context)
            checks = all.size
            current = all.lastOrNull()?.takeIf { System.currentTimeMillis() - it.ts < 3 * 3_600_000L }
            guesses = runCatching { JwMood.guess(context) }.getOrDefault(emptyList())
        }
    }
    if (showMap) ListenMapDialog(
        onDismiss = { showMap = false },
        onOpenArtist = { showMap = false; navigator.openArtist(it) },
        onOpenAlbum = { t, a -> showMap = false; navigator.openAlbum(t, a) },
    )
    if (!on) return

    val cur = current?.let { JwMood.mood(it.mood) }
    val top = guesses.firstOrNull()
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val mins = current?.let { (System.currentTimeMillis() - it.ts) / 60_000L }
                    Text(
                        if (cur != null) "Feeling ${cur.label.lowercase()} ${cur.emoji}" + (mins?.let { if (it < 1) " · just now" else if (it < 60) " · ${it}m ago" else " · ${it / 60}h ago" } ?: "") else "How are you feeling?",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        when {
                            top != null && cur == null -> "I'd guess ${top.mood.label.lowercase()} (${Math.round(top.p * 100)}%). Tap to teach me"
                            top != null -> "Guess was ${top.mood.label.lowercase()} (${Math.round(top.p * 100)}%)"
                            checks < 12 -> "$checks of 12 taps until it starts guessing"
                            else -> "Tap whenever it changes"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (current != null && System.currentTimeMillis() - current!!.ts < 120_000L) TextButton(onClick = {
                    scope.launch(Dispatchers.IO) { JwMood.undoLast(context); version++ }
                }) { Text("Undo") }
                TextButton(onClick = { showMap = true }) { Text("Map") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                JwMood.MOODS.forEach { m ->
                    val selected = cur?.id == m.id
                    val guessed = cur == null && top?.mood?.id == m.id
                    Surface(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                            current = JwMood.Check(System.currentTimeMillis(), m.id, null, null)
                            scope.launch(Dispatchers.IO) { JwMood.log(context, m.id); version++ }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = when { selected -> MaterialTheme.colorScheme.primaryContainer; guessed -> MaterialTheme.colorScheme.secondaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerHighest },
                    ) {
                        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(m.emoji, fontSize = 20.sp)
                            Text(m.label, fontSize = 10.sp, maxLines = 1, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
