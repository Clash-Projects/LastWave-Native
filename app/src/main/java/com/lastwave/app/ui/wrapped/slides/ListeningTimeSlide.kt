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
fun ListeningTimeSlide(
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
        Text(stats.listeningTimeHeadline, style = Xp.soft(26.sp), color = p.fg, modifier = Modifier.pop(clock, animated))
        Spacer(Modifier.weight(1f))
        Text("You listened for", style = Xp.title, color = p.fgMuted, modifier = Modifier.pop(clock, animated, delayMs = 160L))
        Spacer(Modifier.height(4.dp))
        RollingNumber(
            value = stats.minutes,
            textStyle = Xp.hero(if (stats.minutes >= 100_000) 80.sp else 96.sp, width = 78f),
            color = p.fg,
            animated = animated,
            durationMs = 1400,
            delayMs = 260,
            staggerMs = 60,
            cellHeightFactor = 1.0f,
            elapsedMsProvider = clock,
        )
        Text(plural(stats.minutes, "minute", "minutes"), style = Xp.soft(44.sp, weight = 640), color = p.accent, modifier = Modifier.pop(clock, animated, delayMs = 900L))
        Spacer(Modifier.height(8.dp))
        Text(
            stats.daysEquivText.sentenceCase(),
            style = Xp.body,
            color = p.fgMuted,
            modifier = Modifier.pop(clock, animated, delayMs = 1_050L),
        )
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 1_200L),
        ) {
            listOf(
                Triple(stats.uniqueTracks, plural(stats.uniqueTracks, "track", "tracks"), false),
                Triple(stats.uniqueArtists, plural(stats.uniqueArtists, "artist", "artists"), true),
                Triple(stats.activeDays, plural(stats.activeDays, "active day", "active days"), false),
            ).forEachIndexed { i, (value, caption, emphasis) ->
                StatTile(caption, Modifier.weight(1f).fillMaxHeight(), emphasis = emphasis, tone = i) { color ->
                    RollingNumber(
                        value = value,
                        textStyle = Xp.number(26.sp),
                        color = color,
                        animated = animated,
                        durationMs = 900,
                        delayMs = 1_250 + i * 120,
                        elapsedMsProvider = clock,
                    )
                }
            }
        }
        if (stats.hasEstimatedDuration) {
            Spacer(Modifier.height(8.dp))
            Text("Includes estimated track lengths", style = Xp.label, color = p.fgMuted)
        }
    }
}
