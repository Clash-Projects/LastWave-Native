package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.LayeredShadowRollingNumber
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.FrauncesFont
import com.lastwave.app.ui.wrapped.theme.SpaceMonoFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

@Composable
fun ListeningTimeSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val density = LocalDensity.current
        val circleSizeDp = (maxWidth * 0.72f).coerceIn(250.dp, 300.dp)
        val squareSizeDp = (maxWidth * 0.64f).coerceIn(224.dp, 268.dp)
        val circlePx = with(density) { circleSizeDp.toPx() }
        val squarePx = with(density) { squareSizeDp.toPx() }
        val heroFontSp = (maxWidth.value * 0.205f).coerceIn(60f, 82f).sp

        // Emerald Silk depth layers driven by pausable ambient clock
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val blobPhaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 21_000L, ambientAnimated))
            val blobPhaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 24_000L, ambientAnimated))

            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x52022C22),
                    0.46f to Color(0x1A047857),
                    1.0f to Color(0x73022C22),
                ),
            )
            val ax = size.width * (0.80f - blobPhaseA * 0.14f)
            val ay = size.height * (0.16f + blobPhaseA * 0.12f)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x3DB5DF8E), Color(0x2E7ACDB1), Color.Transparent),
                    center = Offset(ax, ay),
                    radius = size.maxDimension * (0.50f + 0.05f * blobPhaseA),
                ),
            )
            val bx = size.width * (0.84f - blobPhaseB * 0.18f)
            val by = size.height * (0.82f - blobPhaseB * 0.14f)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x52147E70), Color(0x2E047857), Color.Transparent),
                    center = Offset(bx, by),
                    radius = size.maxDimension * (0.48f + 0.06f * blobPhaseB),
                ),
            )
        }

        // Geometric Layer 1: Upper-right cropped circle
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 76.dp, y = 92.dp)
                .size(circleSizeDp)
                .graphicsLayer {
                    val t = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 800L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
                    alpha = t
                    translationX = (1f - t) * (1.15f * circlePx)
                    translationY = (1f - t) * (-1.45f * circlePx)
                }
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            WrappedColors.SilkCeladon.copy(alpha = 0.88f),
                            WrappedColors.SilkJade.copy(alpha = 0.68f),
                            WrappedColors.SilkEmerald.copy(alpha = 0.38f),
                        ),
                    ),
                ),
        )

        // Geometric Layer 2: Lower-left tilted square (-12 deg)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-62).dp, y = (-122).dp)
                .size(squareSizeDp)
                .graphicsLayer {
                    val t = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 800L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
                    alpha = t
                    rotationZ = -12f
                    translationX = (1f - t) * (-1.25f * squarePx)
                    translationY = (1f - t) * (1.70f * squarePx)
                }
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            WrappedColors.SilkJade.copy(alpha = 0.28f),
                            WrappedColors.SilkEmerald.copy(alpha = 0.78f),
                            Color(0xB8047857),
                        ),
                    ),
                )
                .border(1.dp, WrappedColors.SilkJade.copy(alpha = 0.34f)),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(1.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stats.listeningTimeHeadline,
                    style = TextStyleEditorialFraunces(),
                    color = WrappedColors.SilkIvory,
                    modifier = Modifier.widthIn(max = 310.dp),
                )

                Column(
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .graphicsLayer { rotationZ = -3f },
                    horizontalAlignment = Alignment.Start,
                ) {
                    LayeredShadowRollingNumber(
                        value = stats.minutes,
                        textStyle = WrappedType.displayXlMobile.copy(
                            fontFamily = FrauncesFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = heroFontSp,
                            letterSpacing = (-1.8).sp,
                        ),
                        foregroundColor = WrappedColors.SilkIvory,
                        shadowColor = WrappedColors.SilkJade.copy(alpha = 0.38f),
                        animated = animated,
                        durationMs = 1800,
                        delayMs = 250,
                        staggerMs = 40,
                        turns = 1,
                        shadowOffsetDp = 5.dp,
                        elapsedMsProvider = elapsedMsProvider,
                    )

                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .background(WrappedColors.SilkCeladon)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "MINUTES LISTENED",
                            style = WrappedType.monoSm.copy(
                                fontFamily = SpaceMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 1.6.sp,
                            ),
                            color = WrappedColors.SilkTeal,
                        )
                    }
                }

                Text(
                    text = stats.daysEquivText,
                    style = WrappedType.monoSm.copy(
                        fontFamily = SpaceMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    ),
                    color = WrappedColors.SilkJade,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (stats.hasEstimatedDuration) {
                    Text(
                        text = "INCLUDES ESTIMATED TRACK LENGTHS",
                        style = WrappedType.monoSm.copy(
                            fontFamily = SpaceMonoFont,
                            fontSize = 10.sp,
                            letterSpacing = 1.0.sp,
                        ),
                        color = WrappedColors.SilkJade.copy(alpha = 0.72f),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                HorizontalDivider(color = WrappedColors.SilkJade.copy(alpha = 0.35f))
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FooterStatCounter(
                        value = stats.uniqueTracks,
                        label = "UNIQUE TRACKS",
                        valueColor = WrappedColors.SilkIvory,
                        delayMs = 1700,
                        animated = animated,
                        elapsedMsProvider = elapsedMsProvider,
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        color = WrappedColors.SilkJade.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxHeight(),
                    )
                    FooterStatCounter(
                        value = stats.uniqueArtists,
                        label = "ARTISTS",
                        valueColor = WrappedColors.SilkIvory,
                        delayMs = 1820,
                        animated = animated,
                        elapsedMsProvider = elapsedMsProvider,
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        color = WrappedColors.SilkJade.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxHeight(),
                    )
                    FooterStatCounter(
                        value = stats.activeDays,
                        label = "ACTIVE DAYS",
                        valueColor = WrappedColors.SilkCeladon,
                        delayMs = 1940,
                        animated = animated,
                        elapsedMsProvider = elapsedMsProvider,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun TextStyleEditorialFraunces() = androidx.compose.ui.text.TextStyle(
    fontFamily = FrauncesFont,
    fontStyle = FontStyle.Italic,
    fontWeight = FontWeight.Normal,
    fontSize = 24.sp,
    lineHeight = 31.sp,
)

@Composable
private fun FooterStatCounter(
    value: Int,
    label: String,
    valueColor: Color,
    delayMs: Int,
    animated: Boolean,
    elapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RollingNumber(
            value = value,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = FrauncesFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
            ),
            color = valueColor,
            animated = animated,
            durationMs = 700,
            delayMs = delayMs,
            staggerMs = 35,
            turns = 1,
            elapsedMsProvider = elapsedMsProvider,
        )
        Text(
            text = label,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = SpaceMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
            ),
            color = WrappedColors.SilkJade,
        )
    }
}
