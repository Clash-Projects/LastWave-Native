package com.lastwave.wear.ui.theme

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DefaultAccent = Color(0xFFFF6B6B)

val LocalArtworkAccentColor = compositionLocalOf { DefaultAccent }

private fun buildOledColorScheme(accent: Color): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(accent.toArgb(), hsl)
    // Keep accent vivid and legible on pure OLED black
    hsl[1] = hsl[1].coerceIn(0.48f, 0.85f)
    hsl[2] = hsl[2].coerceIn(0.58f, 0.74f)
    val primary = Color(ColorUtils.HSLToColor(hsl))
    val onPrimary = if (primary.luminance() > 0.45f) Color(0xFF101012) else Color.White

    val containerHsl = floatArrayOf(hsl[0], (hsl[1] * 0.65f).coerceAtMost(0.55f), 0.18f)
    val primaryContainer = Color(ColorUtils.HSLToColor(containerHsl))
    val onPrimaryContainer = Color(0xFFF4F4F6)

    val secondary = Color(ColorUtils.HSLToColor(floatArrayOf((hsl[0] + 35f) % 360f, 0.45f, 0.70f)))
    val secondaryContainer = Color(ColorUtils.HSLToColor(floatArrayOf((hsl[0] + 35f) % 360f, 0.35f, 0.16f)))

    return ColorScheme(
        primary = primary,
        primaryDim = primary.copy(alpha = 0.78f),
        primaryContainer = primaryContainer,
        onPrimary = onPrimary,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryDim = secondary.copy(alpha = 0.78f),
        secondaryContainer = secondaryContainer,
        onSecondary = Color(0xFF101012),
        onSecondaryContainer = Color(0xFFECEEF2),
        tertiary = Color(0xFFFFB4A2),
        tertiaryDim = Color(0xFFD99585),
        tertiaryContainer = Color(0xFF42221C),
        onTertiary = Color(0xFF280D08),
        onTertiaryContainer = Color(0xFFFFDAD3),
        surfaceContainerLow = Color(0xFF101114),
        surfaceContainer = Color(0xFF17191D),
        surfaceContainerHigh = Color(0xFF22252B),
        onSurface = Color(0xFFF3F4F6),
        onSurfaceVariant = Color(0xFFA6ACB6),
        outline = Color(0xFF3E434D),
        outlineVariant = Color(0xFF262A32),
        background = Color.Black,
        onBackground = Color(0xFFF3F4F6),
        error = Color(0xFFFF897D),
        errorContainer = Color(0xFF4D1A16),
        onError = Color(0xFF2E0704),
        onErrorContainer = Color(0xFFFFDAD6),
    )
}

@Composable
fun LastWaveWearTheme(
    artworkUrl: String?,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var targetAccent by remember { mutableStateOf(DefaultAccent) }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            targetAccent = DefaultAccent
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(64, 64)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                withContext(Dispatchers.Default) {
                    val palette = Palette.from(bitmap).maximumColorCount(12).generate()
                    val swatch = palette.vibrantSwatch
                        ?: palette.lightVibrantSwatch
                        ?: palette.mutedSwatch
                        ?: palette.dominantSwatch
                    swatch?.rgb?.let { Color(it) }
                }
            }.getOrNull()
        }
        targetAccent = extracted ?: DefaultAccent
    }

    val animatedAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 450),
        label = "wearAccent",
    )

    val colorScheme = remember(targetAccent) { buildOledColorScheme(targetAccent) }

    CompositionLocalProvider(LocalArtworkAccentColor provides animatedAccent) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
