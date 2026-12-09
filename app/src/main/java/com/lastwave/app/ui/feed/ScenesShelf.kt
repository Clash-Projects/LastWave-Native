package com.lastwave.app.ui.feed

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.data.dj.Scenes
import com.lastwave.app.ui.common.MoodStyle
import com.lastwave.app.ui.player.LocalMusicPlayer
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun cap(m: String) = m.replaceFirstChar { it.uppercase() }

private val Ink = Color(0xFF14121C)

/** Builds about 30 songs for the mood with the DJ and saves them as a server playlist. Returns how many went in. */
private suspend fun saveScenePlaylist(context: Context, dj: DjController, label: String, mood: String): Int = withContext(Dispatchers.IO) {
    runCatching {
        val picked = ArrayList<com.lastwave.app.playback.PlayableTrack>()
        repeat(4) {
            if (picked.size < 30) picked += dj.engine.plan(DjRequest.Mood(cap(mood)), picked.toList(), emptySet(), 12, false).picks.map { it.track }
                .filter { t -> picked.none { it.internalTrackId == t.internalTrackId } }
        }
        val ids = picked.mapNotNull { it.internalTrackId }.distinct()
        val repo = EntryPointAccessors.fromApplication(context.applicationContext, com.lastwave.app.ui.common.JellyRepoEntry::class.java).repo()
        val date = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date())
        if (ids.isNotEmpty()) repo.createPlaylist("$label · $date", ids)
        ids.size
    }.getOrDefault(0)
}

/** Each scene's own colours and emoji. "Right now" borrows the look of whichever mood fits the moment. */
private class SceneLook(val emoji: String, val a: Color, val b: Color)

private fun lookOf(sc: Scenes.Scene): SceneLook = when (sc.id) {
    "morning-walk" -> SceneLook("🌅", Color(0xFFFFB347), Color(0xFFFF5E87))
    "commute" -> SceneLook("🚌", Color(0xFF36D1DC), Color(0xFF5B86E5))
    "workout" -> SceneLook("💪", Color(0xFFFF512F), Color(0xFFDD2476))
    "focus" -> SceneLook("🎯", Color(0xFF4F6BFF), Color(0xFF1B2A6B))
    "evening-chill" -> SceneLook("🌇", Color(0xFFFF9966), Color(0xFF7B2FF7))
    "late-drive" -> SceneLook("🌃", Color(0xFF232B6B), Color(0xFFB620E0))
    "wind-down" -> SceneLook("🌙", Color(0xFF6A4FD8), Color(0xFF14123A))
    else -> MoodStyle.of(sc.mood).let { SceneLook(it.emoji, it.a, it.b) }
}

/** Feed shelf: situational radios (morning walk, late-night drive...) and playlist makers. The first card follows the time and your activity. */
@Composable
fun ScenesShelf() {
    val context = LocalContext.current
    val player = LocalMusicPlayer.current
    val scope = rememberCoroutineScope()
    val dj = remember { DjController.get(context) }
    val fit = remember { Scenes.fit(context) }
    var busy by remember { mutableStateOf<String?>(null) }
    val all = remember(fit.mood) { listOf(Scenes.Scene("now", "Right now", fit.mood)) + Scenes.ALL }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Radios for a moment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Tap a card for a radio. The + saves it as a playlist.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(all, key = { it.id }) { sc ->
                val now = sc.id == "now"
                SceneCard(
                    look = lookOf(sc), title = sc.label,
                    subtitle = if (now) cap(fit.label) else cap(sc.mood),
                    now = now, busy = busy == sc.id, busyElsewhere = busy != null,
                    onRadio = { dj.start(player, DjRequest.Mood(cap(sc.mood))) },
                    onPlaylist = {
                        busy = sc.id
                        scope.launch {
                            val n = saveScenePlaylist(context, dj, sc.label, sc.mood)
                            android.widget.Toast.makeText(context, if (n > 0) "Saved \"${sc.label}\" with $n songs" else "Couldn't make one (server unreachable?)", android.widget.Toast.LENGTH_LONG).show()
                            busy = null
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SceneCard(
    look: SceneLook, title: String, subtitle: String, now: Boolean, busy: Boolean, busyElsewhere: Boolean,
    onRadio: () -> Unit, onPlaylist: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.width(if (now) 208.dp else 166.dp).height(198.dp).clip(shape)
            .background(Brush.linearGradient(listOf(look.a, look.b), Offset.Zero, Offset.Infinite))
            .clickable(onClick = onRadio),
    ) {
        // Soft circles and a dark corner give the flat gradient some depth.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawCircle(Color.White.copy(alpha = 0.16f), w * 0.55f, Offset(w * 0.98f, h * 0.02f))
            drawCircle(Color.White.copy(alpha = 0.10f), w * 0.82f, Offset(w * 0.98f, h * 0.02f))
            drawCircle(Color.Black.copy(alpha = 0.14f), w * 0.6f, Offset(w * 0.0f, h * 1.05f))
        }
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Text(look.emoji, fontSize = 26.sp)
                }
                if (now) LiveBadge()
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(CircleShape).background(Color.White).clickable(onClick = onRadio).padding(start = 8.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Ink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Radio", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Ink)
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.24f)).clickable(enabled = !busyElsewhere, onClick = onPlaylist),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else Icon(Icons.Filled.PlaylistAdd, "Save as a playlist", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/** A small "NOW" tag with a pulsing dot, on the card that follows the moment. */
@Composable
private fun LiveBadge() {
    val pulse = rememberInfiniteTransition(label = "live")
    val a by pulse.animateFloat(0.3f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot")
    Row(
        Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.24f)).padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White.copy(alpha = a)))
        Spacer(Modifier.width(5.dp))
        Text("NOW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color.White)
    }
}
