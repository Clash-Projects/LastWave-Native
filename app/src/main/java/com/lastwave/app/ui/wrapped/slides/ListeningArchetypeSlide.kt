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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon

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
    SlideColumn(modifier) {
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
