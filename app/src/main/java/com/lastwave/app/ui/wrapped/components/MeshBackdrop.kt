package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
                Triple(c1, 0.20f to 0.18f, 0.80f),
                Triple(c2, 0.85f to 0.40f, 0.70f),
                Triple(c3, 0.30f to 0.85f, 0.75f),
                Triple(c4, 0.75f to 0.95f, 0.38f),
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
                        0.55f to color.copy(alpha = alpha * 0.35f),
                        1f to Color.Transparent,
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        }

        // Legibility scrim: deepen top and bottom so chrome and copy always read.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to base.copy(alpha = 0.55f),
                        0.25f to base.copy(alpha = 0.12f),
                        0.65f to base.copy(alpha = 0.22f),
                        1f to base.copy(alpha = 0.78f),
                    ),
                ),
        )
    }
}
