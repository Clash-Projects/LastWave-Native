package com.lastwave.app.ui.player

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** Artwork uses white overlays; a solid surface supplies its matching on-surface color. */
internal val LocalPlayerForeground = compositionLocalOf { Color.White }

/** Solid tonal container & content colors for Now Playing buttons when not over Canvas/Video/Glass. */
internal val LocalPlayerButtonContainer = compositionLocalOf<Color?> { null }
internal val LocalPlayerButtonContent = compositionLocalOf<Color?> { null }

internal val LocalMonetUtilitySurface = compositionLocalOf<Color?> { null }
