package com.lastwave.app.ui.player

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** Artwork uses white overlays; a solid surface supplies its matching on-surface color. */
internal val LocalPlayerForeground = compositionLocalOf { Color.White }
