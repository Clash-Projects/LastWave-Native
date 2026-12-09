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
fun MostPlayedSongSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val song = stats.songs.firstOrNull()
    SlideColumn(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Your song of the year", style = Xp.title, color = p.fgMuted, modifier = Modifier.pop(clock, animated))
        Spacer(Modifier.weight(0.25f))
        Box(Modifier.weight(1f, fill = false).fillMaxWidth(0.86f).widthIn(max = 380.dp).aspectRatio(1f, matchHeightConstraintsFirst = true).pop(clock, animated, delayMs = 140L, fromScale = 0.7f)) {
            // The cover spins slowly like a record inside its cookie shape.
            Box(
                Modifier
                    .fillMaxSize()
                    .spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 40_000L)
                    .clip(Xp.cookie()),
            ) {
                WrappedTrackArtwork(song, contentDescription = song?.title.orEmpty(), modifier = Modifier.fillMaxSize())
            }
            ShapeBadge(
                shape = Xp.burst(),
                color = p.accent,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp).size(120.dp).pop(clock, animated, delayMs = 640L, fromScale = 0.4f),
                shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 20_000L, reverse = true),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(WrappedMockData.formatCount(song?.plays ?: 0), style = Xp.number(30.sp), color = p.base)
                    Text("plays", style = Xp.label, color = p.base)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        val title = song?.title.orEmpty()
        Text(
            text = title,
            style = Xp.hero(
                when {
                    title.length > 26 -> 36.sp
                    title.length > 14 -> 46.sp
                    else -> 58.sp
                },
            ),
            color = p.fg,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pop(clock, animated, delayMs = 380L),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            song?.artist.orEmpty(),
            style = Xp.title,
            color = p.fgMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pop(clock, animated, delayMs = 460L),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = stats.topSongCaption,
            style = Xp.soft(18.sp),
            color = p.fg,
            modifier = Modifier
                .fillMaxWidth()
                .pop(clock, animated, delayMs = 800L)
                .clip(Xp.Card)
                .background(p.container())
                .padding(20.dp),
        )
    }
}
