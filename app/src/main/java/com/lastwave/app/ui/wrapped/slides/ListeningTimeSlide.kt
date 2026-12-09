package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.MiniSpectrum
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.DrawnHairline
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.RollingNumber
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats

@Composable
fun ListeningTimeSlide(
    stats: WrappedStats,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val digits = WrappedMockData.formatCount(stats.minutes).length.coerceAtLeast(3)
        // Hairline numerals run ~0.5em wide: size the hero so the whole figure spans the column.
        val heroSp = ((maxWidth.value - 48f) / (digits * 0.50f)).coerceIn(64f, 132f).sp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                IndexMark(
                    index = 1,
                    label = "Listening_Time",
                    trailing = "Y${stats.year}",
                    clock = elapsedMsProvider,
                    animated = animated,
                    modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
                )
                Rise(elapsedMsProvider, animated, delayMs = 160L, modifier = Modifier.widthIn(max = 320.dp)) {
                    Text(text = stats.listeningTimeHeadline, style = PrismType.serif(26.sp).copy(color = Prism.Ink))
                }
            }

            Column {
                RollingNumber(
                    value = stats.minutes,
                    textStyle = PrismType.numeral(heroSp),
                    color = Color.Unspecified,
                    animated = animated,
                    durationMs = 1900,
                    delayMs = 250,
                    staggerMs = 70,
                    turns = 2,
                    cellHeightFactor = 1.02f,
                    elapsedMsProvider = elapsedMsProvider,
                    modifier = Modifier
                        .offset(x = -(heroSp.value * 0.045f).dp)
                        .chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 2_300L),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1500L),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(text = "MIN", style = PrismType.mono.copy(color = Prism.Cyan))
                    DrawnHairline(elapsedMsProvider, animated, delayMs = 1_550L, modifier = Modifier.weight(1f))
                    Text(text = stats.daysEquivText.uppercase(), style = PrismType.mono.copy(color = Prism.Silver), maxLines = 1)
                }
                Spacer(Modifier.height(18.dp))
                // Ornamental signal trace (not data): a wide frequency field under the figure.
                MiniSpectrum(
                    seed = stats.minutes,
                    bars = 48,
                    elapsedMsProvider = ambientElapsedMsProvider,
                    animated = ambientAnimated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1650L),
                )
                if (stats.hasEstimatedDuration) {
                    Spacer(Modifier.height(10.dp))
                    Text(text = "INCLUDES ESTIMATED TRACK LENGTHS", style = PrismType.mono.copy(fontSize = 8.5.sp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatModule(stats.uniqueTracks, "Tracks", 1, 1800L, animated, elapsedMsProvider, Modifier.weight(1f))
                StatModule(stats.uniqueArtists, "Artists", 2, 1920L, animated, elapsedMsProvider, Modifier.weight(1f))
                StatModule(stats.activeDays, "Active_Days", 3, 2040L, animated, elapsedMsProvider, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatModule(
    value: Int,
    label: String,
    ordinal: Int,
    delayMs: Long,
    animated: Boolean,
    elapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .prismReveal(elapsedMsProvider, animated, delayMs = delayMs)
            .prismGlass()
            .glassSweep(elapsedMsProvider, animated, delayMs = delayMs + 250L)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(text = "0$ordinal", style = PrismType.mono.copy(color = Prism.Cyan, fontSize = 8.sp))
        Spacer(Modifier.height(10.dp))
        RollingNumber(
            value = value,
            textStyle = PrismType.sculpt(24.sp),
            color = Color.Unspecified,
            animated = animated,
            durationMs = 900,
            delayMs = delayMs.toInt(),
            staggerMs = 40,
            elapsedMsProvider = elapsedMsProvider,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = label.uppercase(), style = PrismType.mono.copy(fontSize = 8.sp, letterSpacing = 1.6.sp), maxLines = 1)
    }
}
