package com.lastwave.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

@Composable
internal fun MiniPlayerTimeline(
    progressState: StateFlow<PlaybackProgressState>,
    trackKey: String,
    fallbackDurationMs: Long,
    isPlaying: Boolean,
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

    val color = if (com.lastwave.app.ui.theme.LocalIosTheme.current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
    Spacer(
        modifier
            // Only the timeline repaints; playback must not re-record the card and artwork.
            .graphicsLayer()
            .drawWithCache {
                val strokeWidth = 3.dp.toPx()
                val inset = strokeWidth / 2f
                val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val left = inset
                val top = inset
                val right = size.width - inset
                val bottom = size.height - inset
                val radius = ((size.minDimension - strokeWidth) / 2f).coerceAtLeast(0f)
                val path = Path().apply {
                    moveTo(size.width / 2f, top)
                    lineTo(right - radius, top)
                    arcTo(Rect(right - 2f * radius, top, right, top + 2f * radius), -90f, 90f, false)
                    lineTo(right, bottom - radius)
                    arcTo(Rect(right - 2f * radius, bottom - 2f * radius, right, bottom), 0f, 90f, false)
                    lineTo(left + radius, bottom)
                    arcTo(Rect(left, bottom - 2f * radius, left + 2f * radius, bottom), 90f, 90f, false)
                    lineTo(left, top + radius)
                    arcTo(Rect(left, top, left + 2f * radius, top + 2f * radius), 180f, 90f, false)
                    close()
                }
                val measure = PathMeasure().apply { setPath(path, false) }
                val segment = Path()
                onDrawBehind {
                    drawPath(path, color.copy(alpha = 46f / 255f), style = stroke)
                    val fraction = progress.value
                    if (fraction > 0f) {
                        segment.reset()
                        measure.getSegment(0f, measure.length * fraction, segment, true)
                        drawPath(segment, color, style = stroke)
                    }
                }
            },
    )
}
