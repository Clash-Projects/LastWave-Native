package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.MiniSpectrum
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.DrawnHairline
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.data.WrappedTrack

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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val plaque = (maxWidth * 0.60f).coerceIn(200.dp, 250.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            IndexMark(
                index = 2,
                label = "Most_Played",
                trailing = "Edition 01",
                clock = elapsedMsProvider,
                animated = animated,
                modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(plaque + 40.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                VinylPlaque(
                    track = song,
                    plaque = plaque,
                    animated = animated,
                    ambientAnimated = ambientAnimated,
                    elapsedMsProvider = elapsedMsProvider,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Rise(elapsedMsProvider, animated, delayMs = 1_750L) {
                            Text(
                                text = song.title.uppercase(),
                                style = PrismType.sculpt(if (song.title.length > 16) 34.sp else 44.sp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 2_700L),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Rise(elapsedMsProvider, animated, delayMs = 1_900L) {
                            Text(
                                text = song.artist,
                                style = PrismType.serif(20.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 2_050L),
                    ) {
                        Text(
                            text = song.plays.toString(),
                            style = PrismType.numeral(68.sp),
                            modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 2_900L),
                        )
                        Text(text = "PLAYS", style = PrismType.mono.copy(color = Prism.Cyan))
                    }
                }
                DrawnHairline(elapsedMsProvider, animated, delayMs = 2_100L, modifier = Modifier.fillMaxWidth())
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 2_250L),
                ) {
                    Text(
                        text = stats.topSongCaption,
                        style = PrismType.body,
                        modifier = Modifier.weight(1f).padding(end = 16.dp),
                    )
                    MiniSpectrum(
                        seed = song.title.hashCode(),
                        bars = 12,
                        elapsedMsProvider = ambientElapsedMsProvider,
                        animated = ambientAnimated,
                        modifier = Modifier.size(width = 44.dp, height = 26.dp),
                    )
                }
            }
        }
    }
}

/**
 * Hero object: artwork mounted in a bevelled glass plaque, tilted in 3D, with an iridescent
 * vinyl sliding out from behind it and spinning once it clears.
 */
@Composable
private fun VinylPlaque(
    track: WrappedTrack,
    plaque: Dp,
    animated: Boolean,
    ambientAnimated: Boolean,
    elapsedMsProvider: () -> Long,
) {
    val disc = plaque * 0.94f
    Box(
        modifier = Modifier.graphicsLayer {
            val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1100L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
            alpha = p
            translationY = (1f - p) * 40.dp.toPx()
            rotationY = -9f - 14f * (1f - p)
            rotationX = 5f
            cameraDistance = 18f * density
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Vinyl, parked behind the plaque and extracted to the right.
        Box(
            modifier = Modifier
                .padding(start = (plaque - disc) / 2)
                .size(disc)
                .graphicsLayer {
                    val e = WrappedTimeMath.finiteProgress(
                        elapsedMsProvider(), 1300L, WrappedMotionSpec.EditorialEaseOut, delayMs = 900L, animated = animated,
                    )
                    translationX = e * disc.toPx() * 0.42f
                    rotationZ = WrappedTimeMath.linearLoopPhase(elapsedMsProvider(), 6_000L, delayMs = 2_000L, animated = ambientAnimated) * 360f
                    shadowElevation = 20.dp.toPx()
                    shape = CircleShape
                    clip = true
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(Color(0xFF07080E))
                var g = r * 0.40f
                while (g < r - 1.dp.toPx()) {
                    drawCircle(Color.White.copy(alpha = 0.045f), radius = g, style = Stroke(0.7f))
                    g += 2.2.dp.toPx()
                }
                // Iridescent sheen: two opposed prismatic lobes, as light catches the grooves.
                drawCircle(
                    Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.07f to Prism.Cyan.copy(alpha = 0.30f),
                        0.12f to Prism.Ultraviolet.copy(alpha = 0.22f),
                        0.18f to Color.Transparent,
                        0.50f to Color.Transparent,
                        0.57f to Color.White.copy(alpha = 0.20f),
                        0.62f to Prism.Cyan.copy(alpha = 0.16f),
                        0.68f to Color.Transparent,
                        1.00f to Color.Transparent,
                    ),
                )
                drawCircle(Color.White.copy(alpha = 0.18f), radius = r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
            // Centre label carries the artwork too.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(disc * 0.34f)
                    .clip(CircleShape),
            ) {
                WrappedTrackArtwork(track = track, contentDescription = "", modifier = Modifier.fillMaxSize())
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Prism.Obsidian),
                )
            }
        }

        // Glass plaque with the artwork set inside a bevel.
        Box(
            modifier = Modifier
                .size(plaque)
                .graphicsLayer {
                    shadowElevation = 28.dp.toPx()
                    shape = RoundedCornerShape(8.dp)
                    clip = false
                }
                .prismGlass(shape = RoundedCornerShape(8.dp), emphasis = 1.3f)
                .padding(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(3.dp))
                    .drawWithContent {
                        drawContent()
                        // Glare across the glass and a darkened lower edge for depth.
                        drawRect(
                            Brush.linearGradient(
                                0.0f to Color.White.copy(alpha = 0.20f),
                                0.32f to Color.White.copy(alpha = 0.04f),
                                0.33f to Color.Transparent,
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                        )
                        drawRect(Brush.verticalGradient(0.7f to Color.Transparent, 1f to Color(0x8006070D)))
                    },
            ) {
                WrappedTrackArtwork(
                    track = track,
                    contentDescription = "${track.title} album artwork",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
