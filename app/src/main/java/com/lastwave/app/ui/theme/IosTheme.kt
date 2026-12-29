package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Rapleify 115cdd8, Theme.kt and Color.kt (GPL-3.0-or-later).
internal val IosShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

// Only neutral roles change. The user's accent, player palette and contrast pairs stay together.
internal fun ColorScheme.iosSurfaces(dark: Boolean, amoled: Boolean): ColorScheme {
    val black = dark && amoled
    val base = when {
        black -> Color.Black
        dark -> Color(0xFF0D0D0F)
        else -> Color(0xFFF6F6F8)
    }
    val ink = if (dark) Color(0xFFF8F8FA) else Color(0xFF101012)
    fun tone(light: Long, night: Long, oled: Long) = Color(if (black) oled else if (dark) night else light)
    return copy(
        background = base, surface = base, onBackground = ink, onSurface = ink,
        surfaceContainerLowest = tone(0xFFFFFFFF, 0xFF161618, 0xFF050505),
        surfaceContainerLow = tone(0xFFFFFFFF, 0xFF1C1C1E, 0xFF0C0C0C),
        surfaceContainer = tone(0xFFF6F6F9, 0xFF242426, 0xFF121212),
        surfaceContainerHigh = tone(0xFFE8E8ED, 0xFF2C2C2E, 0xFF191919),
        surfaceContainerHighest = tone(0xFFD9D9DF, 0xFF48484A, 0xFF232323),
        surfaceVariant = tone(0xFFECECF1, 0xFF2C2C2E, 0xFF191919),
        onSurfaceVariant = if (dark) Color(0xFFB7B7BF) else Color(0xFF606068),
    )
}


// Keep OLED pages black. Raise only surfaces which would otherwise merge into the
// page, retaining the hue of artwork, wallpaper and brand palettes.
internal fun ColorScheme.amoledLayers(): ColorScheme {
    fun Color.raised(floor: Float): Color {
        // The floor is an opacity, not an Oklab interpolation fraction.
        val neutral = onSurface.copy(alpha = floor).compositeOver(Color.Black)
        return if (luminance() >= neutral.luminance()) this else copy(alpha = 0.12f).compositeOver(neutral)
    }
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = surfaceContainerLow.raised(0.145f),
        surfaceContainer = surfaceContainer.raised(0.19f),
        surfaceContainerHigh = surfaceContainerHigh.raised(0.24f),
        surfaceContainerHighest = surfaceContainerHighest.raised(0.30f),
        surfaceVariant = surfaceVariant.raised(0.225f),
        outlineVariant = outlineVariant.raised(0.34f),
    )
}

// Keep the sheet below every row tone, even when a caller uses surfaceContainerHigh.
internal val ColorScheme.oledPanel: Color
    get() = onSurface.copy(alpha = 0.075f).compositeOver(Color.Black)

internal val ColorScheme.segmentSurface: Color
    get() = if (background == Color.Black) surfaceContainerHigh else surfaceContainerLow

// Sheet rows need their own elevation even where iOS maps both low surfaces to white.
internal val ColorScheme.floatingSegment: Color
    get() = if (background == Color.Black) surfaceContainerHigh
    else onSurface.copy(alpha = if (onSurface.red > surface.red) 0.115f else 0.085f)
        .compositeOver(surfaceContainerLow)
