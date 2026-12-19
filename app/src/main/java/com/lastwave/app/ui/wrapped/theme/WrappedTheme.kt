package com.lastwave.app.ui.wrapped.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import com.lastwave.app.ui.wrapped.data.SlidePalette
import com.lastwave.app.ui.wrapped.data.WrappedPalettes

val LocalWrappedPalette = staticCompositionLocalOf { WrappedPalettes.slides.first() }
val LocalWrappedAnimated = staticCompositionLocalOf { true }

@Composable
fun WrappedTheme(
    palette: SlidePalette,
    animated: Boolean,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalDensity provides rememberDesignWidthDensity(),
        LocalWrappedPalette provides palette,
        LocalWrappedAnimated provides animated,
        LocalContentColor provides palette.fg,
        content = content,
    )
}

/** Width the slides' fixed type and badge sizes were laid out for (a Pixel-class phone). */
private const val DESIGN_WIDTH_DP = 411f

/**
 * Slides are fixed posters, so on narrower phones (OnePlus at 360dp) quote cards
 * clipped and the peak hour overflowed its badge. Scale the whole story to fit instead.
 */
@Composable
private fun rememberDesignWidthDensity(): Density {
    val density = LocalDensity.current
    val widthPx = LocalWindowInfo.current.containerSize.width
    return remember(density, widthPx) {
        val widthDp = widthPx / density.density
        if (widthDp <= 0f || widthDp >= DESIGN_WIDTH_DP) density
        else Density(density.density * widthDp / DESIGN_WIDTH_DP, density.fontScale)
    }
}
