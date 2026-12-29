package com.lastwave.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/** Extra limits only. Device capability, window visibility and reduced motion still apply. */
internal enum class RenderingPolicy(
    val liveGlass: Boolean,
    val animatedArt: Boolean,
    val decorativeMotion: Boolean,
) {
    Normal(true, true, true),
    Performance(false, false, false);

    companion object {
        fun forMode(enabled: Boolean) = if (enabled) Performance else Normal
    }
}

internal val LocalRenderingPolicy = staticCompositionLocalOf { RenderingPolicy.Normal }
