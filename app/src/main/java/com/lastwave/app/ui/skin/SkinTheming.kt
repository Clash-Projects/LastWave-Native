package com.lastwave.app.ui.skin

import android.util.Log
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.data.skin.SkinColors
import com.lastwave.app.data.skin.SkinTheme
import com.lastwave.app.ui.theme.LastWaveShapes

/** The skin that is on, or null for LastWave's own look. */
val LocalSkin = staticCompositionLocalOf<Skin?> { null }

fun SkinColor.toColor() = Color(argb.toInt())

/** The scheme with the skin's colours laid over it; roles the skin leaves out keep the scheme's own. */
fun ColorScheme.withSkin(colors: SkinColors, outline: Boolean = false): ColorScheme {
    if (colors.isEmpty) return if (outline) unfilled() else this
    val background = colors.background?.toColor() ?: this.background
    val surface = colors.surface?.toColor() ?: colors.background?.toColor() ?: this.surface
    val container = colors.container?.toColor() ?: colors.surface?.toColor()?.let { lerp(it, inkOn(it), 0.06f) }
    val ink = colors.ink?.toColor() ?: onSurface
    val muted = colors.muted?.toColor() ?: colors.ink?.toColor()?.copy(alpha = 0.7f) ?: onSurfaceVariant
    val accent = colors.accent?.toColor() ?: primary
    val onAccent = colors.onAccent?.toColor() ?: colors.accent?.toColor()?.let(::inkOn) ?: onPrimary
    val line = colors.line?.toColor() ?: colors.ink?.toColor()?.copy(alpha = 0.3f) ?: this.outline
    return copy(
        background = background,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceDim = colors.surface?.toColor() ?: surfaceDim,
        surfaceBright = container?.let { lerp(it, ink, 0.08f) } ?: surfaceBright,
        surfaceVariant = container ?: surfaceVariant,
        onSurfaceVariant = muted,
        surfaceContainerLowest = colors.surface?.toColor() ?: surfaceContainerLowest,
        surfaceContainerLow = container?.let { lerp(surface, it, 0.5f) } ?: surfaceContainerLow,
        surfaceContainer = container ?: surfaceContainer,
        surfaceContainerHigh = container?.let { lerp(it, ink, 0.04f) } ?: surfaceContainerHigh,
        surfaceContainerHighest = container?.let { lerp(it, ink, 0.08f) } ?: surfaceContainerHighest,
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = colors.accent?.toColor()?.let { lerp(surface, it, 0.35f) } ?: primaryContainer,
        onPrimaryContainer = colors.accent?.toColor()?.let { ink } ?: onPrimaryContainer,
        inversePrimary = colors.accent?.toColor() ?: inversePrimary,
        surfaceTint = colors.accent?.toColor() ?: surfaceTint,
        outline = line,
        outlineVariant = colors.line?.toColor()?.copy(alpha = 0.5f) ?: colors.ink?.toColor()?.copy(alpha = 0.15f) ?: outlineVariant,
        error = colors.error?.toColor() ?: error,
    ).let { if (outline) it.unfilled() else it }
}

// Outline skins draw cards as lines, so every container fill drops to the plain surface.
private fun ColorScheme.unfilled() = copy(
    surfaceVariant = surface,
    surfaceContainerLowest = surface,
    surfaceContainerLow = surface,
    surfaceContainer = surface,
    surfaceContainerHigh = surface,
    surfaceContainerHighest = surface,
)

internal fun inkOn(color: Color) = if (color.luminance() > 0.5f) Color.Black else Color.White

/** False while the skin asks for no colour washes from cover art. */
@Composable
fun skinAllowsCoverTint(): Boolean = LocalSkin.current?.theme?.coverTint != false

/** True when a skin's background needs dark status-bar icons. */
fun SkinColors.wantsDarkBarIcons(): Boolean? = background?.toColor()?.let { it.luminance() > 0.5f }

/** Material corner radii for the skin, from LastWave's own 8/12/18/24/30 scale. */
fun SkinTheme.shapes(): Shapes {
    val scale = cornerFactor()
    if (scale == 1f) return LastWaveShapes
    fun r(base: Float) = RoundedCornerShape((base * scale).dp)
    return Shapes(extraSmall = r(8f), small = r(12f), medium = r(18f), large = r(24f), extraLarge = r(30f))
}

/** Every style of [this] drawn in [family]. */
fun Typography.withFontFamily(family: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}

/**
 * A font file from the skin, loaded up front: a broken file then just keeps the
 * app's font, where a lazily loaded one would throw mid-layout on every start.
 */
@Composable
fun rememberSkinFont(skin: Skin?, path: String?): FontFamily? = remember(skin?.dir, skin?.stamp, path) {
    val file = skin?.file(path) ?: return@remember null
    runCatching {
        FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromFile(file)))
    }.onFailure { Log.w("SkinTheming", "skin font $path unreadable", it) }.getOrNull()
}
