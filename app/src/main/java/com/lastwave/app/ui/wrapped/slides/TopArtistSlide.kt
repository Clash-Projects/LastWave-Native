package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.data.*
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

@Composable
fun TopArtistSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val artist = stats.artists.firstOrNull()
    SlideColumn(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Artist of the year", style = Xp.title, color = p.fgMuted, modifier = Modifier.pop(clock, animated))
        Spacer(Modifier.weight(0.6f))
        Box(Modifier.size(256.dp).pop(clock, animated, delayMs = 140L, fromScale = 0.7f)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .breathe(ambientElapsedMsProvider, ambientAnimated)
                    .clip(Xp.cookie12()),
            ) {
                WrappedArtistPortrait(artist, contentDescription = artist?.name.orEmpty(), accentColor = p.accent, modifier = Modifier.fillMaxSize())
            }
            ShapeBadge(
                shape = Xp.sunny(),
                color = p.accent,
                modifier = Modifier.align(Alignment.TopEnd).size(76.dp).pop(clock, animated, delayMs = 620L, fromScale = 0.4f),
                shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 16_000L),
            ) {
                Text("#1", style = Xp.number(24.sp), color = p.base)
            }
        }
        Spacer(Modifier.height(24.dp))
        val name = artist?.name.orEmpty()
        Text(
            text = name,
            style = Xp.hero(
                when {
                    name.length > 22 -> 36.sp
                    name.length > 12 -> 46.sp
                    else -> 58.sp
                },
            ),
            color = p.fg,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pop(clock, animated, delayMs = 380L),
        )
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 760L),
        ) {
            StatTile("minutes together", Modifier.weight(1f).fillMaxHeight()) { color ->
                RollingNumber(
                    value = artist?.minutes ?: 0,
                    textStyle = Xp.number(30.sp),
                    color = color,
                    animated = animated,
                    durationMs = 1000,
                    delayMs = 800,
                    elapsedMsProvider = clock,
                )
            }
            StatTile("of everything you played", Modifier.weight(1f).fillMaxHeight(), emphasis = true) { color ->
                Text(WrappedMockData.formatPercent(artist?.sharePercent ?: 0.0), style = Xp.number(30.sp), color = color)
            }
        }
    }
}
