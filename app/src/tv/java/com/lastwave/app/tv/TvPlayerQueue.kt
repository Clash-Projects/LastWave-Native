package com.lastwave.app.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState

@Composable
internal fun TvPlayerQueue(state: MusicPlayerState, player: MusicPlayer) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var actionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    val controls = remember { FocusRequester() }
    val playing = remember { FocusRequester() }
    val list = rememberLazyListState(state.currentIndex.coerceAtLeast(0))
    val keys = remember(state.queue) {
        val occurrences = mutableMapOf<String, Int>()
        state.queue.map { track ->
            val identity = track.videoId ?: track.playbackUrl ?: "${track.artist}|${track.title}|${track.album}"
            val occurrence = occurrences.getOrDefault(identity, 0)
            occurrences[identity] = occurrence + 1
            "$identity#$occurrence"
        }
    }
    LaunchedEffect(restoreFocus) {
        if (restoreFocus) {
            controls.requestFocus()
            restoreFocus = false
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (state.currentIndex in state.queue.indices) playing.requestFocus()
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TvHeading("Up next")
                Text("${state.queue.size} songs · ${state.sourceLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            TvIconButton(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, if (locked) "Unlock queue" else "Lock queue", { locked = !locked }, Modifier.focusRequester(controls), size = 48.dp, selected = locked)
            if (!locked && state.queue.size > 1) TvIconButton(Icons.Rounded.ClearAll, "Clear queue", { clearing = true }, size = 48.dp)
        }
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(state.queue, key = { index, _ -> keys[index] }) { index, track ->
                TvTrackRow(
                    title = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl,
                    onClick = { player.seekToQueueItem(index) },
                    modifier = if (index == state.currentIndex) Modifier.focusRequester(playing).focusGroup() else Modifier,
                    playing = index == state.currentIndex,
                    onHold = if (locked) null else ({ actionKey = keys[index] }),
                )
            }
        }
    }
    if (clearing) TvPlayerDialog("Clear queue", { clearing = false }) {
        item { TvButton("Clear upcoming", { player.clearUpcoming(); clearing = false; restoreFocus = true }, Modifier.fillMaxWidth()) }
        item { TvButton("Keep current only", { player.clearQueueKeepCurrent(); clearing = false; restoreFocus = true }, Modifier.fillMaxWidth()) }
    }
    val index = keys.indexOf(actionKey)
    if (index >= 0 && !locked) {
        val track = state.queue[index]
        fun finishEdit() { actionKey = null; restoreFocus = true }
        TvPlayerDialog(track.title, { actionKey = null }) {
            item { TvButton("Play now", { player.seekToQueueItem(index); finishEdit() }, Modifier.fillMaxWidth()) }
            if (index > 0) item { TvButton("Move up", { player.moveQueueItem(index, index - 1); finishEdit() }, Modifier.fillMaxWidth()) }
            if (index < state.queue.lastIndex) item { TvButton("Move down", { player.moveQueueItem(index, index + 1); finishEdit() }, Modifier.fillMaxWidth()) }
            if (index > state.currentIndex + 1 && state.currentIndex >= 0) {
                item { TvButton("Play next", { player.moveQueueItem(index, state.currentIndex + 1); finishEdit() }, Modifier.fillMaxWidth()) }
            }
            item { TvButton("Remove from queue", { player.removeQueueItem(index); finishEdit() }, Modifier.fillMaxWidth()) }
        }
    }
}
