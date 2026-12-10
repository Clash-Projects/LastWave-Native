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
        Spacer(Modifier.weight(0.25f))
        Box(Modifier.weight(1f, fill = false).fillMaxWidth(0.86f).widthIn(max = 380.dp).aspectRatio(1f, matchHeightConstraintsFirst = true).pop(clock, animated, delayMs = 140L, fromScale = 0.7f)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .breathe(ambientElapsedMsProvider, ambientAnimated)
                    .clip(Xp.cookie12()),
            ) {
                WrappedArtistPortrait(artist, contentDescription = artist?.name.orEmpty(), accentColor = p.accent, modifier = Modifier.fillMaxSize(), decodeSizePx = HERO_DECODE_PX)
            }
            ShapeBadge(
                shape = Xp.sunny(),
                color = p.accent,
                modifier = Modifier.align(Alignment.TopEnd).size(92.dp).pop(clock, animated, delayMs = 620L, fromScale = 0.4f),
                shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 16_000L),
            ) {
                Text("#1", style = Xp.number(30.sp), color = p.base)
            }
        }
        Spacer(Modifier.height(24.dp))
        val name = artist?.name.orEmpty()
        Text(
            text = name,
            style = Xp.hero(
                when {
                    name.length > 22 -> 40.sp
                    name.length > 12 -> 52.sp
                    else -> 64.sp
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
            StatTile("minutes together", Modifier.weight(1f).fillMaxHeight(), tone = 1) { color ->
                RollingNumber(
                    value = artist?.minutes ?: 0,
                    textStyle = Xp.number(30.sp),
                    color = color,
                    animated = animated,
                    delayMs = 800,
                    elapsedMsProvider = clock,
                )
            }
            StatTile("of listening time", Modifier.weight(1f).fillMaxHeight(), emphasis = true) { color ->
                RollingNumber(WrappedMockData.formatPercent(artist?.sharePercent ?: 0.0), Xp.number(30.sp), color, animated, delayMs = 800, hapticOnLand = false, elapsedMsProvider = clock)
            }
        }
    }
}
