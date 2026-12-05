package com.lastwave.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ExpressiveMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest

/** Covers the 250 ms Now Playing ticker cadence plus minor frame jitter. */
internal const val MINI_LYRICS_BOUNDARY_WAKE_WINDOW_MS = 300L

@Immutable
internal data class MiniLyricsLine(
    val stageIndex: Int,
    val lineIndex: Int,
    val text: String,
    val isRtl: Boolean,
)

internal fun eligibleSyncedLines(
    lyricsState: LyricsUiState,
    currentTrackKey: String?,
): List<LyricLine>? {
    val success = lyricsState as? LyricsUiState.Success ?: return null
    if (!success.isSynced || success.isInstrumental || success.lines.isEmpty()) return null
    if (success.trackKey != null && currentTrackKey != null && success.trackKey != currentTrackKey) {
        return null
    }
    return success.lines
}

internal fun resolveMiniLyricsLine(
    stage: LyricsStage,
    positionMs: Long,
    lyricsOffsetMs: Long = 0L,
): MiniLyricsLine? {
    if (stage.items.isEmpty()) return null
    val idx = stage.activeIndex(positionMs + lyricsOffsetMs)
    if (idx !in stage.items.indices) return null
    val group = stage.items[idx] as? LyricLineGroup ?: return null
    val vocal = group.lead?.takeIf { it.text.isNotBlank() }
        ?: group.backgrounds.firstOrNull { it.text.isNotBlank() }
        ?: return null
    return MiniLyricsLine(
        stageIndex = idx,
        lineIndex = vocal.lineIndex,
        text = vocal.text,
        isRtl = vocal.isRtl,
    )
}

@Composable
internal fun NowPlayingMiniLyrics(
    enabled: Boolean,
    trackKey: String,
    lyricsState: LyricsUiState,
    progressState: StateFlow<PlaybackProgressState>,
    isPlaying: Boolean,
    lyricsOffsetMs: Long,
    onOpenFullLyrics: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = LocalPlayerForeground.current.copy(alpha = 0.88f),
    textAlign: TextAlign = TextAlign.Start,
    onVisibilityChange: (Boolean) -> Unit = {},
) {
    val latestOnVisibilityChange by rememberUpdatedState(onVisibilityChange)
    DisposableEffect(Unit) {
        onDispose { latestOnVisibilityChange(false) }
    }
    // Keying by track discards the outgoing track's exit state immediately so
    // stale lines from the previous song never flash over the next track.
    key(trackKey) {
        val lines = if (enabled) eligibleSyncedLines(lyricsState, trackKey) else null
        val stage = remember(lines) { lines?.let(::buildLyricsStage) }

        val latestSample = remember { mutableLongStateOf(progressState.value.positionMs) }
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(progressState, lifecycleOwner, stage != null) {
            if (stage == null) return@LaunchedEffect
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                progressState.collect { latestSample.longValue = it.positionMs }
            }
        }

        val offsetState by rememberUpdatedState(lyricsOffsetMs)
        val framePositionMs = remember { mutableLongStateOf(progressState.value.positionMs) }
        val clockActive = isPlaying && stage != null && rememberPlayerWindowActive()
        LaunchedEffect(clockActive, stage) {
            val activeStage = stage ?: return@LaunchedEffect
            if (!clockActive) {
                snapshotFlow { latestSample.longValue }.collect { framePositionMs.longValue = it }
                return@LaunchedEffect
            }
            snapshotFlow { latestSample.longValue to offsetState }.collectLatest { (sample, offset) ->
                val shown = framePositionMs.longValue
                framePositionMs.longValue =
                    if (sample < shown && shown - sample <= MINI_LYRICS_BOUNDARY_WAKE_WINDOW_MS) shown else sample
                val shifted = framePositionMs.longValue + offset
                val nextStart = activeStage.nextStartAfter(shifted) ?: return@collectLatest
                val waitMs = nextStart - shifted
                if (waitMs in 1L..MINI_LYRICS_BOUNDARY_WAKE_WINDOW_MS) {
                    delay(waitMs)
                    framePositionMs.longValue = sample + waitMs
                }
            }
        }

        val activeLine by remember(stage) {
            derivedStateOf {
                stage?.let { resolveMiniLyricsLine(it, framePositionMs.longValue, offsetState) }
            }
        }
        var shownLine by remember { mutableStateOf<MiniLyricsLine?>(null) }
        if (activeLine != null) shownLine = activeLine
        val isVisible = activeLine != null
        LaunchedEffect(isVisible) {
            latestOnVisibilityChange(isVisible)
        }

        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(280, easing = FastOutSlowInEasing)) { (it * 0.6f).toInt().coerceAtLeast(16) } +
                expandVertically(tween(240, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -(it / 3).coerceAtLeast(10) } +
                shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
            modifier = modifier,
        ) {
            val displayLine = activeLine ?: shownLine ?: return@AnimatedVisibility
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (pressed) 0.98f else 1f,
                animationSpec = ExpressiveMotion.spatialSpring(),
                label = "miniLyricsPressScale",
            )
            val baseStyle = MaterialTheme.typography.bodyMedium
            val glowRadius = with(LocalDensity.current) { 12.dp.toPx() }
            val textStyle = remember(baseStyle, glowRadius, textColor) {
                baseStyle.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.1).sp,
                    shadow = Shadow(textColor.copy(alpha = 0.55f), Offset.Zero, glowRadius),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClickLabel = stringResource(R.string.player_mini_lyrics_open_cd),
                        role = Role.Button,
                        onClick = hapticClick(action = onOpenFullLyrics),
                    )
                    .padding(vertical = 6.dp),
                contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.CenterStart,
            ) {
                AnimatedContent(
                    targetState = displayLine,
                    transitionSpec = {
                        val forward = targetState.stageIndex >= initialState.stageIndex
                        val slideOffset: (Int) -> Int = { fullHeight ->
                            val delta = (fullHeight * 0.65f).toInt().coerceAtLeast(18)
                            if (forward) delta else -delta
                        }
                        val transform = (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(280, easing = FastOutSlowInEasing), initialOffsetY = slideOffset)) togetherWith
                            (fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { fullHeight ->
                                    val delta = (fullHeight * 0.65f).toInt().coerceAtLeast(18)
                                    if (forward) -delta else delta
                                })
                        transform using SizeTransform(
                            clip = false,
                            sizeAnimationSpec = { _, _ -> tween(240, easing = FastOutSlowInEasing) },
                        )
                    },
                    label = "nowPlayingMiniLyricsLine",
                ) { line ->
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (line.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        Text(
                            text = line.text,
                            style = textStyle,
                            color = textColor,
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
