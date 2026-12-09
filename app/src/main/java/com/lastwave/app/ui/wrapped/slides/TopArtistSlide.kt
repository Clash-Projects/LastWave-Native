package com.lastwave.app.ui.wrapped.slides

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.PrismMeter
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.WrappedArtistPortrait
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.DrawnHairline
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats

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
    val nameSp = when {
        artist.name.length <= 8 -> 64.sp
        artist.name.length <= 14 -> 48.sp
        else -> 36.sp
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val portraitHeight = (maxHeight * 0.36f).coerceIn(200.dp, 340.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            IndexMark(
                index = 4,
                label = "Artist_Of_Year",
                trailing = "Cover Story",
                clock = elapsedMsProvider,
                animated = animated,
                modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
            )

            Column {
                // Portrait plaque: glass mount, slow drift in depth, editorial marks in the mount.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(portraitHeight)
                        .graphicsLayer {
                            val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1200L, WrappedMotionSpec.EditorialSettleEase, animated = animated)
                            alpha = p
                            scaleX = 1.06f - 0.06f * p
                            scaleY = 1.06f - 0.06f * p
                            rotationX = 6f * (1f - p)
                            cameraDistance = 16f * density
                        }
                        .prismGlass(shape = RoundedCornerShape(8.dp), emphasis = 1.2f)
                        .padding(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(3.dp))
                            .drawWithContent {
                                drawContent()
                                drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE606070D)))
                                drawRect(
                                    Brush.linearGradient(
                                        0.0f to Color.White.copy(alpha = 0.14f),
                                        0.28f to Color.Transparent,
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height),
                                    ),
                                )
                            },
                    ) {
                        WrappedArtistPortrait(
                            artist = artist,
                            contentDescription = "${artist.name} portrait",
                            accentColor = Prism.Ultraviolet,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val drift = WrappedTimeMath.pingPongPhase(ambientElapsedMsProvider(), 9_000L, ambientAnimated, idlePhase = 0f)
                                    scaleX = 1.04f + 0.03f * drift
                                    scaleY = 1.04f + 0.03f * drift
                                },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(text = "NO. 01", style = PrismType.mono.copy(color = Prism.Ink))
                        Text(text = "${stats.year}", style = PrismType.mono.copy(color = Prism.Ink))
                    }
                }

                // Name rides over the lower edge of the plaque.
                Rise(
                    elapsedMsProvider,
                    animated,
                    delayMs = 750L,
                    durationMs = 1_100L,
                    modifier = Modifier
                        .offset(y = -(nameSp.value * 0.42f).dp)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = artist.name.uppercase(),
                        style = PrismType.sculpt(nameSp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 1_900L),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1000L)
                        .prismGlass()
                        .glassSweep(elapsedMsProvider, animated, delayMs = 1_250L)
                        .padding(14.dp),
                ) {
                    Text(text = "MINUTES", style = PrismType.mono)
                    Spacer(Modifier.height(8.dp))
                    Text(text = WrappedMockData.formatCount(artist.minutes), style = PrismType.sculpt(30.sp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1120L)
                        .prismGlass(glow = Prism.Ultraviolet)
                        .glassSweep(elapsedMsProvider, animated, delayMs = 1_370L)
                        .padding(14.dp),
                ) {
                    Text(text = "SHARE OF YEAR", style = PrismType.mono)
                    Spacer(Modifier.height(8.dp))
                    Text(text = WrappedMockData.formatPercent(artist.sharePercent), style = PrismType.sculpt(30.sp))
                    Spacer(Modifier.height(8.dp))
                    PrismMeter(
                        fraction = (artist.sharePercent / 100.0).toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                        progress = { WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1_200L, WrappedMotionSpec.EditorialEaseOut, delayMs = 1_300L, animated = animated) },
                    )
                }
            }
        }
    }
}
