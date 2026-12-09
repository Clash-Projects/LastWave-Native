package com.lastwave.app.ui.wrapped.components

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lastwave.app.data.repository.NowPlayingPaletteExtractor
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import com.lastwave.app.ui.wrapped.data.SlidePalette
import java.util.concurrent.ConcurrentHashMap

private val schemeCache = ConcurrentHashMap<String, SlidePalette>()

/**
 * Material 3 dark scheme seeded from [artworkUrl], expressed as a slide palette: the mesh, the
 * containers and the type all come from one tonal family. Falls back to [fallback] until the
 * artwork resolves, and for good when there is none.
 */
@Composable
fun rememberArtworkPalette(artworkUrl: String?, fallback: SlidePalette): SlidePalette {
    val url = artworkUrl?.takeIf(String::isNotBlank) ?: return fallback
    val context = LocalContext.current
    var palette by remember(url) { mutableStateOf(schemeCache[url]) }
    LaunchedEffect(url) {
        if (palette != null) return@LaunchedEffect
        val accent = NowPlayingPaletteExtractor(context.applicationContext).extractAccent(url) ?: return@LaunchedEffect
        val scheme = if (Md3SchemeBuilder.isAchromatic(accent.seed)) {
            Md3SchemeBuilder.buildMonochromeDarkScheme(amoled = false)
        } else {
            Md3SchemeBuilder.buildDarkScheme(accent.seed, amoled = false)
        }
        palette = scheme.toSlidePalette(url, fallback).also { schemeCache[url] = it }
    }
    return palette ?: fallback
}

private fun ColorScheme.toSlidePalette(id: String, fallback: SlidePalette) = fallback.copy(
    id = id,
    base = surfaceContainerLowest,
    stops = Triple(primaryContainer, secondaryContainer, surfaceContainerHighest),
    accent = primary,
    accentMuted = primary.copy(alpha = 0.28f),
    fg = onSurface,
    fgMuted = onSurfaceVariant,
    rule = outlineVariant,
)
