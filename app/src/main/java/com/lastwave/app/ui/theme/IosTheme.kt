package com.lastwave.app.ui.theme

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
        else -> Color(0xFFF2F2F7)
    }
    val ink = if (dark) Color(0xFFF8F8FA) else Color(0xFF19191C)
    fun tone(light: Long, night: Long, oled: Long) = Color(if (black) oled else if (dark) night else light)
    return copy(
        background = base, surface = base, onBackground = ink, onSurface = ink,
        surfaceContainerLowest = tone(0xFFFFFFFF, 0xFF161618, 0xFF050505),
        surfaceContainerLow = tone(0xFFFFFFFF, 0xFF1C1C1E, 0xFF0C0C0C),
        surfaceContainer = tone(0xFFF6F6F9, 0xFF242426, 0xFF121212),
        surfaceContainerHigh = tone(0xFFECECF1, 0xFF2C2C2E, 0xFF191919),
        surfaceContainerHighest = tone(0xFFD9D9DF, 0xFF48484A, 0xFF232323),
        surfaceVariant = tone(0xFFECECF1, 0xFF2C2C2E, 0xFF191919),
        onSurfaceVariant = if (dark) Color(0xFFB7B7BF) else Color(0xFF606068),
    )
}
