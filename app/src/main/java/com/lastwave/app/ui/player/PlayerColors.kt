package com.lastwave.app.ui.player

import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** Artwork uses white overlays; a solid surface supplies its matching on-surface color. */
internal val LocalPlayerForeground = compositionLocalOf { Color.White }

/** Solid tonal container & content colors for Now Playing buttons when not over Canvas/Video/Glass. */
internal val LocalPlayerButtonContainer = compositionLocalOf<Color?> { null }
internal val LocalPlayerButtonContent = compositionLocalOf<Color?> { null }

internal val LocalMonetUtilitySurface = compositionLocalOf<Color?> { null }

internal val LocalIosSolidUtility = compositionLocalOf { false }

internal data class SelectedUtility(val fill: Color, val ink: Color)

internal fun selectedUtility(surface: Color?, ios: Boolean, solid: Boolean): SelectedUtility? {
    if (surface == null) return null
    return when {
        ios && solid -> {
            val dark = surface.luminance() < 0.18f
            val ink = if (dark) Color.Black else Color.White
            val light = if (dark) 0.64f else 0f
            SelectedUtility(Color(
                red = surface.red * 0.36f + light,
                green = surface.green * 0.36f + light,
                blue = surface.blue * 0.36f + light,
            ), ink)
        }
        // Dark Monet. Scale the current shade equally across channels to retain its hue.
        !ios && !solid -> SelectedUtility(
            Color(surface.red * 0.8f, surface.green * 0.8f, surface.blue * 0.8f), Color.White,
        )
        else -> null
    }
}
