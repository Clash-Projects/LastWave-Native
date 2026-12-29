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

internal val LocalSelectedUtility = compositionLocalOf<SelectedUtility?> { null }

internal data class SelectedUtility(val fill: Color, val ink: Color)

internal fun selectedUtility(
    surface: Color,
    accent: Color,
    ios: Boolean,
    solid: Boolean,
    monetDark: Boolean,
): SelectedUtility? {
    val fill = when {
        !ios && monetDark -> surface
        ios && solid -> androidx.compose.ui.graphics.lerp(surface, accent, 0.32f)
        else -> return null
    }
    return SelectedUtility(fill, if (fill.luminance() > 0.179f) Color.Black else Color.White)
}
