@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal val PlayerSheetOpenSpec = spring<Float>(
    dampingRatio = 0.88f,
    stiffness = 110f,
    visibilityThreshold = 0.001f,
)

internal val PlayerSheetCloseSpec = spring<Float>(
    dampingRatio = 0.92f,
    stiffness = 95f,
    visibilityThreshold = 0.001f,
)

/** Top corner radius of the sliding sheet in collapsed/transit state. */
internal val PLAYER_SHEET_CORNER_RADIUS = 28.dp

/**
 * Outline for the morphing player card: a rounded rect spanning [left]..[right]
 * horizontally and 0..[height] vertically (layer is already translated to the card top).
 */
internal data class PlayerMorphShape(
    val left: Float,
    val right: Float,
    val height: Float,
    val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): Outline {
        val rect = androidx.compose.ui.geometry.Rect(left, 0f, right, height.coerceAtLeast(0f))
        val r = radius.coerceIn(0f, rect.minDimension / 2f)
        return if (r <= 0.5f) {
            Outline.Rectangle(rect)
        } else {
            Outline.Rounded(androidx.compose.ui.geometry.RoundRect(rect, CornerRadius(r, r)))
        }
    }
}
