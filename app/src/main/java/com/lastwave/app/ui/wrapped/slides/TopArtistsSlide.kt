package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.WrappedArtistPortrait
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

private data class CollagePlacement(
    val dx: Dp,
    val dy: Dp,
    val endRot: Float,
    val xDp: Dp,
    val yDp: Dp,
    val wDp: Dp,
    val hDp: Dp,
    val zIndex: Float,
    val borderAlpha: Float,
    val isHero: Boolean = false,
)

private val CollagePlacements = listOf(
    CollagePlacement(dx = (-90).dp, dy = (-70).dp, endRot = -2f, xDp = 0.dp, yDp = 12.dp, wDp = 196.dp, hDp = 258.dp, zIndex = 2f, borderAlpha = 0.48f, isHero = true),
    CollagePlacement(dx = 80.dp, dy = (-70).dp, endRot = 2f, xDp = 188.dp, yDp = 0.dp, wDp = 144.dp, hDp = 158.dp, zIndex = 3f, borderAlpha = 0.28f),
    CollagePlacement(dx = 90.dp, dy = 0.dp, endRot = -1f, xDp = 190.dp, yDp = 170.dp, wDp = 138.dp, hDp = 156.dp, zIndex = 1f, borderAlpha = 0.28f),
    CollagePlacement(dx = (-90).dp, dy = 90.dp, endRot = 2f, xDp = 8.dp, yDp = 286.dp, wDp = 158.dp, hDp = 174.dp, zIndex = 2f, borderAlpha = 0.28f),
    CollagePlacement(dx = 80.dp, dy = 90.dp, endRot = -2f, xDp = 176.dp, yDp = 338.dp, wDp = 154.dp, hDp = 154.dp, zIndex = 3f, borderAlpha = 0.28f),
)

@Composable
fun TopArtistsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 20_000L, ambientAnimated))
            val glowB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 23_000L, ambientAnimated))
            val glowC = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 26_000L, ambientAnimated))

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x6B467B79), Color(0x3D174E50), Color.Transparent),
                    center = Offset(size.width * (-0.04f + 0.16f * glowA), size.height * (-0.04f + 0.14f * glowA)),
                    radius = size.maxDimension * 0.50f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x8F174E50), Color(0x38081F2D), Color.Transparent),
                    center = Offset(size.width * (1.06f - 0.18f * glowB), size.height * (0.54f - 0.14f * glowB)),
                    radius = size.maxDimension * 0.52f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x339BC9BB), Color(0x24467B79), Color.Transparent),
                    center = Offset(size.width * (0.15f + 0.15f * glowC), size.height * (0.95f - 0.13f * glowC)),
                    radius = size.maxDimension * 0.48f,
                ),
            )
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x47041826), Color(0x2409323E), Color(0x70041826)),
                ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "The Voices of ${stats.year}",
                    style = WrappedType.headlineLg,
                    color = Color(0xFFF2F8F3),
                )
                Text(
                    text = "${stats.uniqueArtists} TOTAL",
                    style = WrappedType.monoSm,
                    color = WrappedColors.OceanicJadeAccent,
                )
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = WrappedColors.OceanicJadeAccent.copy(alpha = 0.28f))
            Spacer(Modifier.height(14.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(500.dp),
            ) {
                val density = LocalDensity.current
                val scale = (maxWidth.value / 332f).coerceIn(0.86f, 1.08f)

                stats.artists.take(CollagePlacements.size).forEachIndexed { idx, artist ->
                    val cfg = CollagePlacements[idx]
                    val dxPx = with(density) { (cfg.dx * scale).toPx() }
                    val dyPx = with(density) { (cfg.dy * scale).toPx() }
                    val delayMs = idx * 230L

                    Box(
                        modifier = Modifier
                            .offset(x = cfg.xDp * scale, y = cfg.yDp * scale)
                            .size(width = cfg.wDp * scale, height = cfg.hDp * scale)
                            .zIndex(cfg.zIndex)
                            .graphicsLayer {
                                val p = WrappedTimeMath.finiteProgress(
                                    elapsedMsProvider(),
                                    800L,
                                    WrappedMotionSpec.EditorialEaseOut,
                                    delayMs = delayMs,
                                    animated = animated,
                                )
                                val currentScale = 1f + (1f - p) * 0.10f
                                alpha = p
                                translationX = (1f - p) * dxPx
                                translationY = (1f - p) * dyPx
                                scaleX = currentScale
                                scaleY = currentScale
                                rotationZ = cfg.endRot + (1f - p) * 14f
                                shadowElevation = 20.dp.toPx()
                            }
                            .border(1.dp, WrappedColors.OceanicJadeAccent.copy(alpha = cfg.borderAlpha)),
                    ) {
                        WrappedArtistPortrait(
                            artist = artist,
                            contentDescription = artist.name,
                            accentColor = WrappedColors.OceanicJadeAccent,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.35f to Color(0x0D041826),
                                        1.00f to Color(0xEB041826),
                                    ),
                                ),
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = if (cfg.isHero) Alignment.Bottom else Alignment.CenterVertically,
                        ) {
                            Text(
                                text = artist.name,
                                style = if (cfg.isHero) {
                                    WrappedType.displayMdMobile.copy(lineHeight = 26.sp)
                                } else if (idx >= 3) {
                                    WrappedType.titleMd
                                } else {
                                    WrappedType.labelLg
                                },
                                color = Color(0xFFF2F8F3),
                                maxLines = if (cfg.isHero) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp),
                            )
                            Text(
                                text = WrappedMockData.slideOrder(idx),
                                style = if (cfg.isHero) {
                                    WrappedType.displayLgMobile.copy(
                                        fontFamily = PlayfairDisplayFont,
                                        fontStyle = FontStyle.Italic,
                                    )
                                } else {
                                    WrappedType.headlineMd.copy(
                                        fontFamily = PlayfairDisplayFont,
                                        fontStyle = FontStyle.Italic,
                                    )
                                },
                                color = WrappedColors.OceanicJadeAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}
