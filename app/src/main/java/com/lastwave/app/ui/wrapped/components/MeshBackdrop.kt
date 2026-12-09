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
import kotlin.math.max
import kotlin.math.sin

/**
 * Mesh-gradient backdrop: four soft fields from one tonal family drift on slow paths and blend into
 * each other. Plain Canvas radial gradients, so it renders the same on every supported phone.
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
    val c4 by animateColorAsState(palette.accent, spec, label = "amb4")

    Box(modifier.fillMaxSize().background(base)) {
        Canvas(Modifier.fillMaxSize()) {
            val t = if (animated) elapsedMsProvider() / 1000f else 0f
            val r = max(size.width, size.height)
            // Four colour fields on slow Lissajous paths; periods are coprime so the wash never repeats visibly.
            val fields = listOf(
                Triple(c1, 0.15f to 0.15f, 1f),
                Triple(c2, 0.90f to 0.42f, 0.95f),
                Triple(c3, 0.25f to 0.88f, 0.95f),
                Triple(c4, 0.80f to 1.00f, 0.30f),
            )
            fields.forEachIndexed { i, (color, origin, alpha) ->
                val k = i + 1
                val center = Offset(
                    x = size.width * (origin.first + 0.16f * sin(t * 0.11f * k + k)),
                    y = size.height * (origin.second + 0.10f * cos(t * 0.07f * (5 - k) + k * 2)),
                )
                val radius = r * (0.62f + 0.06f * sin(t * 0.09f + k))
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to color.copy(alpha = alpha),
                        0.5f to color.copy(alpha = alpha * 0.5f),
                        1f to Color.Transparent,
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        }

        if (decorIndex != null) GiantShape(decorIndex, c4, elapsedMsProvider, animated)

        // Legibility scrim: deepen top and bottom so chrome and copy always read.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to base.copy(alpha = 0.45f),
                        0.22f to Color.Transparent,
                        0.7f to Color.Transparent,
                        1f to base.copy(alpha = 0.6f),
                    ),
                ),
        )
    }
}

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
                .background(tint.copy(alpha = 0.13f)),
        )
    }
}
