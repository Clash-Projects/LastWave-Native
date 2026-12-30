package com.lastwave.app.ui.player

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.compositeOver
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

internal data class PlayingRowColors(val fill: Color, val ink: Color)

/** Keep the normal container when distinct. On Solid Surface the background
 * can be the very same container, so move along the artwork's tonal range. */
internal fun playingRowColors(
    surface: Color,
    ordinary: Color,
    container: Color,
    onContainer: Color,
    accent: Color,
): PlayingRowColors {
    fun contrast(a: Float, b: Float) = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    val base = surface.luminance()
    val row = ordinary.compositeOver(surface).luminance()
    fun distinct(color: Color): Boolean {
        val luma = color.luminance()
        return contrast(luma, base) >= 1.48f && contrast(luma, row) >= 1.35f
    }
    var fill = container
    if (!distinct(fill)) {
        val endpoint = if (base < 0.18f) Color.White else Color.Black
        val tone = lerp(surface, accent, 0.28f)
        for (step in 0..20) {
            fill = lerp(tone, endpoint, step * 0.05f)
            if (distinct(fill)) break
        }
    }
    val lum = fill.luminance()
    val ink = when {
        contrast(onContainer.luminance(), lum) >= 4.5f -> onContainer
        lum > 0.179f -> Color.Black
        else -> Color.White
    }
    return PlayingRowColors(fill, ink)
}
