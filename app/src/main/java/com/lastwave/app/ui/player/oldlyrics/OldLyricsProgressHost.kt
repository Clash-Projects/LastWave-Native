package com.lastwave.app.ui.player.oldlyrics

import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.buildLyricsStage
import com.lastwave.app.ui.player.rememberPlayerWindowActive

import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.repeatOnLifecycle

// Frozen from a1c51f70, immediately before the wave renderer; keep its timing isolated.
@Composable
internal fun OldSyncedLyricsProgressHost(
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
    modifier: Modifier = Modifier,
    onLongClickLine: ((Int) -> Unit)? = null,
) {
    val progressInitial = PlaybackProgressState(positionMs = state.positionMs, durationMs = state.durationMs)
    // The ~60ms playhead samples are kept in a state that is only read from
    // the frame clock / snapshotFlow below, never during composition, so a
    // progress tick no longer recomposes this host and re-runs the list.
    val latestSample = remember { mutableLongStateOf(progressInitial.positionMs) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(progressFlow, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            progressFlow.collect { latestSample.longValue = it.positionMs }
        }
    }
    val offsetState by rememberUpdatedState(lyricsOffsetMs)
    val framePositionMs = remember { mutableLongStateOf(progressInitial.positionMs) }
    // Vsync clock (90/120Hz): advances by real frame time and is steered
    // toward the ExoPlayer playhead (sampled every ~60ms). Never runs
    // backwards on normal drift; snaps instantly on seeks/track changes.
    // Line-synced lyrics only change focus at line starts, so they do not need
    // a 90/120Hz frame loop (which kept the main thread and GPU awake for the
    // whole song). They follow each playhead sample and additionally wake
    // exactly on the next line boundary, so focus still moves on time.
    // Word-synced lyrics keep the per-frame clock for the karaoke wipe.
    val stage = remember(lines) { buildLyricsStage(lines) }
    val hasRomanization = subLines?.any { !it.isNullOrBlank() } == true ||
        (displayMode.showsRomanization && lines.any { !it.transliteration.isNullOrBlank() })
    val lineSyncedOnly = remember(stage, hasRomanization) {
        stage.items.none { it is LyricLineGroup && it.isWordSynced } && !hasRomanization
    }
    // Under the shade or in the background nothing is seen: just follow the samples.
    val clockActive = state.isPlaying && rememberPlayerWindowActive()
    LaunchedEffect(clockActive, lineSyncedOnly, if (lineSyncedOnly) stage else null) {
        if (!clockActive) {
            snapshotFlow { latestSample.longValue }.collect { framePositionMs.longValue = it }
            return@LaunchedEffect
        }
        if (lineSyncedOnly) {
            snapshotFlow { latestSample.longValue }.collectLatest { sample ->
                // Like the frame clock: never step back on small jitter
                // (a boundary wake may run a few ms ahead of the next
                // sample), but follow seeks immediately.
                val shown = framePositionMs.longValue
                framePositionMs.longValue = if (sample < shown && shown - sample <= 300L) shown else sample
                val shifted = sample + offsetState
                val nextStart = stage.nextStartAfter(shifted) ?: return@collectLatest
                val waitMs = nextStart - shifted
                if (waitMs in 1L..LINE_BOUNDARY_WAKE_WINDOW_MS) {
                    delay(waitMs)
                    framePositionMs.longValue = sample + waitMs
                }
            }
            return@LaunchedEffect
        }
        var lastSample = latestSample.longValue
        var sampleFrameNanos = -1L
        var lastFrameNanos = -1L
        var display = latestSample.longValue.toDouble()
        while (true) {
            withFrameNanos { now ->
                val sample = latestSample.longValue
                if (sample != lastSample || sampleFrameNanos < 0L) {
                    lastSample = sample
                    sampleFrameNanos = now
                }
                val target = sample + ((now - sampleFrameNanos) / 1_000_000.0).coerceAtMost(250.0)
                val frameDt = if (lastFrameNanos < 0L) 0.0 else (now - lastFrameNanos) / 1_000_000.0
                lastFrameNanos = now
                val predicted = display + frameDt
                val err = target - predicted
                display = if (kotlin.math.abs(err) > 300.0) {
                    target
                } else {
                    maxOf(display, predicted + err * 0.2)
                }
                framePositionMs.longValue = display.toLong()
            }
            // Caps the wipe at ~60 Hz: on 90/120 Hz panels every vsync redrew the lyrics.
            delay(12L)
        }
    }
    val currentPosition: () -> Long = remember {
        { framePositionMs.longValue + offsetState }
    }
    ModernSyncedLyricsList(
        stage = stage,
        sourceLines = lines,
        isOverallRtl = isOverallRtl,
        normalStyle = normalStyle,
        accompanimentStyle = accompanimentStyle,
        currentPositionMs = currentPosition,
        isPlaying = state.isPlaying,
        onSeek = { lineTimeMs ->
            // Inverse of the highlight shift: tap targets audio time.
            player.seekTo((lineTimeMs - lyricsOffsetMs).coerceAtLeast(0L))
        },
        subLines = subLines,
        secondarySubLines = secondarySubLines,
        subReveal = subReveal,
        secondarySubReveal = secondarySubReveal,
        subLineStyle = subLineStyle,
        displayMode = displayMode,
        lyricsStyle = LyricsStyle.DEFAULT,
        modifier = modifier,
        onLongClickLine = onLongClickLine,
    )
}
