package com.lastwave.wear.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.lastwave.core.sync.WearLyricLine
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest

@Composable
fun LyricsScreen(
    state: WearPlaybackState,
    lyrics: WearLyricsPayload?,
    connected: Boolean,
    onRetry: () -> Unit,
    onRequestLyrics: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    outputOnWatch: Boolean = false,
) {
    val list = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val position = playbackPosition(state, connected || outputOnWatch, stepMs = 250)
    val lines = lyrics?.lines.orEmpty()
    val active by remember(lyrics, position) {
        derivedStateOf { if (lyrics?.isSynced == true) lines.indexOfLast { it.timeMs <= position.value } else -1 }
    }
    val needsWindow by remember(lyrics, position) {
        derivedStateOf {
            lyrics == null || (lyrics.isSynced && lines.isNotEmpty() &&
                ((position.value < lines.first().timeMs && lyrics.startIndex > 0) ||
                    (active >= lines.lastIndex - 2 && lyrics.startIndex + lines.size < lyrics.totalLines)))
        }
    }
    // The list follows the song, but not while someone is reading somewhere else in it.
    var following by remember(state.songId) { mutableStateOf(true) }
    val autoScrolling = remember { booleanArrayOf(false) }
    val itemsAbove = if (!connected && !outputOnWatch) 2 else 1
    var timedOut by remember(state.songId, connected) { mutableStateOf(false) }

    LaunchedEffect(state.songId, lyrics?.startIndex, connected, needsWindow) {
        if (connected && !state.songId.isNullOrBlank() && needsWindow) onRequestLyrics(position.value)
    }
    LaunchedEffect(state.songId, lyrics, connected) {
        if (lyrics == null) {
            delay(8000)
            timedOut = true
        }
    }
    LaunchedEffect(active, lyrics?.startIndex, following) {
        if (active < 0 || !following) return@LaunchedEffect
        autoScrolling[0] = true
        try {
            list.animateScrollToItem(active + itemsAbove)
        } catch (stopped: CancellationException) {
            // Still running here means a finger or the crown took over the list.
            currentCoroutineContext().ensureActive()
            following = false
        } finally {
            autoScrolling[0] = false
        }
    }
    LaunchedEffect(list, state.songId) {
        snapshotFlow { list.isScrollInProgress to following }.collectLatest { (moving, follows) ->
            if (moving && follows && !autoScrolling[0]) {
                following = false
            } else if (!moving && !follows) {
                delay(5_000)
                following = true
            }
        }
    }

    WatchScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(
            state = list,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item { WatchListHeader("Lyrics", transformationSpec) }
            if (!connected && !outputOnWatch) {
                item { WatchAction("Phone not connected", "Retry connection", transformationSpec, onRetry) }
            }
            when {
                state.songId == null -> item { WatchMessage("Nothing playing") }
                lyrics == null && !connected -> item {
                    WatchMessage(
                        if (outputOnWatch) "Connect phone to load lyrics" else "Waiting for phone connection",
                    )
                }
                lyrics == null -> item {
                    if (timedOut) {
                        WatchAction("Lyrics unavailable", "Retry", transformationSpec) { onRequestLyrics(position.value) }
                    } else {
                        WatchMessage("Loading lyrics...")
                    }
                }
                lyrics.isInstrumental -> item { WatchMessage("Instrumental") }
                lines.isNotEmpty() -> itemsIndexed(lines, key = { index, _ -> lyrics.startIndex + index }) { index, line ->
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal,
                        color = if (index == active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = lyrics.isSynced) {
                                following = true
                                onSeekTo(line.timeMs)
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
                !lyrics.plainLyrics.isNullOrBlank() -> itemsIndexed(lyrics.plainLyrics.orEmpty().lines()) { _, line ->
                    Text(
                        text = line,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                else -> item { WatchMessage("No lyrics found") }
            }
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
internal fun LyricsScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            LyricsScreen(
                state = WearPlaybackState(songId = "1", title = "Midnight City", positionMs = 12_000L),
                lyrics = WearLyricsPayload(
                    songId = "1",
                    isSynced = true,
                    totalLines = 3,
                    lines = listOf(
                        WearLyricLine(0L, "Waiting in a car"),
                        WearLyricLine(10_000L, "Waiting for a ride in the dark"),
                        WearLyricLine(20_000L, "The night city grows"),
                    ),
                ),
                connected = true,
                onRetry = {},
                onRequestLyrics = {},
                onSeekTo = {},
            )
        }
    }
}
