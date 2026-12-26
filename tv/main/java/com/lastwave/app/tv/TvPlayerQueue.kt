package com.lastwave.app.tv

import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun TvPlayerQueue(state: MusicPlayerState, player: MusicPlayer) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var actionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    var moved by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val focus = LocalFocusManager.current
    val controls = remember { FocusRequester() }
    val playing = remember { FocusRequester() }
    // One song before the current one stays in view.
    val list = rememberLazyListState((state.currentIndex - 1).coerceAtLeast(0))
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
        // The rows exist a frame after the list does.
        repeat(5) {
            withFrameNanos { }
            if ((if (state.currentIndex in state.queue.indices) playing else controls).requestFocus()) return@LaunchedEffect
        }
    }
    val latestKeys by rememberUpdatedState(keys)
    LaunchedEffect(moved) {
        val (key, place) = moved ?: return@LaunchedEffect
        // The row keeps the focus while it moves, but the list does not follow it.
        withTimeoutOrNull(1_000) { snapshotFlow { latestKeys.getOrNull(place) }.first { it == key } }
        withFrameNanos { }
        val view = list.layoutInfo
        if (view.visibleItemsInfo.none { it.index == place && it.offset >= view.viewportStartOffset && it.offset + it.size <= view.viewportEndOffset }) {
            list.animateScrollToItem((place - 1).coerceAtLeast(0))
        }
        moved = null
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
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            itemsIndexed(state.queue, key = { index, _ -> keys[index] }, contentType = { _, _ -> "song" }) { index, track ->
                TvTrackRow(
                    title = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl,
                    onClick = { player.seekToQueueItem(index) },
                    modifier = Modifier.animateItem(tween(180), tween(180), tween(120))
                        .then(if (index == state.currentIndex) Modifier.focusRequester(playing).focusGroup() else Modifier),
                    playing = index == state.currentIndex,
                    isExplicit = track.isExplicit,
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
        fun move(place: Int) {
            player.moveQueueItem(index, place)
            moved = keys[index] to place
            actionKey = null
        }
        TvPlayerDialog(track.title, { actionKey = null }) {
            item { TvButton("Play now", { player.seekToQueueItem(index); actionKey = null }, Modifier.fillMaxWidth()) }
            if (index > 0) item { TvButton("Move up", { move(index - 1) }, Modifier.fillMaxWidth()) }
            if (index < state.queue.lastIndex) item { TvButton("Move down", { move(index + 1) }, Modifier.fillMaxWidth()) }
            if (index > state.currentIndex + 1 && state.currentIndex >= 0) {
                item { TvButton("Play next", { move(state.currentIndex + 1) }, Modifier.fillMaxWidth()) }
            }
            item { TvButton("Remove from queue", {
                // The focus goes to the next song first, as this row is about to vanish.
                focus.moveFocus(if (index < state.queue.lastIndex) FocusDirection.Down else FocusDirection.Up)
                player.removeQueueItem(index)
                actionKey = null
            }, Modifier.fillMaxWidth()) }
        }
    }
}
