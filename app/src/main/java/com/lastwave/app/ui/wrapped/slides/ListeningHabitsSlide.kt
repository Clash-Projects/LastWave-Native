package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedStats
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ListeningHabitsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val habits = stats.habits
    val peakHour = ((habits.peakHour24 % 24) + 24) % 24

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val dial = (maxWidth * 0.74f).coerceIn(230.dp, 300.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                IndexMark(
                    index = 6,
                    label = "Rhythm",
                    trailing = habits.tag,
                    clock = elapsedMsProvider,
                    animated = animated,
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
                )
                Rise(elapsedMsProvider, animated, delayMs = 160L) {
                    Text(text = habits.headline, style = PrismType.headline(28.sp))
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(dial + 36.dp),
                contentAlignment = Alignment.Center,
            ) {
                HourDial(
                    peakHour = peakHour,
                    animated = animated,
                    ambientAnimated = ambientAnimated,
                    elapsedMsProvider = elapsedMsProvider,
                    ambientElapsedMsProvider = ambientElapsedMsProvider,
                    modifier = Modifier.size(dial),
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 1300L),
                ) {
                    Text(
                        text = habits.peakHourLabel,
                        style = PrismType.numeral(52.sp),
                        maxLines = 1,
                        modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 2_000L),
                    )
                    Text(text = "PEAK HOUR", style = PrismType.mono.copy(color = Prism.Cyan))
                }
                // Cardinal hour marks sit just outside the bezel.
                Text("00", style = PrismType.mono, modifier = Modifier.align(Alignment.TopCenter))
                Text("12", style = PrismType.mono, modifier = Modifier.align(Alignment.BottomCenter))
                Text("18", style = PrismType.mono, modifier = Modifier.align(Alignment.CenterStart))
                Text("06", style = PrismType.mono, modifier = Modifier.align(Alignment.CenterEnd))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HabitModule("Most active month", habits.activeMonth, 1500L, animated, elapsedMsProvider, Modifier.weight(1f))
                HabitModule("Longest streak", habits.longestStreak, 1620L, animated, elapsedMsProvider, Modifier.weight(1f))
            }
        }
    }
}

/** 24-hour instrument dial: 00 at the top, clockwise, the hand sweeps to the peak hour. */
@Composable
private fun HourDial(
    peakHour: Int,
    animated: Boolean,
    ambientAnimated: Boolean,
    elapsedMsProvider: () -> Long,
    ambientElapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier.graphicsLayer {
            val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1200L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
            alpha = p
            scaleX = 0.9f + 0.1f * p
            scaleY = 0.9f + 0.1f * p
        },
    ) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        val sweep = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1600L, WrappedMotionSpec.EditorialEaseOut, delayMs = 400L, animated = animated)
        val peakDeg = peakHour * 15f - 90f
        val handDeg = -90f + (peakDeg + 90f) * sweep

        // Chrome bezel.
        drawCircle(
            Brush.sweepGradient(
                listOf(Color(0xFFFFFFFF), Color(0xFF7F889B), Color(0xFFE6EAF2), Color(0xFF5B6374), Color(0xFFFFFFFF)),
                center = c,
            ),
            radius = r - 1.dp.toPx(),
            center = c,
            style = Stroke(1.4.dp.toPx()),
            alpha = 0.7f,
        )
        // Glass face.
        drawCircle(
            Brush.radialGradient(listOf(Color(0x14FFFFFF), Color(0x0506070D), Color(0x2606070D)), center = c, radius = r),
            radius = r - 2.dp.toPx(),
            center = c,
        )

        // Peak sector glow: the hour the year leaned into.
        drawArc(
            Brush.sweepGradient(listOf(Prism.Cyan.copy(alpha = 0f), Prism.Cyan.copy(alpha = 0.35f), Prism.Ultraviolet.copy(alpha = 0f)), center = c),
            startAngle = peakDeg - 22f,
            sweepAngle = 44f,
            useCenter = true,
            topLeft = Offset(c.x - r * 0.92f, c.y - r * 0.92f),
            size = Size(r * 1.84f, r * 1.84f),
            alpha = sweep,
        )

        // 96 ticks: quarter hours, hours, and six-hour majors.
        for (i in 0 until 96) {
            val deg = i * 3.75f - 90f
            val rad = Math.toRadians(deg.toDouble())
            val major = i % 24 == 0
            val hour = i % 4 == 0
            val len = when {
                major -> 14.dp.toPx()
                hour -> 8.dp.toPx()
                else -> 3.dp.toPx()
            }
            val outer = r - 6.dp.toPx()
            val near = kotlin.math.abs(((i / 4f) - peakHour + 36f) % 24f - 12f) < 0.6f
            drawLine(
                color = if (near) Prism.Cyan else Color.White.copy(alpha = if (hour) 0.45f else 0.16f),
                start = Offset(c.x + (outer * cos(rad)).toFloat(), c.y + (outer * sin(rad)).toFloat()),
                end = Offset(c.x + ((outer - len) * cos(rad)).toFloat(), c.y + ((outer - len) * sin(rad)).toFloat()),
                strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Butt,
            )
        }

        // Slow counter-rotating calibration ring.
        val spin = WrappedTimeMath.linearLoopPhase(ambientElapsedMsProvider(), 40_000L, animated = ambientAnimated) * 360f
        rotate(-spin, c) {
            drawCircle(
                Color.White.copy(alpha = 0.14f),
                radius = r * 0.66f,
                center = c,
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))),
            )
        }

        // Hand: chrome needle with a cyan tip.
        val hr = Math.toRadians(handDeg.toDouble())
        val tip = Offset(c.x + (r * 0.80f * cos(hr)).toFloat(), c.y + (r * 0.80f * sin(hr)).toFloat())
        val tail = Offset(c.x - (r * 0.10f * cos(hr)).toFloat(), c.y - (r * 0.10f * sin(hr)).toFloat())
        drawLine(Brush.linearGradient(listOf(Color(0x33FFFFFF), Color.White), start = tail, end = tip), tail, tip, strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Prism.Cyan.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = tip)
        drawCircle(Prism.Cyan, radius = 3.dp.toPx(), center = tip)
        drawCircle(Color.White, radius = 2.5.dp.toPx(), center = c)
    }
}

@Composable
private fun HabitModule(
    label: String,
    value: String,
    delayMs: Long,
    animated: Boolean,
    elapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .prismReveal(elapsedMsProvider, animated, delayMs = delayMs)
            .prismGlass()
            .glassSweep(elapsedMsProvider, animated, delayMs = delayMs + 250L)
            .padding(14.dp),
    ) {
        Text(text = label.uppercase(), style = PrismType.mono, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Text(text = value.uppercase(), style = PrismType.sculpt(26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
