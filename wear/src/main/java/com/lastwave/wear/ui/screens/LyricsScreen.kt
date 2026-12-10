package com.lastwave.wear.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import kotlinx.coroutines.delay

@Composable
fun LyricsScreen(state: WearPlaybackState, lyrics: WearLyricsPayload?, connected: Boolean,
    onRetry: () -> Unit, onRequestLyrics: (Long) -> Unit, onSeekTo: (Long) -> Unit,
    outputOnWatch: Boolean = false) {
    val list = rememberTransformingLazyColumnState()
    val position = playbackPosition(state, connected || outputOnWatch)
    val lines = lyrics?.lines.orEmpty()
    val active = if (lyrics?.isSynced == true) lines.indexOfLast { it.timeMs <= position } else -1
    val needsWindow = lyrics == null || (lyrics.isSynced && lines.isNotEmpty() &&
        ((position < lines.first().timeMs && lyrics.startIndex > 0) ||
        (active >= lines.lastIndex - 2 && lyrics.startIndex + lines.size < lyrics.totalLines)))
    var timedOut by remember(state.songId, connected) { mutableStateOf(false) }
    LaunchedEffect(state.songId, lyrics?.startIndex, connected, needsWindow) {
        if (connected && !state.songId.isNullOrBlank() && needsWindow) onRequestLyrics(position)
    }
    LaunchedEffect(state.songId, lyrics, connected) {
        if (lyrics == null) { delay(8000); timedOut = true }
    }
    LaunchedEffect(active, lyrics?.startIndex) {
        if (active >= 0) list.animateScrollToItem(active + 1)
    }
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text("Lyrics") } }
            if (!connected && !outputOnWatch) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
            when {
                state.songId == null -> item { WatchMessage("Nothing playing") }
                lyrics == null && !connected -> item {
                    WatchMessage(if (outputOnWatch) "Connect phone to load lyrics" else "Waiting for phone connection")
                }
                lyrics == null -> item {
                    if (timedOut) WatchAction("Lyrics unavailable", "Retry") { onRequestLyrics(position) }
                    else WatchMessage("Loading lyrics...")
                }
                lyrics.isInstrumental -> item { WatchMessage("Instrumental") }
                lines.isNotEmpty() -> itemsIndexed(lines, key = { index, _ -> lyrics.startIndex + index }) { index, line ->
                    Text(line.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal,
                        color = if (index == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = lyrics.isSynced) { onSeekTo(line.timeMs) }
                            .padding(horizontal = 12.dp, vertical = 12.dp))
                }
                !lyrics.plainLyrics.isNullOrBlank() -> itemsIndexed(lyrics.plainLyrics.orEmpty().lines()) { _, line ->
                    Text(line, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
                }
                else -> item { WatchMessage("No lyrics found") }
            }
        }
    }
}
