package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    val artists = stats.artists.take(5)
    val subtitle = if ((stats.audit?.totalListeningDurationMs ?: 0L) > 0L && artists.isNotEmpty()) {
        "${WrappedMockData.formatPercent(artists.sumOf { it.sharePercent }.coerceIn(0.0, 100.0))} of your listening time"
    } else "Your most-played voices"
    val clock = elapsedMsProvider
    RankedSlide("Top artists", subtitle, animated, clock, modifier) {
        artists.forEachIndexed { i, artist ->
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
