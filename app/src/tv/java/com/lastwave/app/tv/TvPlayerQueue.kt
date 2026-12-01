package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvPlayerQueue(state: MusicPlayerState, player: MusicPlayer, modifier: Modifier = Modifier) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var actionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreFocus by remember { mutableStateOf(false) }
    val controls = remember { FocusRequester() }
    val list = rememberLazyListState()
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton(if (locked) "Unlock queue" else "Lock queue", { locked = !locked }, Modifier.focusRequester(controls))
            if (!locked && state.queue.size > 1) {
                TvButton("Clear upcoming", player::clearUpcoming)
                TvButton("Keep current only", player::clearQueueKeepCurrent)
            }
        }
        if (state.queue.isEmpty()) {
            TvMessage("Your queue is empty.")
        } else {
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(state.queue, key = { index, _ -> keys[index] }) { index, track ->
                    TvTrackRow(
                        title = if (index == state.currentIndex) "Playing · ${track.title}" else track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        onClick = { player.seekToQueueItem(index) },
                        trailing = if (locked) null else ({
                            TvButton("Actions", { actionKey = keys[index] })
                        }),
                    )
                }
            }
        }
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
