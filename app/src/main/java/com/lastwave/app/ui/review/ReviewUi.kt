package com.lastwave.app.ui.review

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.review.JwReview
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.JellyRepoEntry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the review host should show: the flag dialog for a song, or the whole list. */
sealed interface ReviewRequest {
    class Flag(val track: PlayableTrack) : ReviewRequest
    object ListAll : ReviewRequest
}

object JwReviewUi {
    val request = MutableStateFlow<ReviewRequest?>(null)
    fun flag(track: PlayableTrack) { request.value = ReviewRequest.Flag(track) }
    fun openList() { request.value = ReviewRequest.ListAll }
}

/** Hosted once in the player host so any menu or screen can open it. */
@Composable
fun JwReviewHost(player: MusicPlayer) {
    val context = LocalContext.current
    JwReview.ensure(context)
    val req by JwReviewUi.request.collectAsState()
    when (val r = req) {
        is ReviewRequest.Flag -> FlagDialog(r.track, onDone = { JwReviewUi.request.value = null })
        ReviewRequest.ListAll -> Dialog(
            onDismissRequest = { JwReviewUi.request.value = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { ReviewList(player) } }
        null -> {}
    }
}

@Composable
private fun FlagDialog(track: PlayableTrack, onDone: () -> Unit) {
    val old = remember(track) { JwReview.find(track) }
    var flags by remember(track) { mutableStateOf(old?.flags ?: emptySet()) }
    var note by remember(track) { mutableStateOf(old?.note.orEmpty()) }
    val count by JwReview.items.collectAsState()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Flag for review") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${track.title} · ${track.artist}", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                JwReview.FLAGS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (id, label) ->
                            val on = id in flags
                            AssistChip(onClick = { flags = if (on) flags - id else flags + id }, label = { Text((if (on) "✓ " else "") + label) })
                        }
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3)
                TextButton(onClick = { JwReviewUi.openList() }) { Text("Open review list (${count.size})") }
            }
        },
        confirmButton = {
            TextButton(onClick = { JwReview.flag(track, flags.ifEmpty { setOf(JwReview.OTHER) }, note); onDone() }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (old != null) TextButton(onClick = { JwReview.remove(old.key); onDone() }) { Text("Unflag") }
                TextButton(onClick = onDone) { Text("Cancel") }
            }
        },
    )
}

private suspend fun resolve(context: Context, i: JwReview.Item): PlayableTrack? = withContext(Dispatchers.IO) {
    val repo = runCatching { EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo() }.getOrNull()
    if (repo != null && i.itemId != null) runCatching { repo.tracksByIds(listOf(i.itemId)).firstOrNull() }.getOrNull()?.let { return@withContext it }
    if (i.videoId != null) return@withContext PlayableTrack(title = i.title, artist = i.artist, album = i.album, artworkUrl = i.art, videoId = i.videoId)
    runCatching { repo?.searchSongs("${i.title} ${i.artist}", 5)?.firstOrNull() }.getOrNull()
}

@Composable
private fun ReviewList(player: MusicPlayer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by JwReview.items.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    val shown = all.filter { filter == null || filter in it.flags }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("To review (${all.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            TextButton(enabled = all.isNotEmpty(), onClick = {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("review", JwReview.asText(shown)))
                Toast.makeText(context, "Copied ${shown.size} songs", Toast.LENGTH_SHORT).show()
            }) { Text("Copy") }
            TextButton(onClick = { JwReviewUi.request.value = null }) { Text("Close") }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { filter = null }, label = { Text((if (filter == null) "✓ " else "") + "All") })
            JwReview.FLAGS.take(3).forEach { (id, label) -> AssistChip(onClick = { filter = if (filter == id) null else id }, label = { Text((if (filter == id) "✓ " else "") + label.substringBefore(' ')) }) }
        }
        if (shown.isEmpty()) Text("Nothing here. Flag songs from their menu or the flag on Now Playing.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(shown, key = { it.key }) { i ->
                Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            AsyncImage(model = i.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(i.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(i.artist + (i.album?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text(i.flags.joinToString(" · ") { f -> JwReview.FLAGS.firstOrNull { it.first == f }?.second ?: f } + (if (i.note.isNotBlank()) "\n" + i.note else ""),
                            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { scope.launch { resolve(context, i)?.let { player.play(it, sourceLabel = "Review") } ?: Toast.makeText(context, "Couldn't find it right now", Toast.LENGTH_SHORT).show() } }) { Text("Play") }
                            TextButton(onClick = { scope.launch { resolve(context, i)?.let { JwReviewUi.flag(it) } } }) { Text("Edit") }
                            TextButton(onClick = { JwReview.remove(i.key) }) { Text("Done") }
                        }
                    }
                }
            }
        }
    }
}
