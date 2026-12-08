package com.lastwave.app.ui.feed

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.data.dj.Scenes
import com.lastwave.app.ui.player.LocalMusicPlayer
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun cap(m: String) = m.replaceFirstChar { it.uppercase() }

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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Radios for a moment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Right now looks like ${fit.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all, key = { it.id }) { sc ->
                Surface(
                    Modifier.width(170.dp), shape = RoundedCornerShape(20.dp),
                    color = if (sc.id == "now") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 4.dp)) {
                        Text(sc.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(cap(sc.mood), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick = { dj.start(player, DjRequest.Mood(cap(sc.mood))) }) { Text("Radio") }
                            TextButton(enabled = busy == null, onClick = {
                                busy = sc.id
                                scope.launch {
                                    val n = saveScenePlaylist(context, dj, sc.label, sc.mood)
                                    android.widget.Toast.makeText(context, if (n > 0) "Saved \"${sc.label}\" with $n songs" else "Couldn't make one (server unreachable?)", android.widget.Toast.LENGTH_LONG).show()
                                    busy = null
                                }
                            }) { Text(if (busy == sc.id) "…" else "Playlist") }
                        }
                    }
                }
            }
        }
    }
}
