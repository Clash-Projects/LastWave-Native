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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon

@Composable
fun OpeningSlide(
    stats: WrappedStats,
    @Suppress("UNUSED_PARAMETER") totalSlides: Int,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    onNext: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    ScrollableSlideColumn(modifier.navigationBarsPadding(), clearFooter = false) {
        Spacer(Modifier.weight(1f))
        Text("Your", style = Xp.soft(34.sp), color = p.fgMuted, modifier = Modifier.pop(clock, animated))
        Text(
            text = stats.year.toString(),
            style = Xp.hero(132.sp, width = 75f),
            color = p.fg,
            maxLines = 1,
            modifier = Modifier.pop(clock, animated, delayMs = 120L, rise = 48.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.pop(clock, animated, delayMs = 260L)) {
            Text("Wrapped", style = Xp.soft(64.sp, weight = 640), color = p.accent)
            Spacer(Modifier.width(14.dp))
            ShapeBadge(
                shape = Xp.sunny(),
                color = p.accent,
                modifier = Modifier.size(52.dp),
                shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 14_000L),
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = stats.opening.headline,
            style = Xp.hero(30.sp, weight = 700, width = 92f),
            color = p.fg,
            modifier = Modifier.pop(clock, animated, delayMs = 420L),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stats.opening.subheadline,
            style = Xp.soft(21.sp),
            color = p.fgMuted,
            modifier = Modifier.pop(clock, animated, delayMs = 500L),
        )
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 640L),
        ) {
            StatTile(plural(stats.uniqueTracks, "track", "tracks"), Modifier.weight(1f).fillMaxHeight()) {
                RollingNumber(stats.uniqueTracks, Xp.number(28.sp), it, animated, delayMs = 640, elapsedMsProvider = clock)
            }
            StatTile(plural(stats.uniqueArtists, "artist", "artists"), Modifier.weight(1f).fillMaxHeight(), tone = 1) {
                RollingNumber(stats.uniqueArtists, Xp.number(28.sp), it, animated, delayMs = 640, hapticOnLand = false, elapsedMsProvider = clock)
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth().height(64.dp).pop(clock, animated, delayMs = 760L),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.base),
        ) {
            Text("Let\u2019s go", style = Xp.title)
            Spacer(Modifier.width(10.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
        }
        Spacer(Modifier.height(12.dp))
    }
}
