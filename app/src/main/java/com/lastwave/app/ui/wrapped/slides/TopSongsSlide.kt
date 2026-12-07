package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.data.WrappedTrack
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

private val CascadeEase = CubicBezierEasing(0.15f, 0.8f, 0.25f, 1f)

@Composable
fun TopSongsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val hero = stats.songs.firstOrNull() ?: return
    val rest = stats.songs.drop(1)
    val density = LocalDensity.current
    val heroRisePx = with(density) { 20.dp.toPx() }
    val slideOffsetPx = with(density) { 80.dp.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowPhaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 20_000L, ambientAnimated))
            val glowPhaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 24_000L, ambientAnimated))

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x7A1D4ED8), Color(0x47312E81), Color.Transparent),
                    center = Offset(size.width * (0.90f - 0.16f * glowPhaseA), size.height * (0.08f + 0.14f * glowPhaseA)),
                    radius = size.maxDimension * 0.50f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x42818CF8), Color(0x291D4ED8), Color.Transparent),
                    center = Offset(size.width * (0.10f + 0.18f * glowPhaseB), size.height * (0.52f - 0.14f * glowPhaseB)),
                    radius = size.maxDimension * 0.45f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x570B1033),
                    0.42f to Color(0x140B1033),
                    1.0f to Color(0xD60B1033),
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
            // Hero #01 centerpiece: rotation-safe outer padding keeps +3 deg tilt intact while Row alpha < 1f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val hp = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 800L, CascadeEase, animated = animated)
                        alpha = hp
                        translationY = (1f - hp) * heroRisePx
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(1.dp)
                                .background(WrappedColors.UltramarinePeriwinkle),
                        )
                        Text(
                            text = "PEAK ROTATION",
                            style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                            color = WrappedColors.UltramarineIce,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = hero.title,
                        style = WrappedType.displayXlMobile,
                        color = WrappedColors.UltramarineIce,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hero.artist,
                        style = WrappedType.titleMd,
                        color = WrappedColors.UltramarinePeriwinkle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${stats.year} CHART NO. 1",
                        style = WrappedType.monoSm.copy(fontFeatureSettings = "tnum"),
                        color = WrappedColors.UltramarineIce.copy(alpha = 0.7f),
                    )
                }

                // Padding creates rotation-safe space so +3 deg rotated corners never clip against Row saveLayer
                Box(
                    modifier = Modifier
                        .weight(0.95f)
                        .padding(top = 22.dp, start = 8.dp, end = 8.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = "01",
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = PlayfairDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            fontSize = 54.sp,
                            letterSpacing = (-2).sp,
                        ),
                        color = WrappedColors.UltramarineIce,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-6).dp, y = (-26).dp)
                            .zIndex(2f),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .graphicsLayer {
                                rotationZ = 3f
                                shadowElevation = 20.dp.toPx()
                                shape = RectangleShape
                                clip = true
                            }
                            .border(1.dp, WrappedColors.UltramarineIce.copy(alpha = 0.3f)),
                    ) {
                        WrappedTrackArtwork(
                            track = hero,
                            contentDescription = "${hero.title} cover",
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
                                            WrappedColors.UltramarineDeep.copy(alpha = 0.6f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Alternating zig-zag cascade for ranks 02..05 (800ms + 220ms stagger, 650ms each)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rest.forEachIndexed { idx, track ->
                    val rankIdx = idx + 1
                    val isRight = rankIdx % 2 == 0
                    val delayMs = 800L + idx * 220L
                    val startOffset = if (isRight) slideOffsetPx else -slideOffsetPx
                    CascadeTrackRow(
                        track = track,
                        orderLabel = WrappedMockData.slideOrder(rankIdx),
                        isRight = isRight,
                        modifier = Modifier.graphicsLayer {
                            val rp = WrappedTimeMath.finiteProgress(
                                elapsedMsProvider(),
                                650L,
                                CascadeEase,
                                delayMs = delayMs,
                                animated = animated,
                            )
                            alpha = rp
                            translationX = (1f - rp) * startOffset
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CascadeTrackRow(
    track: WrappedTrack,
    orderLabel: String,
    isRight: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = if (isRight) 28.dp else 0.dp,
                end = if (isRight) 0.dp else 28.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isRight) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(54.dp)
                    .background(WrappedColors.UltramarinePeriwinkle),
            )
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer {
                        rotationZ = -2f
                        shape = RectangleShape
                        clip = true
                    }
                    .border(1.dp, WrappedColors.UltramarineIce.copy(alpha = 0.25f)),
            ) {
                WrappedTrackArtwork(
                    track = track,
                    contentDescription = "${track.title} cover",
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
        }

        if (isRight) {
            Text(
                text = orderLabel,
                style = WrappedType.displayMdMobile.copy(fontStyle = FontStyle.Italic),
                color = WrappedColors.UltramarinePeriwinkle,
            )
            Spacer(Modifier.width(12.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = if (isRight) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = WrappedType.titleLg.copy(fontFamily = PlayfairDisplayFont, lineHeight = 20.sp),
                color = WrappedColors.UltramarineIce,
                textAlign = if (isRight) TextAlign.End else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = WrappedType.monoSm,
                color = WrappedColors.UltramarineIce.copy(alpha = 0.7f),
                textAlign = if (isRight) TextAlign.End else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!isRight) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = orderLabel,
                style = WrappedType.displayMdMobile.copy(fontStyle = FontStyle.Italic),
                color = WrappedColors.UltramarinePeriwinkle,
            )
        }

        if (isRight) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer {
                        rotationZ = 2f
                        shape = RectangleShape
                        clip = true
                    }
                    .border(1.dp, WrappedColors.UltramarineIce.copy(alpha = 0.25f)),
            ) {
                WrappedTrackArtwork(
                    track = track,
                    contentDescription = "${track.title} cover",
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(54.dp)
                    .background(WrappedColors.UltramarinePeriwinkle),
            )
        }
    }
}
