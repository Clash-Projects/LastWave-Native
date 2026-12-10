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
fun TopArtistsSlide(
    stats: WrappedStats,
    animated: Boolean,
    @Suppress("UNUSED_PARAMETER") ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    @Suppress("UNUSED_PARAMETER") ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    SlideColumn(modifier) {
        Text("Top artists", style = Xp.hero(56.sp), color = p.fg, modifier = Modifier.pop(clock, animated))
        Text("Your most-played voices", style = Xp.soft(22.sp), color = p.accent, modifier = Modifier.pop(clock, animated, delayMs = 100L))
        Spacer(Modifier.height(12.dp))
        // Short windows (landscape, split screen) show as many rows as fit rather than clipping.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val rowsThatFit = (maxHeight / ROW_MIN_HEIGHT).toInt().coerceIn(1, 5)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            stats.artists.take(5).take(rowsThatFit).forEachIndexed { i, artist ->
                RankedRow(
                    rank = i + 1,
                    title = artist.name,
                    subtitle = "${WrappedMockData.formatCount(artist.minutes)} ${plural(artist.minutes, "minute", "minutes")}",
                    trailing = WrappedMockData.formatPercent(artist.sharePercent),
                    trailingCaption = "of time",
                    animated = animated,
                    clock = clock,
                    modifier = Modifier.pop(clock, animated, delayMs = 260L + i * 90L),
                ) { m ->
                    WrappedArtistPortrait(artist, contentDescription = artist.name, accentColor = p.accent, modifier = m.clip(CircleShape))
                }
            }
        }
        }
    }
}
