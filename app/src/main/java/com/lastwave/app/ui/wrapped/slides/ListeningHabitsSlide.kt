package com.lastwave.app.ui.wrapped.slides

import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.ShapeBadge
import com.lastwave.app.ui.wrapped.components.StatTile
import com.lastwave.app.ui.wrapped.components.Xp
import com.lastwave.app.ui.wrapped.components.pop
import com.lastwave.app.ui.wrapped.components.spin
import com.lastwave.app.ui.wrapped.data.HabitsData
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

@Composable
fun ListeningHabitsSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val h = stats.habits
    ArtworkSpotlight("Your peak hour", clock, animated, modifier, artwork = { size ->
        ShapeBadge(
            shape = Xp.sunny(), color = p.accent,
            modifier = size.pop(clock, animated, delayMs = 240L, fromScale = 0.5f),
            shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 36_000L),
        ) {
            RollingNumber(
                h.peakHourLabel, Xp.hero(80.sp, width = 76f), p.base, animated,
                modifier = Modifier.padding(horizontal = 20.dp), delayMs = 240, elapsedMsProvider = clock,
            )
        }
    }) {
        Text(
            h.headline, style = Xp.soft(30.sp, weight = 600), color = p.fg, textAlign = TextAlign.Center,
            modifier = Modifier.pop(clock, animated),
        )
        ListeningHours(h, Modifier.pop(clock, animated, delayMs = 500L))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(IntrinsicSize.Min).pop(clock, animated, delayMs = 620L),
        ) {
            StatTile("most active month", Modifier.weight(1f).fillMaxHeight(), tone = 1) {
                Text(h.activeMonth, style = Xp.hero(26.sp, weight = 720), color = it, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StatTile("longest streak", Modifier.weight(1f).fillMaxHeight(), emphasis = true) {
                RollingNumber(h.longestStreak, Xp.hero(26.sp, weight = 720), it, animated,
                    delayMs = 620, hapticOnLand = false, elapsedMsProvider = clock)
            }
        }
    }
}

@Composable
private fun ListeningHours(habits: HabitsData, modifier: Modifier) {
    val counts = habits.hourlyCounts
    if (counts.size != 24) return
    val peak = counts.getOrNull(habits.peakHour24)?.takeIf { it > 0 } ?: return
    val p = LocalWrappedPalette.current
    val peakLabel = "${WrappedMockData.formatCount(peak)} ${plural(peak, "play", "plays")} at ${habits.peakHourLabel}"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(peakLabel, style = Xp.label, color = p.fg)
        Row(
            Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = "Plays by hour" },
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom,
        ) {
            counts.forEachIndexed { hour, count ->
                Spacer(
                    Modifier.weight(1f).fillMaxHeight((count.toFloat() / peak).coerceIn(0f, 1f))
                        .clip(SkinCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (hour == habits.peakHour24) p.accent else p.fgMuted.copy(alpha = 0.55f)),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (hour in listOf("12 AM", "Noon", "11 PM")) {
                Text(hour, style = Xp.label.copy(fontSize = 12.sp), color = p.fgMuted)
            }
        }
    }
}
