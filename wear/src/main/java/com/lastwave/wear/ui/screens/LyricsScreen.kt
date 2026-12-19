package com.lastwave.wear.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.lastwave.core.sync.WearLyricLine
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.delay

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
        if (lyrics == null) {
            delay(8000)
            timedOut = true
        }
    }
    LaunchedEffect(active, lyrics?.startIndex) {
        if (active >= 0) list.animateScrollToItem(active + 1)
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
                state.songId == null -> item { WatchMessage("Nothing playing", transformationSpec) }
                lyrics == null && !connected -> item {
                    WatchMessage(
                        if (outputOnWatch) "Connect phone to load lyrics" else "Waiting for phone connection",
                        transformationSpec,
                    )
                }
                lyrics == null -> item {
                    if (timedOut) {
                        WatchAction("Lyrics unavailable", "Retry", transformationSpec) { onRequestLyrics(position) }
                    } else {
                        WatchMessage("Loading lyrics...", transformationSpec)
                    }
                }
                lyrics.isInstrumental -> item { WatchMessage("Instrumental", transformationSpec) }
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
                            .transformedHeight(this, transformationSpec)
                            .clickable(enabled = lyrics.isSynced) { onSeekTo(line.timeMs) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                !lyrics.plainLyrics.isNullOrBlank() -> itemsIndexed(lyrics.plainLyrics.orEmpty().lines()) { _, line ->
                    Text(
                        text = line,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                else -> item { WatchMessage("No lyrics found", transformationSpec) }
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
