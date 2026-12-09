package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.lastwave.app.ui.wrapped.data.SlidePalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * Backdrop in the style of an M3 Expressive dynamic-colour page: the scheme's surface, with three
 * container-tone glows bleeding in from the corners and one giant expressive shape. Plain Canvas
 * radial gradients, so it renders the same on every supported phone.
 */
@Composable
fun MeshBackdrop(
    palette: SlidePalette,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    modifier: Modifier = Modifier,
    decorIndex: Int? = null,
) {
    val spec = tween<Color>(900)
    val base by animateColorAsState(palette.base, spec, label = "ambBase")
    val c1 by animateColorAsState(palette.stops.first, spec, label = "amb1")
    val c2 by animateColorAsState(palette.stops.second, spec, label = "amb2")
    val c3 by animateColorAsState(palette.stops.third, spec, label = "amb3")
    val decorTint by animateColorAsState(palette.stops.first, spec, label = "ambDecor")

    Box(modifier.fillMaxSize().background(base)) {
        Canvas(Modifier.fillMaxSize()) {
            val t = if (animated) elapsedMsProvider() / 1000f else 0f
            val w = size.width
            // Corner glows in the three container tones, like an M3 Expressive dynamic-colour page:
            // primary top-left, the second tone right, the third bottom. Each drifts a little.
            val glows = listOf(
                Glow(c1, 0.08f, -0.08f, 1.45f, 0.75f),
                Glow(c2, 1.08f, 0.22f, 1.20f, 0.60f),
                Glow(c3, 0.30f, 1.10f, 1.30f, 0.65f),
            )
            glows.forEachIndexed { i, g ->
                val k = i + 1
                val center = Offset(
                    x = w * (g.x + 0.07f * sin(t * 0.10f * k + k)),
                    y = size.height * (g.y + 0.04f * cos(t * 0.08f * (4 - k) + k)),
                )
                val radius = w * g.radius * (1f + 0.05f * sin(t * 0.12f + k))
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to g.color.copy(alpha = g.alpha),
                        0.62f to Color.Transparent,
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        }

        if (decorIndex != null) GiantShape(decorIndex, decorTint, elapsedMsProvider, animated)

        // Soft floor so the footer always reads.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.78f to Color.Transparent, 1f to base.copy(alpha = 0.55f))),
        )
    }
}

private data class Glow(val color: Color, val x: Float, val y: Float, val radius: Float, val alpha: Float)

/** One oversized expressive shape per slide, half off-screen and slowly turning, so no slide feels empty. */
@Composable
private fun BoxScope.GiantShape(index: Int, tint: Color, clock: () -> Long, animated: Boolean) {
    val shape = when (index % 5) {
        0 -> Xp.cookie12()
        1 -> Xp.flower()
        2 -> Xp.sunny()
        3 -> Xp.burst()
        else -> Xp.cookie()
    }
    val topEnd = index % 2 == 0
    BoxWithConstraints(Modifier.matchParentSize()) {
        val side = maxWidth * 1.15f
        Box(
            Modifier
                .align(if (topEnd) Alignment.TopEnd else Alignment.BottomStart)
                .offset(x = if (topEnd) side * 0.42f else -side * 0.42f, y = if (topEnd) -side * 0.18f else side * 0.22f)
                .size(side)
                .spin(clock, animated, periodMs = 70_000L, reverse = !topEnd)
                .clip(shape)
                .background(tint.copy(alpha = 0.55f)),
        )
    }
}
