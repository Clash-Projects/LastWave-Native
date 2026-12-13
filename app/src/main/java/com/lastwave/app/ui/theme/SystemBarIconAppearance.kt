package com.lastwave.app.ui.theme

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the system bar icons must contrast with, when a screen paints its own
 * surface edge to edge.
 *
 * [LastWaveTheme] is the single owner of the window's icon appearance. A screen
 * that draws its own surface states its choice here and clears it when it goes
 * away; everything else leaves it null and the app theme decides. One owner is
 * what makes this survive a theme update: the theme re-applies the override
 * instead of overwriting it, which is how the player's icons used to revert to
 * the theme's dark icons mid-track (#1011).
 */
object SystemBarIconAppearance {

    /** null = follow the app theme, true = dark icons, false = light icons. */
    val darkIconsOverride = MutableStateFlow<Boolean?>(null)
}
