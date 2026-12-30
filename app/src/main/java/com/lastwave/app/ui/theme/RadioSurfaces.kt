package com.lastwave.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.lastwave.app.ui.feed.cards.tintFromColor

internal val LocalRadioSurfaces = staticCompositionLocalOf<RadioSurfaces?> { null }

// Infinite Radio samples its cover. Other surfaces have no cover, so use the
// active palette through the same muted hue extraction, once per theme.
internal class RadioSurfaces(val original: ColorScheme, dark: Boolean) {
    val start = original.surfaceContainerLow
    private val tint = tintFromColor(original.primary.toArgb())
    private val strength = if (dark) 0.26f else 0.12f
    fun end(ink: Color = tint) = lerp(start, ink, strength)
    val wash = Brush.linearGradient(listOf(start, end()))
    val midpoint = lerp(start, end(), 0.5f)

    // Small/repeated surfaces use the midpoint, keeping each elevation distinct.
    // The black canvas and all foreground, semantic and selected roles stay intact.
    private fun tone(color: Color, amount: Float) = lerp(color, midpoint, amount)
    private fun page(color: Color) = if (color == Color.Black) color else tone(color, 0.14f)
    val scheme = original.copy(
        background = page(original.background),
        surface = page(original.surface),
        surfaceContainerLow = midpoint,
        surfaceContainer = tone(original.surfaceContainer, 0.72f),
        surfaceContainerHigh = tone(original.surfaceContainerHigh, 0.56f),
        surfaceContainerHighest = tone(original.surfaceContainerHighest, 0.32f),
        surfaceVariant = tone(original.surfaceVariant, 0.38f),
    )
}

@Composable
internal fun Modifier.radioSection(): Modifier {
    val tones = LocalRadioSurfaces.current ?: return this
    if (tones.scheme !== MaterialTheme.colorScheme) return this
    return if (LocalRenderingPolicy.current == RenderingPolicy.Performance) background(tones.midpoint)
        else background(tones.wash)
}
