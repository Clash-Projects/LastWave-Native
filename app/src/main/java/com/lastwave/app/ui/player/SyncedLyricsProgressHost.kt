package com.lastwave.app.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.mediaIdKey
import com.lastwave.app.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.repeatOnLifecycle

@Composable
internal fun SyncedLyricsProgressHost(
    lines: List<com.lastwave.app.data.lyrics.LyricLine>,
    isOverallRtl: Boolean,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    progressFlow: StateFlow<PlaybackProgressState>,
    state: MusicPlayerState,
    player: MusicPlayer,
    lyricsOffsetMs: Long = 0L,
    subLines: List<String?>? = null,
    secondarySubLines: List<String?>? = null,
    subReveal: () -> Float = { 0f },
    secondarySubReveal: () -> Float = subReveal,
    subLineStyle: TextStyle? = null,
    displayMode: LyricsDisplayMode = LyricsDisplayMode.Original,
    lyricsStyle: LyricsStyle = LocalLyricsStyleState.current.style,
    onLongClickLine: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (lyricsStyle == LyricsStyle.OLD) {
        com.lastwave.app.ui.player.oldlyrics.OldSyncedLyricsProgressHost(
            lines = lines,
            isOverallRtl = isOverallRtl,
            normalStyle = normalStyle,
            accompanimentStyle = accompanimentStyle,
            progressFlow = progressFlow,
            state = state,
            player = player,
            lyricsOffsetMs = lyricsOffsetMs,
            subLines = subLines,
            secondarySubLines = secondarySubLines,
            subReveal = subReveal,
            secondarySubReveal = secondarySubReveal,
            subLineStyle = subLineStyle,
            displayMode = displayMode,
            modifier = modifier,
            onLongClickLine = onLongClickLine,
        )
        return
    }
    val stage = remember(lines) { buildLyricsStage(lines) }
    val clock = remember(progressFlow, stage, state.current?.mediaIdKey()) {
        LyricsPlaybackClock(progressFlow.value.positionMs, System.nanoTime())
    }
    val framePositionMs = remember(clock) { mutableLongStateOf(progressFlow.value.positionMs) }
    val offsetState by rememberUpdatedState(lyricsOffsetMs)
    val windowActive = rememberPlayerWindowActive()
    val clockActive = state.isPlaying && !state.isBuffering && windowActive
    val clockActiveState by rememberUpdatedState(clockActive)
    val speedState by rememberUpdatedState(state.speed)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(clock, progressFlow, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            progressFlow.collect { sample ->
                val receivedNanos = System.nanoTime()
                clock.setPlayback(clockActiveState, speedState, receivedNanos)
                clock.observe(sample.positionMs, receivedNanos)
                if (!clockActiveState) framePositionMs.longValue = clock.frame(receivedNanos)
            }
        }
    }
    LaunchedEffect(clock, clockActive, state.speed) {
        val nowNanos = System.nanoTime()
        clock.setPlayback(clockActive, state.speed, nowNanos)
        if (!clockActive) {
            framePositionMs.longValue = clock.frame(nowNanos)
            return@LaunchedEffect
        }
        // Draw and graphicsLayer readers share this value; no composition reads a frame tick.
        while (true) {
            withFrameNanos { now -> framePositionMs.longValue = clock.frame(now) }
        }
    }
    val currentPosition: () -> Long = remember(clock) {
        { framePositionMs.longValue + offsetState }
    }
    ModernSyncedLyricsList(
        stage = stage,
        sourceLines = lines,
        isOverallRtl = isOverallRtl,
        normalStyle = normalStyle,
        accompanimentStyle = accompanimentStyle,
        currentPositionMs = currentPosition,
        isPlaying = state.isPlaying && !state.isBuffering,
        onSeek = { lineTimeMs ->
            // Inverse of the highlight shift: tap targets audio time.
            val target = (lineTimeMs - lyricsOffsetMs).coerceAtLeast(0L)
            clock.seek(target, System.nanoTime())
            framePositionMs.longValue = target
            player.seekTo(target)
        },
        subLines = subLines,
        secondarySubLines = secondarySubLines,
        subReveal = subReveal,
        secondarySubReveal = secondarySubReveal,
        subLineStyle = subLineStyle,
        displayMode = displayMode,
        lyricsStyle = lyricsStyle,
        onLongClickLine = onLongClickLine,
        modifier = modifier,
    )
}
