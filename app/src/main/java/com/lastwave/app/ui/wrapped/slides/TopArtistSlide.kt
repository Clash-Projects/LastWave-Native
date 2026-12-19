package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.HERO_DECODE_PX
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.StatTile
import com.lastwave.app.ui.wrapped.components.WrappedArtistPortrait
import com.lastwave.app.ui.wrapped.components.Xp
import com.lastwave.app.ui.wrapped.components.breathe
import com.lastwave.app.ui.wrapped.components.pop
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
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
    val name = artist?.name.orEmpty()
    ArtworkSpotlight("Artist of the year", clock, animated, modifier, artwork = { art ->
        WrappedArtistPortrait(
            artist, contentDescription = name, accentColor = p.accent, decodeSizePx = HERO_DECODE_PX,
            modifier = art.pop(clock, animated, delayMs = 140L, fromScale = 0.85f)
                .breathe(ambientElapsedMsProvider, ambientAnimated, amount = 0.02f)
                .clip(Xp.cookie12()),
        )
    }) {
        Text(
            name, style = Xp.hero(if (name.length > 22) 40.sp else if (name.length > 12) 52.sp else 64.sp),
            color = p.fg, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pop(clock, animated, delayMs = 380L),
        )
        artist?.let {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 760L),
            ) {
                StatTile("minutes together", Modifier.weight(1f).fillMaxHeight(), tone = 1) { color ->
                    RollingNumber(it.minutes, Xp.number(32.sp), color, animated, delayMs = 800, elapsedMsProvider = clock)
                }
                StatTile("of listening time", Modifier.weight(1f).fillMaxHeight(), emphasis = true) { color ->
                    RollingNumber(
                        WrappedMockData.formatPercent(it.sharePercent), Xp.number(32.sp), color, animated,
                        delayMs = 800, hapticOnLand = false, elapsedMsProvider = clock,
                    )
                }
            }
        }
    }
}
