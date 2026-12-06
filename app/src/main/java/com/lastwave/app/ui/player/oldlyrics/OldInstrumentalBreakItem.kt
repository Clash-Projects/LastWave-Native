package com.lastwave.app.ui.player.oldlyrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.rememberAmbientFloat

/**
 * Instrumental break icon: music-note filled bottom-to-top over the instrumental gap.
 */
@Composable
fun InstrumentalBreakItem(
    durationMs: Long,
    currentPositionMs: () -> Long,
    startTimeMs: Long,
    textColor: Color,
    inactiveAlpha: Float,
    drawOutline: Boolean = false,
    useBreathingPulse: Boolean = false,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val musicNotePath = remember {
        PathParser()
            .parsePathString(
                "M10 21q-1.65 0-2.825-1.175T6 17t1.175-2.825T10 13q.575 0 1.063.138t.937.412V4" +
                "q0-.425.288-.712T13 3h4q.425 0 .713.288T18 4v2q0 .425-.288.713T17 7h-3v10" +
                "q0 1.65-1.175 2.825T10 21"
            )
            .toPath()
    }

    // Position and pulse are read in draw/layer lambdas: read here, every
    // instrumental row recomposed on every lyrics frame.
    val pulse = if (useBreathingPulse && isActive && isPlaying) {
        rememberAmbientFloat(
            initialValue = 1.0f,
            targetValue = 0.90f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulseScale",
        )
    } else {
        null
    }

    Canvas(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                val scale = pulse?.value ?: 1f
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            }
    ) {
        val scaleX = size.width / 24f
        val scaleY = size.height / 24f
        val pivot = Offset.Zero

        withTransform(
            transformBlock = { scale(scaleX, scaleY, pivot) },
        ) {
            val drawStyle = if (drawOutline) Stroke(width = 1.5f) else Fill
            drawPath(path = musicNotePath, color = textColor.copy(alpha = inactiveAlpha), style = drawStyle)
        }

        val fillFraction = if (durationMs <= 0L) 0f else
            ((currentPositionMs() - startTimeMs).toFloat() / durationMs).coerceIn(0f, 1f)
        if (fillFraction > 0f) {
            val clipTop = size.height * (1f - fillFraction)
            clipRect(
                left = 0f,
                top = clipTop,
                right = size.width,
                bottom = size.height,
            ) {
                withTransform(
                    transformBlock = { scale(scaleX, scaleY, pivot) },
                ) {
                    drawPath(path = musicNotePath, color = textColor)
                }
            }
        }
    }
}
