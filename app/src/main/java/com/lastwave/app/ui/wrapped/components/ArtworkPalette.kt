package com.lastwave.app.ui.wrapped.components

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
import com.lastwave.app.ui.wrapped.data.tonal
import java.util.concurrent.ConcurrentHashMap

private val hueCache = ConcurrentHashMap<String, Float>()
private const val NO_HUE = -1f

/**
 * Slide palette in the artwork's own hue: the seed colour's hue drives one vivid tonal family for
 * the mesh, containers and type. Grey covers, and slides without art, keep [fallback].
 */
@Composable
fun rememberArtworkPalette(artworkUrl: String?, fallback: SlidePalette): SlidePalette {
    val url = artworkUrl?.takeIf(String::isNotBlank) ?: return fallback
    val context = LocalContext.current
    var hue by remember(url) { mutableStateOf(hueCache[url]) }
    LaunchedEffect(url) {
        if (hue != null) return@LaunchedEffect
        val seed = NowPlayingPaletteExtractor(context.applicationContext).extractAccent(url)?.seed ?: return@LaunchedEffect
        val resolved = if (Md3SchemeBuilder.isAchromatic(seed)) {
            NO_HUE
        } else {
            FloatArray(3).also { ColorUtils.colorToHSL(android.graphics.Color.parseColor(seed), it) }[0]
        }
        hueCache[url] = resolved
        hue = resolved
    }
    val h = hue ?: return fallback
    return if (h == NO_HUE) fallback else fallback.tonal(h)
}
