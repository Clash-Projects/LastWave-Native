package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.IndexMark
import com.lastwave.app.ui.wrapped.components.MetaPair
import com.lastwave.app.ui.wrapped.components.MiniSpectrum
import com.lastwave.app.ui.wrapped.components.Prism
import com.lastwave.app.ui.wrapped.components.DrawnHairline
import com.lastwave.app.ui.wrapped.components.Rise
import com.lastwave.app.ui.wrapped.components.chromeSheen
import com.lastwave.app.ui.wrapped.components.glassSweep
import com.lastwave.app.ui.wrapped.components.PrismType
import com.lastwave.app.ui.wrapped.components.prismCapsule
import com.lastwave.app.ui.wrapped.components.prismGlass
import com.lastwave.app.ui.wrapped.components.prismReveal
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats

@Composable
fun OpeningSlide(
    stats: WrappedStats,
    totalSlides: Int,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val year = stats.year.toString()
    val head = year.take(2)
    val tail = year.drop(2)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val numeralSp = (maxWidth.value * 0.50f).coerceIn(150f, 210f).sp
        val tailIndent = maxWidth * 0.34f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            IndexMark(
                index = 0,
                label = "Overture",
                trailing = "${WrappedMockData.slideOrder(totalSlides - 1)} chapters",
                clock = elapsedMsProvider,
                animated = animated,
                modifier = Modifier.prismReveal(elapsedMsProvider, animated, delayMs = 0L),
            )

            // Sculptural year: two hairline chrome numerals set against each other, wordmark threaded through.
            Box(modifier = Modifier.fillMaxWidth()) {
                Box {
                    Text(
                        text = head,
                        style = PrismType.numeral(numeralSp),
                        modifier = Modifier
                            // Optical hang: pull the hairline figures left so their stems align with the text column.
                            .offset(x = -(numeralSp.value * 0.045f).dp)
                            .chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 1_500L)
                            .graphicsLayer {
                            val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1400L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
                            alpha = p
                            translationX = (1f - p) * -60.dp.toPx()
                        },
                    )
                    Text(
                        text = tail,
                        style = PrismType.numeral(numeralSp),
                        modifier = Modifier
                            .padding(start = tailIndent, top = (numeralSp.value * 0.62f).dp)
                            .chromeSheen(elapsedMsProvider, ambientAnimated, delayMs = 1_750L)
                            .graphicsLayer {
                                val p = WrappedTimeMath.finiteProgress(elapsedMsProvider(), 1400L, WrappedMotionSpec.EditorialEaseOut, delayMs = 180L, animated = animated)
                                alpha = p
                                translationX = (1f - p) * 60.dp.toPx()
                            },
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 8.dp),
                ) {
                    Rise(elapsedMsProvider, animated, delayMs = 650L) {
                        Text(text = "Wrapped", style = PrismType.serif(54.sp).copy(color = Prism.Ink))
                    }
                    Spacer(Modifier.height(6.dp))
                    Rise(elapsedMsProvider, animated, delayMs = 820L) {
                        Text(text = "LASTWAVE / ANNUAL LISTENING ARCHIVE", style = PrismType.mono)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rise(elapsedMsProvider, animated, delayMs = 950L) {
                        Text(text = stats.opening.headline, style = PrismType.headline(30.sp))
                    }
                    Rise(elapsedMsProvider, animated, delayMs = 1_080L) {
                        Text(text = stats.opening.subheadline, style = PrismType.serif(20.sp))
                    }
                }

                // Instrument strip: the year in three readings, with a live signal glyph.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1150L)
                        .prismGlass()
                        .glassSweep(elapsedMsProvider, animated, delayMs = 1_350L)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MetaPair("Minutes", WrappedMockData.formatCount(stats.minutes), Modifier.weight(1f))
                    MetaPair("Tracks", WrappedMockData.formatCount(stats.uniqueTracks), Modifier.weight(1f))
                    MetaPair("Artists", WrappedMockData.formatCount(stats.uniqueArtists), Modifier.weight(1f))
                    MiniSpectrum(
                        seed = stats.year,
                        bars = 10,
                        elapsedMsProvider = ambientElapsedMsProvider,
                        animated = ambientAnimated,
                        modifier = Modifier.size(width = 38.dp, height = 22.dp),
                    )
                }

                DrawnHairline(elapsedMsProvider, animated, delayMs = 1_250L, modifier = Modifier.fillMaxWidth())

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .prismReveal(elapsedMsProvider, animated, delayMs = 1300L),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stats.opening.archiveLabel.uppercase(),
                        style = PrismType.mono,
                        maxLines = 1,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Row(
                        modifier = Modifier
                            .prismCapsule(primary = true)
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button, onClick = onNext)
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "BEGIN",
                            style = PrismType.mono.copy(color = Prism.Ink, fontWeight = FontWeight.Bold, letterSpacing = 3.sp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Begin story",
                            tint = Prism.Cyan,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}
