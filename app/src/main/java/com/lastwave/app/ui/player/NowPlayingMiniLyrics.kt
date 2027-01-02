package com.lastwave.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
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
import kotlinx.coroutines.flow.StateFlow

@Immutable
internal data class MiniLyricsLine(
    val stageIndex: Int,
    val vocal: StagedVocal,
) {
    val lineIndex: Int get() = vocal.lineIndex
    val text: String get() = vocal.text
    val isRtl: Boolean get() = vocal.isRtl
}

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
        vocal = vocal,
    )
}

@Composable
internal fun compactPreviewHeight() = with(LocalDensity.current) { 32.sp.toDp() + 4.dp }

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
    textAlign: TextAlign = if (LocalLyricsAlignment.current.centered) TextAlign.Center else TextAlign.Start,
    playbackSpeed: Float = 1f,
    compact: Boolean = false,
) {
    if (!enabled) return
    // Keying by track discards the outgoing track's exit state immediately so
    // stale lines from the previous song never flash over the next track.
    key(trackKey) {
        val lines = eligibleSyncedLines(lyricsState, trackKey)
        val stage = remember(lines) { lines?.let(::buildLyricsStage) }
        val hasWordSynced = remember(stage) {
            stage?.items?.any { it is LyricLineGroup && it.isWordSynced } == true
        }

        val clock = remember(progressState, stage) {
            LyricsPlaybackClock(progressState.value.positionMs, System.nanoTime())
        }
        val framePositionMs = remember(clock) { mutableLongStateOf(progressState.value.positionMs) }
        val offsetState by rememberUpdatedState(lyricsOffsetMs)
        val clockActive = isPlaying && stage != null && rememberPlayerWindowActive()
        val clockActiveState by rememberUpdatedState(clockActive)
        val speedState by rememberUpdatedState(playbackSpeed)
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(clock, progressState, lifecycleOwner, hasWordSynced) {
            if (stage == null) return@LaunchedEffect
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                progressState.collect { sample ->
                    val now = System.nanoTime()
                    clock.setPlayback(clockActiveState, speedState, now)
                    clock.observe(sample.positionMs, now)
                    if (!clockActiveState || !hasWordSynced) framePositionMs.longValue = clock.frame(now)
                }
            }
        }
        LaunchedEffect(clock, clockActive, playbackSpeed, hasWordSynced) {
            val now = System.nanoTime()
            clock.setPlayback(clockActive, playbackSpeed, now)
            if (!clockActive || !hasWordSynced) {
                framePositionMs.longValue = clock.frame(now)
                return@LaunchedEffect
            }
            while (true) {
                withFrameNanos { frame -> framePositionMs.longValue = clock.frame(frame) }
            }
        }

        val activeLine by remember(stage, clock) {
            derivedStateOf {
                stage?.let { resolveMiniLyricsLine(it, framePositionMs.longValue, offsetState) }
            }
        }
        var shownLine by remember { mutableStateOf<MiniLyricsLine?>(null) }
        if (activeLine != null) shownLine = activeLine
        val isVisible = activeLine != null

        val baseStyle = MaterialTheme.typography.bodyMedium
        val density = LocalDensity.current
        val glowRadius = with(density) { 6.dp.toPx() }
        val textStyle = remember(baseStyle, glowRadius, textColor, compact) {
            baseStyle.copy(
                fontSize = if (compact) 14.sp else 15.sp,
                lineHeight = if (compact) 16.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.1).sp,
                shadow = Shadow(textColor.copy(alpha = 0.4f), Offset.Zero, glowRadius),
            )
        }
        val positionMs = remember(clock) { { framePositionMs.longValue + offsetState } }
        val alignment = if (textAlign == TextAlign.Center) Alignment.BottomCenter else Alignment.BottomStart
        // Reserve both rows at the user's font scale so line changes cannot move the controls.
        val slotHeight = if (compact) compactPreviewHeight() else (with(density) { textStyle.lineHeight.toDp() * 2 } + 8.dp).coerceAtLeast(48.dp)
        Box(modifier = modifier.height(slotHeight), contentAlignment = alignment) {
            AnimatedVisibility(
                visible = isVisible,
                enter = slideInVertically(ExpressiveMotion.effectsSlow()) { it / 4 },
                exit = slideOutVertically(ExpressiveMotion.effectsDefault()) { -it / 4 },
                modifier = Modifier.fillMaxWidth(),
            ) {
                val displayLine = activeLine ?: shownLine ?: return@AnimatedVisibility
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (pressed) 0.98f else 1f,
                    animationSpec = ExpressiveMotion.spatialSpring(),
                    label = "miniLyricsPressScale",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(miniLyricsFade())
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
                        .padding(vertical = if (compact) 2.dp else 4.dp),
                    contentAlignment = alignment,
                ) {
                    AnimatedContent(
                        targetState = displayLine,
                        contentAlignment = alignment,
                        transitionSpec = {
                            val direction = if (targetState.stageIndex >= initialState.stageIndex) 1 else -1
                            (slideInVertically(ExpressiveMotion.effectsSlow()) { direction * it / 4 } togetherWith
                                slideOutVertically(ExpressiveMotion.effectsDefault()) { -direction * it / 4 }) using
                                SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> ExpressiveMotion.effectsDefault() })
                        },
                        label = "nowPlayingMiniLyricsLine",
                    ) { line ->
                        val completionMs = remember(stage, lines, line) {
                            stage?.let {
                                val group = it.items.getOrNull(line.stageIndex) as? LyricLineGroup
                                waveLyricsEndMs(it, lines.orEmpty(), line.stageIndex, line.vocal, group?.lead != line.vocal)
                            }
                        }
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (line.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                            LocalPlayerForeground provides textColor.copy(alpha = 1f),
                        ) {
                            MiniLyricsText(
                                vocal = line.vocal,
                                currentPositionMs = positionMs,
                                style = textStyle,
                                textColor = textColor,
                                textAlign = textAlign,
                                completionMs = completionMs,
                                modifier = miniLyricsFade(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedVisibilityScope.miniLyricsFade(): Modifier {
    val opacity = transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) {
                tween(ExpressiveMotion.Standard, delayMillis = 40, easing = LinearOutSlowInEasing)
            } else {
                tween(220, easing = FastOutLinearInEasing)
            }
        },
        label = "miniLyricsOpacity",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    // Offscreen alpha layers crop the glyph halos into a visible rectangular glow.
    return Modifier.graphicsLayer {
        alpha = opacity.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

@Composable
private fun MiniLyricsText(
    vocal: StagedVocal,
    currentPositionMs: () -> Long,
    style: TextStyle,
    textColor: Color,
    textAlign: TextAlign,
    completionMs: Long?,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val fittedStyle = remember(vocal, style, measurer, width) {
            // Measure the same fallback font KaraokeVocal uses to keep non-Latin lyrics bold.
            val nonLatin = vocal.text.any {
                when (Character.UnicodeScript.of(it.code)) {
                    Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED,
                    Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK -> false
                    else -> true
                }
            }
            val drawStyle = if (vocal.isWordSynced && nonLatin) style.copy(fontFamily = FontFamily.Default) else style
            fun scaled(scale: Float) = drawStyle.copy(fontSize = drawStyle.fontSize * scale, lineHeight = drawStyle.lineHeight * scale)
            fun fits(candidate: TextStyle) = !measurer.measure(
                text = vocal.text,
                style = candidate,
                maxLines = 2,
                constraints = Constraints(maxWidth = width),
            ).hasVisualOverflow
            if (fits(drawStyle)) drawStyle else {
                // Only unusually long rows shrink; the full shaped line and its word timing stay intact.
                var low = 0f
                var high = 1f
                repeat(10) {
                    val mid = (low + high) / 2f
                    if (fits(scaled(mid))) low = mid else high = mid
                }
                scaled(low)
            }
        }
        if (vocal.isWordSynced) {
            if (LocalLyricsStyleState.current.style == LyricsStyle.OLD) {
                com.lastwave.app.ui.player.oldlyrics.KaraokeVocal(
                    vocal = vocal,
                    lit = true,
                    currentPositionMs = currentPositionMs,
                    style = fittedStyle,
                    textAlign = textAlign,
                    emphasis = textColor.alpha,
                    glow = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                KaraokeVocal(
                    vocal = vocal,
                    lit = true,
                    currentPositionMs = currentPositionMs,
                    style = fittedStyle,
                    textAlign = textAlign,
                    emphasis = textColor.alpha,
                    glow = true,
                    motionScale = 0.75f,
                    completionMs = completionMs,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                text = vocal.text,
                style = fittedStyle,
                color = textColor,
                textAlign = textAlign,
                overflow = TextOverflow.Visible,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
