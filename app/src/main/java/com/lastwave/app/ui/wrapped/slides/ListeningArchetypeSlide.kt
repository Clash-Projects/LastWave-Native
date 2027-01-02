package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.*
import com.lastwave.app.ui.wrapped.data.*
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.WbSunny
import com.lastwave.app.ui.theme.ThemedIcon as Icon

@Composable
fun ListeningArchetypeSlide(
    stats: WrappedStats,
    archetype: ArchetypeId,
    ambientAnimated: Boolean,
    ambientElapsedMsProvider: () -> Long = { 0L },
    animated: Boolean = ambientAnimated,
    elapsedMsProvider: () -> Long = ambientElapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    val p = LocalWrappedPalette.current
    val clock = elapsedMsProvider
    val v = stats.archetypes[archetype] ?: stats.archetypes.getValue(ArchetypeId.NIGHT_RIDER)
    ScrollableSlideColumn(modifier) {
        Pill(v.archetypeNumber, Modifier.pop(clock, animated))
        Spacer(Modifier.weight(0.5f))
        ShapeBadge(
            shape = Xp.flower(),
            color = p.accent,
            modifier = Modifier.size(184.dp).pop(clock, animated, delayMs = 160L, fromScale = 0.4f),
            shapeModifier = Modifier.spin(ambientElapsedMsProvider, ambientAnimated, periodMs = 22_000L),
        ) {
            Icon(
                if (archetype == ArchetypeId.SUN_BRINGER) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                contentDescription = null,
                tint = p.base,
                modifier = Modifier.size(80.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        Text("You are", style = Xp.soft(30.sp), color = p.fgMuted, modifier = Modifier.pop(clock, animated, delayMs = 320L))
        Text(
            "${v.prefix} ${v.title}",
            style = Xp.hero(if (v.title.length > 14) 60.sp else 78.sp),
            color = p.fg,
            modifier = Modifier.pop(clock, animated, delayMs = 420L, rise = 40.dp),
        )
        val counts = stats.habits.hourlyCounts
        if (counts.size == 24 && counts.any { it > 0 }) {
            val daytime = archetype == ArchetypeId.SUN_BRINGER
            val selected = counts.indices.filter { (it in 5..17) == daytime }.sumOf { counts[it] }
            val hours = if (daytime) "5 AM and 6 PM" else "6 PM and 5 AM"
            Spacer(Modifier.height(12.dp))
            Text(
                "${WrappedMockData.formatCount(selected)} of ${WrappedMockData.formatCount(counts.sum())} plays between $hours.",
                style = Xp.body, color = p.fgMuted, modifier = Modifier.pop(clock, animated, delayMs = 560L),
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            v.quote,
            style = Xp.soft(21.sp),
            color = p.fg,
            modifier = Modifier
                .fillMaxWidth()
                .pop(clock, animated, delayMs = 700L)
                .clip(Xp.Card)
                .background(p.container())
                .padding(20.dp),
        )
    }
}
