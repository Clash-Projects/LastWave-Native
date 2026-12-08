package com.lastwave.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.local.MiniPlayerTimelineStyle
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun MiniPlayerTimeline(
    progressState: StateFlow<PlaybackProgressState>,
    trackKey: String,
    fallbackDurationMs: Long,
    isPlaying: Boolean,
    style: MiniPlayerTimelineStyle,
    modifier: Modifier = Modifier,
) {
    val progress = remember(trackKey) { Animatable(0f) }
    val windowActive = rememberPlayerWindowActive()
    LaunchedEffect(progressState, trackKey, fallbackDurationMs, isPlaying, windowActive) {
        if (!windowActive) return@LaunchedEffect
        var previous: PlaybackProgressState? = null
        progressState.collectLatest { sample ->
            val duration = sample.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
            val fraction = if (duration > 0L) {
                (sample.positionMs.toDouble() / duration).toFloat().coerceIn(0f, 1f)
            } else 0f
            val last = previous
            previous = sample
            // Seeks and track changes must not sweep through the intervening timeline.
            if (isPlaying && last != null && duration > 0L &&
                sample.durationMs == last.durationMs &&
                sample.positionMs - last.positionMs in 1L..1_000L &&
                abs(fraction - progress.value) < 0.02f
            ) {
                progress.animateTo(fraction, tween(250, easing = LinearEasing))
            } else {
                progress.snapTo(fraction)
            }
        }
    }

    val wavesActive = style == MiniPlayerTimelineStyle.RING && isPlaying && windowActive &&
        LocalAmbientAnimationsActive.current
    val phase = remember { mutableFloatStateOf(0f) }
    val amplitude = animateFloatAsState(if (wavesActive) 1f else 0f, tween(180), label = "miniRingWave")
    LaunchedEffect(wavesActive) {
        if (!wavesActive) return@LaunchedEffect
        var previousNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (previousNanos != 0L) {
                    phase.floatValue = (phase.floatValue + (now - previousNanos) / 1_000_000_000f * 6f) %
                        (2f * PI.toFloat())
                }
                previousNanos = now
            }
            delay(WAVE_FRAME_MS)
        }
    }

    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Spacer(
        modifier
            // Only the timeline repaints; playback must not re-record the card and artwork.
            .graphicsLayer()
            .drawWithCache {
                val strokeWidth = 3.dp.toPx()
                val inset = strokeWidth / 2f
                val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val maxWave = 1.3.dp.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = (size.minDimension / 2f - inset - maxWave).coerceAtLeast(0f)
                val path = Path().apply {
                    when (style) {
                        MiniPlayerTimelineStyle.RING -> {
                            arcTo(
                                Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius),
                                -90f, 360f, true,
                            )
                            close()
                        }
                        MiniPlayerTimelineStyle.LINE -> {
                            val padding = maxOf(16.dp.toPx(), size.height / 2f).coerceAtMost(size.width / 2f)
                            val y = size.height - 4.dp.toPx()
                            val left = padding
                            val right = size.width - padding
                            moveTo(if (layoutDirection == LayoutDirection.Rtl) right else left, y)
                            lineTo(if (layoutDirection == LayoutDirection.Rtl) left else right, y)
                        }
                        MiniPlayerTimelineStyle.BORDER -> {
                            val left = inset
                            val top = inset
                            val right = size.width - inset
                            val bottom = size.height - inset
                            val r = ((size.minDimension - strokeWidth) / 2f).coerceAtLeast(0f)
                            moveTo(center.x, top)
                            lineTo(right - r, top)
                            arcTo(Rect(right - 2f * r, top, right, top + 2f * r), -90f, 90f, false)
                            lineTo(right, bottom - r)
                            arcTo(Rect(right - 2f * r, bottom - 2f * r, right, bottom), 0f, 90f, false)
                            lineTo(left + r, bottom)
                            arcTo(Rect(left, bottom - 2f * r, left + 2f * r, bottom), 90f, 90f, false)
                            lineTo(left, top + r)
                            arcTo(Rect(left, top, left + 2f * r, top + 2f * r), 180f, 90f, false)
                            close()
                        }
                    }
                }
                val measure = PathMeasure().apply { setPath(path, false) }
                val segment = Path()
                onDrawBehind {
                    drawPath(path, color.copy(alpha = 46f / 255f), style = stroke)
                    val fraction = progress.value
                    if (fraction > 0f) {
                        segment.reset()
                        if (style == MiniPlayerTimelineStyle.RING && amplitude.value > 0f) {
                            val sweep = fraction * 360f
                            var degrees = 0f
                            while (true) {
                                val angle = (degrees - 90f) * PI.toFloat() / 180f
                                val wave = sin(degrees * PI.toFloat() / 180f * 12f + phase.floatValue)
                                val r = radius + maxWave * amplitude.value * wave
                                val x = center.x + r * cos(angle)
                                val y = center.y + r * sin(angle)
                                if (degrees == 0f) segment.moveTo(x, y) else segment.lineTo(x, y)
                                if (degrees >= sweep) break
                                degrees = minOf(degrees + 3f, sweep)
                            }
                        } else {
                            measure.getSegment(0f, measure.length * fraction, segment, true)
                        }
                        drawPath(segment, color, style = stroke)
                    }
                }
            },
    )
}
