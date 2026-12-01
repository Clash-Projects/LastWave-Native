package com.lastwave.wear.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.lastwave.core.sync.WearLyricLine
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun LyricsScreen(
    state: WearPlaybackState,
    lyrics: WearLyricsPayload?,
    onRequestLyrics: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    var positionMs by remember(state.songId, state.positionMs, state.updatedAtEpochMs, state.isPlaying) {
        mutableLongStateOf(state.extrapolatedPositionMs())
    }
    LaunchedEffect(state.songId, state.positionMs, state.updatedAtEpochMs, state.isPlaying) {
        positionMs = state.extrapolatedPositionMs()
        if (!state.isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(250L)
            positionMs = state.extrapolatedPositionMs()
        }
    }

    LaunchedEffect(state.songId, state.title) {
        if (lyrics == null && state.title.isNotBlank()) {
            onRequestLyrics()
        }
    }

    val lines = lyrics?.lines.orEmpty()
    val activeIndex = if (lyrics?.isSynced == true && lines.isNotEmpty()) {
        lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    } else -1

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && state.isPlaying) {
            listState.animateScrollToItem(activeIndex + 1)
        }
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text("Lyrics")
                }
            }

            when {
                state.title.isBlank() -> {
                    item {
                        LyricsMessage("Nothing playing")
                    }
                }
                lyrics == null -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                lyrics.isInstrumental -> {
                    item {
                        LyricsMessage("Instrumental")
                    }
                }
                lines.isNotEmpty() -> {
                    itemsIndexed(lines) { index, line ->
                        val isActive = index == activeIndex
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = if (isActive) 15.sp else 13.sp,
                                lineHeight = if (isActive) 20.sp else 17.sp,
                            ),
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = when {
                                !lyrics.isSynced -> MaterialTheme.colorScheme.onSurface
                                isActive -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = lyrics.isSynced) { onSeekTo(line.timeMs) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                !lyrics.plainLyrics.isNullOrBlank() -> {
                    val plainLines = lyrics.plainLyrics!!.lines().filter { it.isNotBlank() }
                    itemsIndexed(plainLines) { _, line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                else -> {
                    item {
                        LyricsMessage("No lyrics found")
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsMessage(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    )
}

@WearPreviewDevices
@Composable
internal fun LyricsScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            LyricsScreen(
                state = WearPlaybackState(
                    songId = "demo",
                    title = "Midnight City",
                    artist = "M83",
                    isPlaying = false,
                    positionMs = 15_000L,
                    durationMs = 243_000L,
                ),
                lyrics = WearLyricsPayload(
                    songId = "demo",
                    isSynced = true,
                    lines = listOf(
                        WearLyricLine(5_000L, "Waiting in a car"),
                        WearLyricLine(12_000L, "Waiting for a ride in the dark"),
                        WearLyricLine(20_000L, "The night city grows"),
                    ),
                ),
                onRequestLyrics = {},
                onSeekTo = {},
            )
        }
    }
}
