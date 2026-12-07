package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

@Composable
fun MostPlayedSongSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val song = stats.songs.firstOrNull() ?: return
    val density = LocalDensity.current
    val sleeveSizeDp = 196.dp
    val sleeveSizePx = with(density) { sleeveSizeDp.toPx() }
    val rotationSafeSideDp = with(density) {
        (WrappedTimeMath.rotatedSquareBoundingSide(sleeveSizePx, -15f) + 32.dp.toPx()).toDp()
    }

    Box(modifier = modifier.fillMaxSize()) {
        // After Hours atmospheric lighting + scrim
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowPhaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 20_000L, ambientAnimated))
            val glowPhaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 24_000L, ambientAnimated))

            val ax = size.width * (0.42f + 0.18f * glowPhaseA)
            val ay = size.height * (0.14f + 0.12f * glowPhaseA)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x6BDC6540), Color(0x578C252B), Color.Transparent),
                    center = Offset(ax, ay),
                    radius = size.maxDimension * 0.45f,
                ),
            )
            val bx = size.width * (0.90f - 0.20f * glowPhaseB)
            val by = size.height * (0.36f - 0.14f * glowPhaseB)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x3DF29B58), Color(0x52251323), Color.Transparent),
                    center = Offset(bx, by),
                    radius = size.maxDimension * 0.42f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x478C252B),
                    0.40f to Color(0x38251323),
                    0.76f to Color(0xDB090E19),
                    1.0f to Color(0xF5090E19),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "EDITION NO. 01",
                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                    color = WrappedColors.SupernovaChampagne,
                )
                Text(
                    text = "${song.plays} PLAYS",
                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                    color = WrappedColors.IridescentSilver,
                )
            }

            Spacer(Modifier.height(16.dp))

            // Generous unclipped stage larger than rotated boundingSide (196*(cos15+sin15)=240dp)
            // + vinyl extraction (+74.5dp) so alpha<1f saveLayer never slices rotated sleeve corners.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(276.dp)
                    .graphicsLayer {
                        val ap = WrappedTimeMath.finiteProgress(
                            elapsedMsProvider(),
                            1000L,
                            WrappedMotionSpec.EditorialEaseOut,
                            animated = animated,
                        )
                        alpha = ap
                        translationX = (1f - ap) * (-0.36f * sleeveSizePx)
                        translationY = (1f - ap) * (0.48f * sleeveSizePx)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = rotationSafeSideDp + 90.dp, height = rotationSafeSideDp)
                        .graphicsLayer { rotationZ = -15f },
                    contentAlignment = Alignment.Center,
                ) {
                    // Layer 1: Extracting & clockwise-spinning vinyl disc along tilted sleeve axis
                    Box(
                        modifier = Modifier
                            .size(sleeveSizeDp)
                            .padding(2.dp)
                            .graphicsLayer {
                                val extractT = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    1400L,
                                    WrappedMotionSpec.EditorialEaseOut,
                                    delayMs = 850L,
                                    animated = animated,
                                )
                                translationX = extractT * 0.38f * sleeveSizePx
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    shadowElevation = 18.dp.toPx()
                                    shape = CircleShape
                                    clip = true
                                    rotationZ = WrappedTimeMath.linearLoopPhase(
                                        elapsedMsProvider(),
                                        5_000L,
                                        delayMs = 1950L,
                                        animated = ambientAnimated,
                                    ) * 360f
                                }
                                .border(1.dp, WrappedColors.IridescentPlatinum.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(color = Color(0xFF090C18))
                                val maxR = size.minDimension / 2f
                                var r = maxR * 0.44f
                                val step = 4.5f
                                while (r < maxR - 2f) {
                                    drawCircle(
                                        color = Color(0xFF1C1F2A),
                                        radius = r,
                                        style = Stroke(width = 1.5f),
                                    )
                                    r += step
                                }
                                drawCircle(
                                    brush = Brush.sweepGradient(
                                        0.00f to Color.Transparent,
                                        0.06f to Color(0x1AFFF1DB),
                                        0.10f to Color(0x0DF29B58),
                                        0.17f to Color.Transparent,
                                        0.50f to Color.Transparent,
                                        0.56f to Color(0x14FFF1DB),
                                        0.61f to Color(0x0ADC6540),
                                        0.68f to Color.Transparent,
                                        1.00f to Color.Transparent,
                                    ),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(74.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFD93F1D), Color(0xFFF97316)),
                                        ),
                                    )
                                    .border(1.dp, WrappedColors.SupernovaChampagne.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 6.dp)
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(WrappedColors.SupernovaChampagne.copy(alpha = 0.6f)),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(WrappedColors.LunarObsidian),
                                )
                            }
                        }
                    }

                    // Layer 2: Stationary square album sleeve centered cleanly inside rotation-safe frame
                    Box(
                        modifier = Modifier
                            .size(sleeveSizeDp)
                            .graphicsLayer {
                                shadowElevation = 24.dp.toPx()
                                shape = RoundedCornerShape(2.dp)
                                clip = true
                            }
                            .background(WrappedColors.LunarObsidian)
                            .border(1.dp, WrappedColors.IridescentPlatinum.copy(alpha = 0.25f), RoundedCornerShape(2.dp)),
                    ) {
                        WrappedTrackArtwork(
                            track = song,
                            contentDescription = "${song.title} album artwork",
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Transparent,
                                            WrappedColors.LunarObsidian.copy(alpha = 0.65f),
                                        ),
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(12.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, WrappedColors.LunarObsidian.copy(alpha = 0.7f)),
                                    ),
                                ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Coordinated metadata reveal driven by shared elapsed clock
            val metaRisePx = with(density) { 10.dp.toPx() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val mp = WrappedTimeMath.finiteProgress(
                            elapsedMsProvider(),
                            650L,
                            WrappedMotionSpec.EditorialEaseOut,
                            delayMs = 2100L,
                            animated = animated,
                        )
                        alpha = mp
                        translationY = (1f - mp) * metaRisePx
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = song.title,
                            style = WrappedType.displayXlMobile,
                            color = WrappedColors.IridescentPlatinum,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = song.artist,
                            style = WrappedType.titleLg,
                            color = WrappedColors.SupernovaChampagne,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = song.plays.toString(),
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = PlayfairDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 54.sp,
                            lineHeight = 56.sp,
                            letterSpacing = (-1.8).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = WrappedColors.SupernovaChampagne,
                    )
                }
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
                Text(
                    text = stats.topSongCaption,
                    style = WrappedType.bodyMd,
                    color = WrappedColors.IridescentSilver,
                )
            }
        }
    }
}
