package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.ShapeBadge
import com.lastwave.app.ui.wrapped.components.Xp
import com.lastwave.app.ui.wrapped.components.pop
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

internal const val INTRO_REVEAL_MS = 1_800L

@Composable
internal fun WrappedIntroSlide(year: Int, animated: Boolean, clock: () -> Long, onStart: () -> Unit, sourceStatusNote: String? = null) {
    BoxWithConstraints(
        Modifier.fillMaxSize().safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 60.dp, bottom = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        val wide = maxWidth >= 540.dp && maxWidth > maxHeight
        val availableHeight = maxHeight
        val side = minOf(if (wide) maxWidth * 0.34f else maxWidth * 0.54f, maxHeight * if (wide) 0.78f else 0.40f, 240.dp)
            .coerceAtLeast(88.dp)
        Column(
            Modifier.widthIn(max = 860.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = availableHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    IntroMark(side, animated, clock)
                    IntroTitles(year, animated, clock, onStart, sourceStatusNote, Modifier.weight(1f))
                }
            } else {
                IntroMark(side, animated, clock)
                Spacer(Modifier.height(20.dp))
                IntroTitles(year, animated, clock, onStart, sourceStatusNote)
            }
        }
    }
}

@Composable
private fun IntroMark(side: Dp, animated: Boolean, clock: () -> Long) {
    val p = LocalWrappedPalette.current
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        ShapeBadge(
            Xp.flower(), p.stops.third, Modifier.fillMaxSize().pop(clock, animated, durationMs = 980, fromScale = 0.32f),
            shapeModifier = Modifier.graphicsLayer {
                val reveal = WrappedTimeMath.finiteProgress(clock(), 1_080L, WrappedMotionSpec.EditorialSettleEase, animated = animated)
                rotationZ = -64f * (1f - reveal)
            },
        )
        ShapeBadge(
            Xp.cookie12(), p.stops.second,
            Modifier.fillMaxSize(0.83f).pop(clock, animated, delayMs = 80, durationMs = 920, fromScale = 0.48f),
            shapeModifier = Modifier.graphicsLayer {
                val reveal = WrappedTimeMath.finiteProgress(clock(), 920L, WrappedMotionSpec.EditorialEaseOut, 80L, animated)
                rotationZ = 12f + 52f * (1f - reveal)
            },
        )
        Image(
            painterResource(R.drawable.wrapped_logo_default), contentDescription = null,
            modifier = Modifier.fillMaxSize(0.62f).pop(clock, animated, delayMs = 130, durationMs = 860, rise = 12.dp),
        )
    }
}

@Composable
private fun IntroTitles(year: Int, animated: Boolean, clock: () -> Long, onStart: () -> Unit, sourceStatusNote: String?, modifier: Modifier = Modifier) {
    val p = LocalWrappedPalette.current
    BoxWithConstraints(modifier.widthIn(max = 520.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val nameSize = with(density) { (maxWidth / 4.4f).toSp() }.value.coerceAtMost(80f).sp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LastWave", style = Xp.hero(nameSize), color = p.fg, modifier = Modifier.pop(clock, animated, 240L))
            Box(Modifier.clipToBounds().padding(vertical = 4.dp)) {
                Text(
                    "$year Wrapped", style = Xp.soft(nameSize * 0.55f), color = p.accent,
                    modifier = Modifier.graphicsLayer {
                        val reveal = WrappedTimeMath.finiteProgress(clock(), 840L, WrappedMotionSpec.EditorialEaseOut, 470L, animated)
                        translationY = size.height * (1f - reveal)
                        alpha = reveal
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                sourceStatusNote ?: "Your year is waiting for you", style = Xp.body, color = p.fgMuted, textAlign = TextAlign.Center,
                modifier = Modifier.pop(clock, animated, 780L, rise = 12.dp),
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.heightIn(min = 56.dp).pop(clock, animated, 1_020L, rise = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.base),
            ) {
                Text("Start Wrapped", style = Xp.title)
                Spacer(Modifier.width(12.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
            }
        }
    }
}
