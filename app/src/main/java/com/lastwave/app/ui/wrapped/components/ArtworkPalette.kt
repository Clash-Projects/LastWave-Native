package com.lastwave.app.ui.wrapped.components

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import com.lastwave.app.data.repository.NowPlayingPaletteExtractor
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import com.lastwave.app.ui.wrapped.data.SlidePalette
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

private val hueCache = ConcurrentHashMap<String, Float>()
private val schemeCache = ConcurrentHashMap<Int, ColorScheme>()
private const val NO_HUE = -1f

/**
 * The slide's Material 3 dark scheme, seeded from its artwork's hue (or [presetHue] when there is
 * no art or the art is grey). Surface is the base, three container tones on analogous hues glow
 * in from the corners and fill the cards, and primary is the accent: the same recipe as an M3
 * Expressive dynamic-colour page.
 */
@Composable
fun rememberSlidePalette(artworkUrl: String?, preset: SlidePalette, presetHue: Float): SlidePalette {
    val url = artworkUrl?.takeIf(String::isNotBlank)
    val context = LocalContext.current
    var artHue by remember(url) { mutableStateOf(url?.let(hueCache::get)) }
    LaunchedEffect(url) {
        if (url == null || artHue != null) return@LaunchedEffect
        val seed = NowPlayingPaletteExtractor(context.applicationContext).extractAccent(url)?.seed ?: return@LaunchedEffect
        val resolved = if (Md3SchemeBuilder.isAchromatic(seed)) {
            NO_HUE
        } else {
            FloatArray(3).also { ColorUtils.colorToHSL(android.graphics.Color.parseColor(seed), it) }[0]
        }
        hueCache[url] = resolved
        artHue = resolved
    }
    val hue = artHue?.takeIf { it != NO_HUE } ?: presetHue
    return remember(hue.roundToInt(), preset.id) { preset.fromSchemes(hue) }
}

private fun SlidePalette.fromSchemes(hue: Float): SlidePalette {
    val main = schemeFor(hue)
    return copy(
        // Tinted deep base instead of the app's near-black surface, so slides don't read blackish.
        base = Color(android.graphics.Color.parseColor(hexOf(norm(containerSafe(hue)), 0.55f, 0.11f))),
        // Glows stay close to the cover hue (±25°) so they never drift into an unrelated colour.
        stops = Triple(
            schemeFor(containerSafe(hue)).primaryContainer.vivid(0.74f, 0.40f),
            schemeFor(containerSafe(hue + 25f)).primaryContainer.vivid(0.70f, 0.37f),
            schemeFor(containerSafe(hue - 25f)).primaryContainer.vivid(0.70f, 0.37f),
        ),
        accent = main.primary.vivid(0.86f, 0.74f),
        accentMuted = main.primary.copy(alpha = 0.28f),
        fg = main.onSurface,
        fgMuted = main.onSurfaceVariant,
        rule = main.outlineVariant,
    )
}

private fun schemeFor(hue: Float): ColorScheme {
    val h = norm(hue)
    return schemeCache.getOrPut(h.roundToInt()) { Md3SchemeBuilder.buildDarkScheme(hexOf(h, 0.72f, 0.5f), amoled = false) }
}

/**
 * Dark container tones of orange, yellow and olive hues read as brown; move them to a warm red-orange.
 * Never to green: that turned yellow and orange covers lime.
 */
internal fun containerSafe(hue: Float): Float {
    val h = norm(hue)
    return if (h in 16f..96f) 8f else h
}

/**
 * Stock M3 dark containers are grey-toned; lift saturation and set lightness so the cards and
 * glows read vibrant like a dynamic-colour page while light text stays readable on them.
 */
private fun Color.vivid(minSaturation: Float, lightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = maxOf(hsl[1], minSaturation)
    hsl[2] = lightness
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun norm(hue: Float) = ((hue % 360f) + 360f) % 360f

/** Pure HSL to #RRGGBB so seeds are built without Android colour parsing. */
internal fun hexOf(hue: Float, s: Float, l: Float): String {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when ((hue / 60f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(ch(r), ch(g), ch(b))
}
