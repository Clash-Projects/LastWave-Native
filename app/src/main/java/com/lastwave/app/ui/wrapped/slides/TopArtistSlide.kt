package com.lastwave.app.ui.wrapped.slides

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.WrappedArtistPortrait
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType

@Composable
fun TopArtistSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val artist = stats.artists.firstOrNull() ?: return
    val words = artist.name.uppercase().split(" ")
    val firstWord = words.getOrElse(0) { artist.name.uppercase() }
    val secondWord = words.drop(1).joinToString(" ")

    Box(modifier = modifier.fillMaxSize()) {
        // Edge-Visible Atmospheric Gradient Layer
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambT = ambientElapsedMsProvider()
            val glowPhaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 21_000L, ambientAnimated))
            val glowPhaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(ambT, 24_000L, ambientAnimated))

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xD93F1D24), Color(0x1A18181B), Color.Transparent),
                    center = Offset(size.width * (-0.06f + 0.16f * glowPhaseA), size.height * (-0.04f + 0.12f * glowPhaseA)),
                    radius = size.maxDimension * 0.52f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xD11E293B), Color(0x24FDE68A), Color.Transparent),
                    center = Offset(size.width * (1.06f - 0.16f * glowPhaseB), size.height * (0.24f - 0.12f * glowPhaseB)),
                    radius = size.maxDimension * 0.52f,
                ),
            )
        }

        // Edge-to-Edge Portrait with soft perimeter mask and paused-clock scale settle
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color(0x85000000),
                            0.14f to Color.Black,
                            0.62f to Color.Black,
                            0.88f to Color(0x47000000),
                            1.00f to Color(0x0D000000),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color(0x6B000000),
                            0.16f to Color.Black,
                            0.84f to Color.Black,
                            1.00f to Color(0x6B000000),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            WrappedArtistPortrait(
                artist = artist,
                contentDescription = "${artist.name} editorial portrait",
                accentColor = WrappedColors.SupernovaChampagne,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1100L, EaseOut, animated = animated)
                        val s = 1.09f - 0.09f * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0.24f)
                    },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to WrappedColors.IridescentGraphite.copy(alpha = 0.75f),
                        0.45f to Color.Transparent,
                        1.0f to WrappedColors.IridescentGraphite.copy(alpha = 0.96f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "COVER STORY \u2014 NO. 01",
                    style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                    color = WrappedColors.SupernovaChampagne,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = firstWord,
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = PlayfairDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 42.sp,
                        lineHeight = 44.sp,
                        letterSpacing = (-1).sp,
                    ),
                    color = WrappedColors.IridescentPlatinum,
                )
                if (secondWord.isNotEmpty()) {
                    Text(
                        text = secondWord,
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = PlayfairDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 54.sp,
                            lineHeight = 56.sp,
                            letterSpacing = (-1.8).sp,
                        ),
                        color = WrappedColors.IridescentPlatinum,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.3f))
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
                            text = WrappedMockData.formatCount(artist.minutes),
                            style = WrappedType.displayMdMobile.copy(fontFeatureSettings = "tnum"),
                            color = WrappedColors.IridescentPlatinum,
                        )
                        Text(
                            text = "MINUTES LISTENED",
                            style = WrappedType.monoSm,
                            color = WrappedColors.IridescentSilver,
                        )
                    }
                    VerticalDivider(
                        color = WrappedColors.IridescentPlatinum.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxHeight(),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = WrappedMockData.formatPercent(artist.sharePercent),
                            style = WrappedType.displayMdMobile.copy(fontFeatureSettings = "tnum"),
                            color = WrappedColors.SupernovaChampagne,
                        )
                        Text(
                            text = "SHARE OF YOUR YEAR",
                            style = WrappedType.monoSm,
                            color = WrappedColors.IridescentSilver,
                        )
                    }
                }
            }
        }
    }
}
