package com.lastwave.app.ui.stats

import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ListeningStatsBarChart(
    bars: List<TimelineBar>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    barColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    highlightColor: Color = MaterialTheme.colorScheme.primary,
) {
    if (bars.isEmpty()) return

    val animationProgress = remember { Animatable(0f) }
    LaunchedEffect(bars) {
        animationProgress.snapTo(0f)
        animationProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        )
    }

    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    val textMeasurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val calloutColor = MaterialTheme.colorScheme.onSurface
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    val calloutStyle = MaterialTheme.typography.labelMedium.copy(color = calloutColor, fontWeight = FontWeight.Bold)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(bars) {
                detectTapGestures { offset ->
                    val totalBars = bars.size
                    val slotWidth = size.width / totalBars
                    val idx = (offset.x / slotWidth).toInt().coerceIn(0, totalBars - 1)
                    selectedIndex = if (selectedIndex == idx) null else idx
                }
            },
    ) {
        val totalBars = bars.size
        val bottomMargin = 28.dp.toPx()
        val topMargin = 28.dp.toPx()
        val chartHeight = size.height - bottomMargin - topMargin
        val slotWidth = size.width / totalBars
        val barWidth = (slotWidth * 0.6f).coerceAtMost(48.dp.toPx())

        bars.forEachIndexed { index, item ->
            val isHighlighted = (selectedIndex == index) || (selectedIndex == null && item.isPeak)
            val barH = chartHeight * item.value * animationProgress.value
            val left = (index * slotWidth) + (slotWidth - barWidth) / 2f
            val top = topMargin + (chartHeight - barH)

            // Rounded top corners on bar
            drawRoundRect(
                color = if (isHighlighted) highlightColor else barColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )

            // Callout value text above highlighted/peak bar
            if (isHighlighted) {
                val calloutLayout = textMeasurer.measure(item.valueLabel, calloutStyle)
                val calloutLeft = (left + barWidth / 2f - calloutLayout.size.width / 2f)
                    .coerceIn(0f, (size.width - calloutLayout.size.width).coerceAtLeast(0f))
                val calloutTop = (top - calloutLayout.size.height - 6.dp.toPx()).coerceAtLeast(0f)
                drawText(
                    textMeasurer = textMeasurer,
                    text = item.valueLabel,
                    topLeft = Offset(calloutLeft, calloutTop),
                    style = calloutStyle,
                )
            }

            val labelStep = kotlin.math.ceil(totalBars / 7.0).toInt().coerceAtLeast(1)
            if (index % labelStep == 0 || selectedIndex == index) {
                val textLayout = textMeasurer.measure(item.label, labelStyle)
                val textLeft = (left + (barWidth - textLayout.size.width) / 2f)
                    .coerceIn(0f, (size.width - textLayout.size.width).coerceAtLeast(0f))
                val textTop = size.height - bottomMargin + 6.dp.toPx()
                drawText(textMeasurer = textMeasurer, text = item.label,
                    topLeft = Offset(textLeft, textTop), style = labelStyle)
            }
        }
    }
}

@Composable
fun DonutConcentrationChart(
    percentage: Int,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val animProgress = remember { Animatable(0f) }
    LaunchedEffect(percentage) {
        animProgress.snapTo(0f)
        animProgress.animateTo(
            targetValue = percentage / 100f,
            animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        )
    }

    Box(
        modifier = modifier.size(150.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val strokeWidth = 14.dp.toPx()
            val diameter = size.minDimension - strokeWidth
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

            // Background full track circle
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )

            // Highlight arc
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = 360f * animProgress.value,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${percentage}%",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp),
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.stats_top_share),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun HourlyRhythmChart(bars: List<HourlyRhythmBar>) {
    Surface(
        shape = SkinCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.stats_hourly_rhythm),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.stats_hourly_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                bars.forEach { bar ->
                    val barColor = if (bar.isPeak) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(bar.fraction)
                            .clip(SkinCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(barColor),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf("00", "06", "12", "18", "24").forEach { hourLabel ->
                    Text(
                        text = hourLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun ActivityHeatmapGrid(days: List<HeatmapDay>) {
    Surface(
        shape = SkinCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.stats_heatmap),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.stats_heatmap_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (w in 0 until 12) {
                    val weekDays = days.filter { it.weekIndex == w }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (d in 0 until 7) {
                            val day = weekDays.firstOrNull { it.dayOfWeek == d }
                            val intensity = day?.intensity ?: 0
                            val dotColor = when (intensity) {
                                0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                3 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(SkinCornerShape(4.dp))
                                    .background(dotColor),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.stats_less),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                listOf(0, 1, 2, 3, 4).forEach { level ->
                    val color = when (level) {
                        0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        3 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .size(10.dp)
                            .clip(SkinCornerShape(2.dp))
                            .background(color),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.stats_more),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
