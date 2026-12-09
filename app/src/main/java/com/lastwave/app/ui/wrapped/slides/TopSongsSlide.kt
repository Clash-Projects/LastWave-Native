package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.MiniSpectrum
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.DrawnHairline
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.data.WrappedTrack

@Composable
fun TopSongsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    if (stats.songs.isEmpty()) return
    val maxPlays = stats.songs.maxOf { it.plays }.coerceAtLeast(1)

    Column(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .wrappedHeaderClearance()
            .wrappedFooterClearance()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            IndexMark(
                index = 3,
                label = "Top_Tracks",
                trailing = "Rank / Plays",
                clock = elapsedMsProvider,
                animated = animated,
                modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
            )
            Column {
                Rise(elapsedMsProvider, animated, delayMs = 120L) {
                    Text(
                        text = "HEAVY",
                        style = PrismType.sculpt(52.sp),
                        modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 1_400L),
                    )
                }
                Rise(elapsedMsProvider, animated, delayMs = 260L) {
                    Text(text = "rotation, ${stats.year}", style = PrismType.serif(24.sp).copy(color = Prism.Ink))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stats.songs.take(5).forEachIndexed { i, track ->
                TrackModule(
                    track = track,
                    level = track.plays / maxPlays.toFloat(),
                    lead = i == 0,
                    ambientAnimated = ambientAnimated,
                    ambientElapsedMsProvider = ambientElapsedMsProvider,
                    sweep = Modifier.glassSweep(elapsedMsProvider, animated, delayMs = 620L + i * 110L),
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 380L + i * 110L, rise = 22.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun TrackModule(
    track: WrappedTrack,
    level: Float,
    lead: Boolean,
    ambientAnimated: Boolean,
    ambientElapsedMsProvider: () -> Long,
    sweep: Modifier,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .prismGlass(
                glow = if (lead) Prism.Cyan else Prism.Ultraviolet,
                emphasis = if (lead) 1.4f else 0.6f,
                cornerTicks = lead,
            )
            .then(sweep)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = track.rank.toString().padStart(2, '0'),
            style = PrismType.numeral(34.sp),
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(3.dp))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(3.dp)),
        ) {
            WrappedTrackArtwork(track = track, contentDescription = "${track.title} artwork", modifier = Modifier.fillMaxSize())
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(text = track.title, style = PrismType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(
                text = track.artist.uppercase(),
                style = PrismType.mono.copy(letterSpacing = 1.4.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            MiniSpectrum(
                seed = track.title.hashCode(),
                level = level,
                bars = 9,
                elapsedMsProvider = ambientElapsedMsProvider,
                animated = ambientAnimated,
                modifier = Modifier.size(width = 30.dp, height = 16.dp),
            )
            Spacer(Modifier.height(5.dp))
            Text(text = "${track.plays}×", style = PrismType.monoValue.copy(fontSize = 11.sp))
        }
    }
}
