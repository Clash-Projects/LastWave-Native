package com.lastwave.app.ui.wrapped.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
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
        LocalWrappedPalette provides palette,
        LocalWrappedAnimated provides animated,
        LocalContentColor provides palette.fg,
        content = content,
    )
}
