package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.compositeOver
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

// Derive the shared wash once per palette. On AMOLED the source scheme
// already darkens each elevation, so averaging them again erases the gaps.
internal class RadioSurfaces(val original: ColorScheme, private val dark: Boolean) {
    private val oled = dark && original.background == Color.Black
    private fun raised(color: Color, amount: Float) =
        original.onSurface.copy(alpha = amount).compositeOver(color)
    val start = if (oled) raised(original.surfaceContainer, 0.05f) else original.surfaceContainerLow
    private val tint = tintFromColor(original.primary.toArgb())
    fun end() = lerp(start, tint, if (dark) 0.26f else 0.12f)
    val wash = Brush.linearGradient(listOf(start, end()))
    val midpoint = lerp(start, end(), 0.5f)

    private fun tone(color: Color, amount: Float) = lerp(color, midpoint, amount)
    val scheme = if (oled) original.copy(
        surfaceContainerLow = raised(original.surfaceContainerLow, 0.03f),
        surfaceContainer = midpoint,
        surfaceContainerHigh = raised(original.surfaceContainerHigh, 0.065f),
        surfaceContainerHighest = raised(original.surfaceContainerHighest, 0.08f),
        surfaceVariant = raised(original.surfaceVariant, 0.05f),
    ) else original.copy(
        background = tone(original.background, 0.14f),
        surface = tone(original.surface, 0.14f),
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
