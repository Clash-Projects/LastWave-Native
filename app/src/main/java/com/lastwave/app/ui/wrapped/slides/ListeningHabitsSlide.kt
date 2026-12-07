package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

private val HandSweepEase = CubicBezierEasing(0.15f, 0.85f, 0.2f, 1f)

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
    val finalAngleDeg = WrappedMockData.computeClockHandAngleDeg(habits.peakHour24)
    val startAngleDeg = if (finalAngleDeg < 0f) 360f else finalAngleDeg + 360f

    Box(modifier = modifier.fillMaxSize()) {
        // Golden hour atmospheric lighting
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowPhaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 21_000L, ambientAnimated))
            val glowPhaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 25_000L, ambientAnimated))

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x57D97706), Color(0x3D78350F), Color.Transparent),
                    center = Offset(size.width * (0.42f + 0.18f * glowPhaseA), size.height * (0.20f + 0.14f * glowPhaseA)),
                    radius = size.maxDimension * 0.50f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x24FEF3C7), Color(0x3878350F), Color.Transparent),
                    center = Offset(size.width * (0.94f - 0.20f * glowPhaseB), size.height * (0.86f - 0.14f * glowPhaseB)),
                    radius = size.maxDimension * 0.45f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xBD090C18),
                    0.46f to Color(0x2978350F),
                    1.00f to Color(0xE0090C18),
                ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = habits.tag.uppercase(),
                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                    color = WrappedColors.GoldenChampagne,
                )
                Text(
                    text = habits.headline,
                    style = WrappedType.displayLgMobile,
                    color = WrappedColors.IridescentPlatinum,
                )
            }

            // 24-Hour Orbital Clock Assembly (expands from center, rings spin CW, hand sweeps CCW)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(288.dp)
                        .graphicsLayer {
                            val expandT = WrappedTimeMath.finiteProgress(
                                elapsedMsProvider(),
                                1700L,
                                WrappedMotionSpec.EditorialEaseOut,
                                animated = animated,
                            )
                            val s = 0.005f + 0.995f * expandT
                            alpha = expandT
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val unit = size.minDimension / 320f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val ambT = ambientElapsedMsProvider()
                        val t = elapsedMsProvider()

                        val outerRingDeg = WrappedTimeMath.linearLoopPhase(ambT, 24_000L, animated = ambientAnimated) * 360f
                        val innerRingDeg = WrappedTimeMath.linearLoopPhase(ambT, 39_000L, animated = ambientAnimated) * 360f
                        val sweepT = WrappedTimeMath.finiteProgress(t, 2100L, HandSweepEase, animated = animated)
                        val currentHandDeg = startAngleDeg + (finalAngleDeg - startAngleDeg) * sweepT

                        rotate(degrees = outerRingDeg, pivot = center) {
                            drawCircle(
                                color = WrappedColors.GoldenChampagne.copy(alpha = 0.18f),
                                radius = 136f * unit,
                                center = center,
                                style = Stroke(
                                    width = 1f * unit,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * unit, 6f * unit)),
                                ),
                            )
                        }

                        rotate(degrees = innerRingDeg, pivot = center) {
                            drawCircle(
                                color = WrappedColors.GoldenGold.copy(alpha = 0.45f),
                                radius = 102f * unit,
                                center = center,
                                style = Stroke(
                                    width = 1.5f * unit,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(220f * unit, 90f * unit), phase = 40f * unit),
                                ),
                            )
                            drawCircle(
                                color = WrappedColors.GoldenChampagne.copy(alpha = 0.25f),
                                radius = 68f * unit,
                                center = center,
                                style = Stroke(width = 0.75f * unit),
                            )
                        }

                        rotate(degrees = currentHandDeg, pivot = center) {
                            val tip = Offset(center.x, center.y - 136f * unit)
                            drawLine(
                                color = WrappedColors.GoldenChampagne,
                                start = center,
                                end = tip,
                                strokeWidth = 1.5f * unit,
                            )
                            drawCircle(
                                color = WrappedColors.GoldenChampagne,
                                radius = 6f * unit,
                                center = tip,
                            )
                            drawCircle(
                                color = WrappedColors.GoldenGold,
                                radius = 14f * unit,
                                center = tip,
                                style = Stroke(width = 1.25f * unit),
                            )
                        }
                    }

                    // Cardinal 24h markers
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    1000L,
                                    EaseOut,
                                    delayMs = 800L,
                                    animated = animated,
                                )
                            },
                    ) {
                        Text(
                            text = "00:00",
                            style = WrappedType.monoSm.copy(fontSize = 10.sp),
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.6f),
                            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-10).dp),
                        )
                        Text(
                            text = "06:00",
                            style = WrappedType.monoSm.copy(fontSize = 10.sp),
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.45f),
                            modifier = Modifier.align(Alignment.CenterEnd).offset(x = 12.dp),
                        )
                        Text(
                            text = "12:00",
                            style = WrappedType.monoSm.copy(fontSize = 10.sp),
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.45f),
                            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 10.dp),
                        )
                        Text(
                            text = "18:00",
                            style = WrappedType.monoSm.copy(fontSize = 10.sp),
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.45f),
                            modifier = Modifier.align(Alignment.CenterStart).offset(x = (-12).dp),
                        )
                    }

                    // Center Peak Hour Readout
                    Column(
                        modifier = Modifier.graphicsLayer {
                            alpha = WrappedTimeMath.finiteProgress(
                                elapsedMsProvider(),
                                800L,
                                EaseOut,
                                delayMs = 1300L,
                                animated = animated,
                            )
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = habits.peakHourLabel,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = PlayfairDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 40.sp,
                                lineHeight = 44.sp,
                            ),
                            color = WrappedColors.IridescentPlatinum,
                        )
                        Text(
                            text = "PEAK HOUR",
                            style = WrappedType.monoSm.copy(fontSize = 10.sp, letterSpacing = 1.8.sp),
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            // Asymmetric Rhythm Metrics
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = WrappedTimeMath.finiteProgress(
                            elapsedMsProvider(),
                            600L,
                            EaseOut,
                            delayMs = 1900L,
                            animated = animated,
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                HorizontalDivider(color = WrappedColors.GoldenChampagne.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "MOST ACTIVE MONTH",
                            style = WrappedType.monoSm,
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.75f),
                        )
                        Text(
                            text = habits.activeMonth,
                            style = WrappedType.displayMdMobile,
                            color = WrappedColors.IridescentPlatinum,
                        )
                    }
                    VerticalDivider(
                        color = WrappedColors.GoldenChampagne.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxHeight(),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "LONGEST STREAK",
                            style = WrappedType.monoSm,
                            color = WrappedColors.GoldenChampagne.copy(alpha = 0.75f),
                        )
                        Text(
                            text = habits.longestStreak,
                            style = WrappedType.displayMdMobile.copy(fontFeatureSettings = "tnum"),
                            color = WrappedColors.GoldenChampagne,
                        )
                    }
                }
            }
        }
    }
}
