package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
import com.lastwave.app.ui.wrapped.data.WrappedArtist
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats

@Composable
fun TopArtistsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val artists = stats.artists.take(5)
    if (artists.isEmpty()) return
    val maxShare = artists.maxOf { it.sharePercent }.coerceAtLeast(0.01)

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
                index = 5,
                label = "Top_Artists",
                trailing = "${WrappedMockData.formatCount(stats.uniqueArtists)} total",
                clock = elapsedMsProvider,
                animated = animated,
                modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
            )
            Column {
                Rise(elapsedMsProvider, animated, delayMs = 120L) {
                    Text(
                        text = "THE VOICES",
                        style = PrismType.sculpt(44.sp),
                        modifier = Modifier.chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 1_400L),
                    )
                }
                Rise(elapsedMsProvider, animated, delayMs = 260L) {
                    Text(text = "of ${stats.year}", style = PrismType.serif(24.sp).copy(color = Prism.Ink))
                }
            }
            ShareSpectrum(
                artists = artists,
                animated = animated,
                elapsedMsProvider = elapsedMsProvider,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            artists.forEachIndexed { i, artist ->
                ArtistModule(
                    artist = artist,
                    relative = (artist.sharePercent / maxShare).toFloat(),
                    lead = i == 0,
                    sweep = Modifier.glassSweep(elapsedMsProvider, animated, delayMs = 660L + i * 110L),
                    meterProgress = {
                        WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1_100L, WrappedMotionSpec.EditorialEaseOut, delayMs = 700L + i * 110L, animated = animated)
                    },
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 420L + i * 110L, rise = 22.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** One bar for the whole year: each top artist's real share, then everyone else as a dim remainder. */
@Composable
private fun ShareSpectrum(
    artists: List<WrappedArtist>,
    animated: Boolean,
    elapsedMsProvider: () -> Long,
) {
    Column {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
        ) {
            val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1400L, WrappedMotionSpec.EditorialEaseOut, delayMs = 300L, animated = animated)
            drawRect(Color.White.copy(alpha = 0.07f))
            val gap = 2.dp.toPx()
            var x = 0f
            artists.forEachIndexed { i, a ->
                val segW = size.width * (a.sharePercent / 100.0).toFloat().coerceIn(0f, 1f) * p
                if (segW > gap) {
                    val c = lerp(Prism.Cyan, Prism.Ultraviolet, i / 4f)
                    drawRect(c.copy(alpha = 1f - i * 0.13f), topLeft = Offset(x, 0f), size = Size(segW - gap, size.height))
                    x += segW
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "TOP 5 SHARE", style = PrismType.mono)
            Text(
                text = WrappedMockData.formatPercent(artists.sumOf { it.sharePercent }.coerceAtMost(100.0)),
                style = PrismType.mono.copy(color = Prism.Ink),
            )
        }
    }
}

@Composable
private fun ArtistModule(
    artist: WrappedArtist,
    relative: Float,
    lead: Boolean,
    sweep: Modifier,
    meterProgress: () -> Float,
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
            text = artist.rank.toString().padStart(2, '0'),
            style = PrismType.numeral(34.sp),
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(3.dp))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(3.dp)),
        ) {
            WrappedArtistPortrait(
                artist = artist,
                contentDescription = "${artist.name} portrait",
                accentColor = Prism.Ultraviolet,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = artist.name,
                    style = PrismType.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(text = WrappedMockData.formatPercent(artist.sharePercent), style = PrismType.monoValue.copy(fontSize = 11.sp))
            }
            Spacer(Modifier.height(7.dp))
            PrismMeter(fraction = relative, modifier = Modifier.fillMaxWidth(), height = 1.5.dp, progress = meterProgress)
            Spacer(Modifier.height(5.dp))
            Text(text = "${WrappedMockData.formatCount(artist.minutes)} MIN", style = PrismType.mono.copy(fontSize = 8.5.sp))
        }
    }
}
