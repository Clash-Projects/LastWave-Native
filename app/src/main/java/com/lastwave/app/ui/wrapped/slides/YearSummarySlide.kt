package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.data.*
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette
import androidx.compose.ui.graphics.ImageBitmap
import com.lastwave.app.data.wrapped.WrappedGenreScope

@Composable
fun YearSummarySlide(
    stats: WrappedStats,
    archetype: ArchetypeId,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    @Suppress("UNUSED_PARAMETER") legacyBlurBitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val song = stats.songs.firstOrNull()
    val artist = stats.artists.firstOrNull()
    val variant = stats.archetypes[archetype] ?: stats.archetypes.getValue(ArchetypeId.NIGHT_RIDER)
    val genreCaption = when {
        !stats.topGenreAvailable -> "top genre"
        stats.topGenreScope == WrappedGenreScope.ALL_TIME -> "top genre \u00b7 all-time estimate"
        stats.topGenreIsApproximate -> "top genre \u00b7 estimate"
        else -> "top genre"
    }
    val gap = 8.dp
    ScrollableSlideColumn(modifier, verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.pop(clock, animated)) {
            Text("${stats.year}", style = Xp.hero(76.sp, width = 76f), color = p.accent)
            Spacer(Modifier.width(10.dp))
            Text("in one frame", style = Xp.soft(26.sp), color = p.fg, modifier = Modifier.padding(bottom = 6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 160L)) {
            StatTile("minutes listened", Modifier.weight(1.3f).fillMaxHeight(), emphasis = true) {
                RollingNumber(stats.minutes, Xp.number(42.sp), it, animated, delayMs = 160, elapsedMsProvider = clock)
            }
            StatTile(genreCaption, Modifier.weight(1f).fillMaxHeight(), tone = 1) {
                Text(
                    stats.topGenre,
                    style = Xp.hero(if (stats.topGenre.length > 12) 20.sp else 26.sp, weight = 720),
                    color = if (stats.topGenreAvailable) it else it.copy(alpha = 0.5f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        song?.let {
            FeatureTile("Song of the year", it.title, it.artist, Modifier.pop(clock, animated, delayMs = 260L)) { m ->
                WrappedTrackArtwork(it, contentDescription = it.title, modifier = m.clip(Xp.Art))
            }
        }
        artist?.let {
            FeatureTile(
                "Artist of the year", it.name,
                "${WrappedMockData.formatCount(it.minutes)} ${plural(it.minutes, "minute", "minutes")}",
                Modifier.pop(clock, animated, delayMs = 340L), tone = 2,
            ) { m ->
                WrappedArtistPortrait(it, contentDescription = it.name, accentColor = p.accent, modifier = m.clip(CircleShape))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 420L)) {
            StatTile(plural(stats.uniqueTracks, "track", "tracks"), Modifier.weight(1f).fillMaxHeight()) {
                RollingNumber(stats.uniqueTracks, Xp.number(24.sp), it, animated, delayMs = 420, hapticOnLand = false, elapsedMsProvider = clock)
            }
            StatTile(plural(stats.uniqueArtists, "artist", "artists"), Modifier.weight(1f).fillMaxHeight(), tone = 2) {
                RollingNumber(stats.uniqueArtists, Xp.number(24.sp), it, animated, delayMs = 420, hapticOnLand = false, elapsedMsProvider = clock)
            }
            StatTile("listener type", Modifier.weight(1.4f).fillMaxHeight(), tone = 1) {
                Text(variant.title, style = Xp.hero(20.sp, weight = 720), color = it, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FeatureTile(
    caption: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    tone: Int = 0,
    art: @Composable (Modifier) -> Unit,
) {
    val p = LocalWrappedPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Xp.Tile)
            .background(p.container(tone = tone))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art(Modifier.size(80.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(caption, style = Xp.label, color = p.fgMuted)
            Text(title, style = Xp.title, color = p.fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = Xp.label, color = p.fgMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
