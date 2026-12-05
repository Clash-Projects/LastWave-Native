package com.lastwave.app.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.local.SeekbarStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ExpressiveProgressTrack(
    style: SeekbarStyle,
    fraction: () -> Float,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val progress = fraction().coerceIn(0f, 1f)
        val center = size.height / 2f
        val thumbRadius = 10.dp.toPx()
        val available = (size.width - thumbRadius * 2).coerceAtLeast(0f)
        val thumbX = thumbRadius + available * progress
        fun rail(color: Color) {
            when (style) {
                SeekbarStyle.SCALLOP -> {
                    val wave = Path()
                    var position = thumbRadius
                    while (position <= size.width - thumbRadius) {
                        val vertical = center + sin((position - thumbRadius) / 24.dp.toPx() * PI * 2).toFloat() * 4.dp.toPx()
                        if (position == thumbRadius) wave.moveTo(position, vertical) else wave.lineTo(position, vertical)
                        position += 1.dp.toPx()
                    }
                    drawPath(wave, color, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
                }
                SeekbarStyle.SEGMENTS -> {
                    val count = (available / 14.dp.toPx()).toInt().coerceAtLeast(1)
                    val step = available / count
                    repeat(count) { index ->
                        drawRoundRect(color, Offset(thumbRadius + index * step, center - 5.dp.toPx()),
                            Size((step - 3.dp.toPx()).coerceAtLeast(1f), 10.dp.toPx()), CornerRadius(4.dp.toPx()))
                    }
                }
                else -> {
                    val count = (available / 12.dp.toPx()).toInt().coerceAtLeast(1)
                    repeat(count + 1) { index ->
                        drawCircle(color, if (index % 3 == 0) 4.dp.toPx() else 2.5.dp.toPx(),
                            Offset(thumbRadius + available * index / count, center))
                    }
                }
            }
        }
        rail(secondaryColor.copy(alpha = 0.28f))
        clipRect(right = thumbX) { rail(primaryColor) }
        if (style == SeekbarStyle.SCALLOP) {
            val flower = Path()
            repeat(96) { point ->
                val angle = point * PI * 2 / 96
                val radius = thumbRadius * (0.88f + 0.12f * cos(angle * 8).toFloat())
                val horizontal = thumbX + cos(angle).toFloat() * radius
                val vertical = center + sin(angle).toFloat() * radius
                if (point == 0) flower.moveTo(horizontal, vertical) else flower.lineTo(horizontal, vertical)
            }
            flower.close()
            drawPath(flower, primaryColor)
        } else if (style == SeekbarStyle.SEGMENTS) {
            drawRoundRect(primaryColor, Offset(thumbX - 3.dp.toPx(), center - 16.dp.toPx()),
                Size(6.dp.toPx(), 32.dp.toPx()), CornerRadius(3.dp.toPx()))
        } else {
            drawCircle(primaryColor, thumbRadius, Offset(thumbX, center))
            drawCircle(secondaryColor, 3.dp.toPx(), Offset(thumbX, center))
        }
    }
}
