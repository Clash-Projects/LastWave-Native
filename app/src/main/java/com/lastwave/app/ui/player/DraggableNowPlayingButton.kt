package com.lastwave.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.rememberAmbientFloat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Experimental "Button Now Playing": a draggable floating button that replaces
 * the bottom mini player card when enabled. Shows the song's album art in a circle
 * with an interactive progress ring around it. Clicking opens the full player screen.
 * Holding for 10 seconds closes/stops Now Playing.
 */
@Composable
fun DraggableNowPlayingButton(
    track: PlayableTrack,
    progressState: StateFlow<PlaybackProgressState>?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit,
    onClose: () -> Unit = {},
) {
    val progressFractionState = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(progressState, track.durationMs) {
        progressState?.collect { s ->
            val dur = s.durationMs.takeIf { it > 0 } ?: track.durationMs ?: 0L
            progressFractionState.floatValue = if (dur > 0) (s.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        }
    }

    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(250)) + scaleIn(tween(250)),
        exit = fadeOut(tween(250)) + scaleOut(tween(250)),
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val haptic = LocalHapticFeedback.current

            val buttonSizeDp = 64.dp
            val buttonSizePx = with(density) { buttonSizeDp.toPx() }
            val screenWidthPx = with(density) { maxWidth.toPx() }
            val screenHeightPx = with(density) { maxHeight.toPx() }

            val minMarginX = with(density) { 14.dp.toPx() }
            val maxMarginX = (screenWidthPx - buttonSizePx - minMarginX).coerceAtLeast(minMarginX)
            val minMarginY = with(density) { 70.dp.toPx() }
            val maxMarginY = (screenHeightPx - buttonSizePx - with(density) { 96.dp.toPx() }).coerceAtLeast(minMarginY)

            // Initial placement: bottom right above bottom nav
            var offsetX by remember { mutableFloatStateOf(maxMarginX) }
            var offsetY by remember { mutableFloatStateOf(maxMarginY - with(density) { 20.dp.toPx() }) }
            var isDragging by remember { mutableStateOf(false) }
            LaunchedEffect(minMarginX, maxMarginX, minMarginY, maxMarginY) {
                offsetX = offsetX.coerceIn(minMarginX, maxMarginX)
                offsetY = offsetY.coerceIn(minMarginY, maxMarginY)
            }
            var dragDistance by remember { mutableFloatStateOf(0f) }

            // The endless pulse requested a frame every vsync even while paused or hidden.
            val pulseScale = if (isPlaying && rememberPlayerWindowActive()) {
                rememberAmbientFloat(
                    initialValue = 1.0f,
                    targetValue = 1.05f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "btn_pulse",
                )
            } else {
                remember { mutableFloatStateOf(1.0f) }
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .size(buttonSizeDp)
                    .pointerInput(onClose, onExpand, minMarginX, maxMarginX, minMarginY, maxMarginY) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downId = down.id
                            var isHeld = true
                            var dragDist = 0f
                            var closed = false

                            val holdJob = scope.launch {
                                delay(10_000L)
                                if (isHeld && dragDist < 20f) {
                                    closed = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onClose()
                                }
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == downId } ?: break
                                    if (!change.pressed) {
                                        isHeld = false
                                        holdJob.cancel()
                                        if (!closed && dragDist < 15f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onExpand()
                                        }
                                        break
                                    }
                                    val posChange = change.positionChange()
                                    dragDist += kotlin.math.hypot(posChange.x, posChange.y)
                                    if (dragDist > 15f) {
                                        holdJob.cancel()
                                    }
                                    if (posChange != androidx.compose.ui.geometry.Offset.Zero) {
                                        change.consume()
                                        offsetX = (offsetX + posChange.x).coerceIn(minMarginX, maxMarginX)
                                        offsetY = (offsetY + posChange.y).coerceIn(minMarginY, maxMarginY)
                                        isDragging = true
                                    }
                                }
                            } finally {
                                isDragging = false
                                holdJob.cancel()
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Floating bubble container
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f),
                    shadowElevation = if (isDragging) 16.dp else 10.dp,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .size(buttonSizeDp)
                        .graphicsLayer {
                            val scale = if (isDragging) 1.1f else pulseScale.value
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(CircleShape)
                        .border(
                            width = 2.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary,
                                ),
                            ),
                            shape = CircleShape,
                        ),
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Circular track progress slider around cover art
                        CircularProgressIndicator(
                            progress = { progressFractionState.floatValue },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            strokeWidth = 3.5.dp,
                        )

                        // Album artwork in center
                        Box(
                            modifier = Modifier
                                .size(buttonSizeDp - 14.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            ArtworkImage(
                                name = track.title,
                                artist = track.artist,
                                embeddedUrl = track.artworkUrl,
                                fallbackIcon = Icons.Rounded.MusicNote,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}
