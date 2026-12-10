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
    SlideColumn(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            h.headline,
            style = Xp.soft(30.sp, weight = 600),
            color = p.fg,
            textAlign = TextAlign.Center,
            modifier = Modifier.pop(clock, animated),
        )
        Spacer(Modifier.weight(0.5f))
        Text("Your peak hour", style = Xp.title, color = p.fgMuted, modifier = Modifier.pop(clock, animated, delayMs = 160L))
        Spacer(Modifier.height(16.dp))
        ShapeBadge(
            shape = Xp.sunny(),
            color = p.accent,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(0.86f).widthIn(max = 380.dp).aspectRatio(1f, matchHeightConstraintsFirst = true).pop(clock, animated, delayMs = 240L, fromScale = 0.5f),
            shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 36_000L),
        ) {
            RollingNumber(h.peakHourLabel, Xp.hero(80.sp, width = 76f), p.base, animated,
                modifier = Modifier.padding(horizontal = 16.dp), delayMs = 240, elapsedMsProvider = clock)
        }
        Spacer(Modifier.weight(1f))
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
