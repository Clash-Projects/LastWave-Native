package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.HERO_DECODE_PX
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.WrappedTrackArtwork
import com.lastwave.app.ui.wrapped.components.Xp
import com.lastwave.app.ui.wrapped.components.pop
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

@Composable
fun MostPlayedSongSlide(
    stats: WrappedStats,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val song = stats.songs.firstOrNull()
    val title = song?.title.orEmpty()
    ArtworkSpotlight("Your song of the year", clock, animated, modifier, artwork = { art ->
        WrappedTrackArtwork(
            song, contentDescription = title, decodeSizePx = HERO_DECODE_PX,
            modifier = art.pop(clock, animated, delayMs = 140L, fromScale = 0.85f).clip(Xp.Art),
        )
    }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title, style = Xp.hero(if (title.length > 26) 36.sp else if (title.length > 14) 46.sp else 58.sp),
                color = p.fg, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pop(clock, animated, delayMs = 360L),
            )
            Text(
                song?.artist.orEmpty(), style = Xp.title, color = p.fgMuted,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pop(clock, animated, delayMs = 440L),
            )
        }
        song?.let {
            Row(
                modifier = Modifier.pop(clock, animated, delayMs = 540L)
                    .clip(CircleShape).background(p.accent).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RollingNumber(it.plays, Xp.number(38.sp), p.base, animated, delayMs = 540, elapsedMsProvider = clock)
                Text(plural(it.plays, "play", "plays"), style = Xp.title, color = p.base)
            }
        }
        CaptionCard(stats.topSongCaption, Modifier.pop(clock, animated, delayMs = 800L))
    }
}
