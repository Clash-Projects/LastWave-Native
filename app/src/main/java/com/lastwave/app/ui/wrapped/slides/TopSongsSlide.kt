package com.lastwave.app.ui.wrapped.slides

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.data.*

@Composable
fun TopSongsSlide(
    stats: WrappedStats,
    animated: Boolean,
    @Suppress("UNUSED_PARAMETER") ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    @Suppress("UNUSED_PARAMETER") ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val songs = stats.songs.take(5)
    val total = stats.audit?.finalQualifyingPlayCount ?: 0
    val subtitle = if (total > 0 && songs.isNotEmpty()) {
        "${WrappedMockData.formatCount(songs.sumOf { it.plays })} of your ${WrappedMockData.formatCount(total)} ${plural(total, "play", "plays")}"
    } else "The ones you couldn\u2019t skip"
    val clock = elapsedMsProvider
    RankedSlide("Top songs", subtitle, animated, clock, modifier) {
        songs.forEachIndexed { i, song ->
            RankedRow(
                rank = i + 1,
                title = song.title,
                subtitle = song.artist,
                trailing = WrappedMockData.formatCount(song.plays),
                trailingCaption = plural(song.plays, "play", "plays"),
                animated = animated,
                clock = clock,
                modifier = Modifier.pop(clock, animated, delayMs = 260L + i * 90L),
            ) { m -> WrappedTrackArtwork(song, contentDescription = song.title, modifier = m.clip(Xp.Art)) }
        }
    }
}
