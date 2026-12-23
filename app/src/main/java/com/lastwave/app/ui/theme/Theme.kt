package com.lastwave.app.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.lastwave.app.data.repository.ThemeUiState
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.ui.skin.LocalSkin
import com.lastwave.app.ui.skin.FlickerIndication
import com.lastwave.app.data.skin.SkinPress
import androidx.compose.foundation.LocalIndication
import com.lastwave.app.ui.skin.LocalSkinOutline
import com.lastwave.app.ui.skin.LocalSkinSounds
import com.lastwave.app.ui.skin.rememberSkinSounds
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.skin.SkinShapes
import com.lastwave.app.ui.skin.cornerFactor
import com.lastwave.app.ui.skin.rememberSkinShader
import com.lastwave.app.ui.skin.rememberSkinFont
import com.lastwave.app.ui.skin.shapes
import com.lastwave.app.ui.skin.wantsDarkBarIcons
import com.lastwave.app.ui.skin.withFontFamily
import com.lastwave.app.ui.skin.withSkin

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.staticCompositionLocalOf
import com.lastwave.app.data.local.AppFont
import com.lastwave.app.data.local.ThemeMode

/** Shared composition local indicating whether the active theme is dark mode. */
val LocalIsDarkTheme = staticCompositionLocalOf { true }
/** Shared composition local indicating whether bottom navigation tabs are hidden. */
val LocalHideNavTabs = staticCompositionLocalOf { false }
/** Selected custom app typeface (Settings > Appearance > App Font). */
val LocalAppFont = staticCompositionLocalOf { AppFont.GOOGLE_SANS_FLEX }
/** Settings "Use Bold Font": every text, lyrics included, drawn heavier. */
val LocalUseBoldFont = staticCompositionLocalOf { false }

/** Swallows every haptic request; provided app-wide when Settings > Haptic Feedback is off. */
private object SilentHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/**
 * Wraps the whole app. Supports System Default, Light, and Dark modes.
 * Kyant0 Backdrop captures underlying content into a hardware-accelerated layer
 * shared app-wide; screens add their own sibling sources for local content
 * (nav bar, player, headers).
 */
@Composable
fun LastWaveTheme(
    themeState: ThemeUiState,
    skin: Skin? = null,
    content: @Composable () -> Unit,
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeState.themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    // ThemeRepository resolves the scheme (now-playing artwork, else wallpaper
    // Monet on S+), so the UI, widgets and notification agree. Not animated: the
    // scheme is a static local, so each animation frame recomposed the whole app
    // and froze the full player opening on a new song for ~0.5 s.
    val baseColorScheme = if (isDark) themeState.darkColorScheme else themeState.lightColorScheme
    val skinColors = skin?.theme?.let { if (isDark) it.dark else it.light }
    val skinOutline = skin?.theme?.outline ?: 0f
    val activeColorScheme = remember(baseColorScheme, skinColors, skinOutline) {
        skinColors?.let { baseColorScheme.withSkin(it, outline = skinOutline > 0f) } ?: baseColorScheme
    }
    val cardOutline = remember(skinOutline, activeColorScheme.outline) {
        if (skinOutline > 0f) BorderStroke(skinOutline.dp, activeColorScheme.outline) else null
    }
    val skinFont = rememberSkinFont(skin, skin?.theme?.font)
    SkinShapes.factor = skin?.theme?.cornerFactor() ?: 1f

    // A screen that paints its own surface (the full player) can state what its bar
    // icons need; this theme is still the one place that writes the window, so a
    // theme update re-applies the override instead of undoing it.
    val darkIconsOverride by SystemBarIconAppearance.darkIconsOverride.collectAsState()
    val darkIcons = darkIconsOverride ?: skinColors?.wantsDarkBarIcons() ?: !isDark

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            runCatching {
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = darkIcons
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = darkIcons
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    window.isStatusBarContrastEnforced = false
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = activeColorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = appTypography(themeState.appFont, themeState.useBoldFont).let { base -> skinFont?.let(base::withFontFamily) ?: base },
        shapes = skin?.theme?.shapes() ?: LastWaveShapes,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().then(rememberSkinShader(skin, skin?.let { com.lastwave.app.ui.skin.screenShaderOf(it) })),
            color = MaterialTheme.colorScheme.background,
        ) {
            // Settings > Haptic Feedback gates every LocalHapticFeedback call in
            // the app from this single point (the system "touch feedback"
            // setting still applies on top when it is on).
            val systemHaptics = LocalHapticFeedback.current
            val appHaptics = remember(systemHaptics, themeState.uiHaptics) {
                if (themeState.uiHaptics) systemHaptics else SilentHapticFeedback
            }
            // The system font has real weights, so Android's own "Bold text"
            // adjustment thickens it everywhere, even text with an explicit
            // fontWeight. Not used for the app font: its stroke is set by the
            // wght axis above, and adjusting the requested weight would only
            // fake-bold it on top.
            val context = LocalContext.current
            val defaultFontResolver = LocalFontFamilyResolver.current
            val fontResolver = remember(context, themeState.useBoldFont, themeState.useCustomFont, defaultFontResolver) {
                if (themeState.useBoldFont && !themeState.useCustomFont &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ) {
                    val config = Configuration(context.resources.configuration).apply {
                        fontWeightAdjustment = BOLD_FONT_BOOST.toInt()
                    }
                    createFontFamilyResolver(context.createConfigurationContext(config))
                } else {
                    defaultFontResolver
                }
            }
            val skinIndication = if (skin?.theme?.press == SkinPress.FLICKER) {
                FlickerIndication(MaterialTheme.colorScheme.onSurface)
            } else {
                LocalIndication.current
            }
            CompositionLocalProvider(
                LocalIndication provides skinIndication,
                LocalDensity provides rememberFittedDensity(),
                LocalFontFamilyResolver provides fontResolver,
                LocalHapticFeedback provides appHaptics,
                LocalLiquidGlass provides (themeState.liquidGlass && skin?.theme?.glass != false),
                LocalMd3NavBar provides themeState.md3NavBar,
                LocalLiquidTabsNavBar provides themeState.liquidTabsNavBar,
                LocalHideNavTabs provides themeState.hideNavTabs,
                LocalAppFont provides themeState.appFont,
                LocalUseBoldFont provides themeState.useBoldFont,
                LocalIsDarkTheme provides isDark,
                LocalSkin provides skin,
                LocalSkinSounds provides rememberSkinSounds(skin),
                LocalSkinOutline provides cardOutline,
            ) {
                content()
            }
        }
    }
}

private const val MAX_FONT_SCALE = 1.3f
private const val MIN_LAYOUT_WIDTH_DP = 360f

/**
 * Layouts use fixed dp boxes, so huge system font or a very narrow screen
 * (old phones, large "Display size") overflowed them. Cap the font scale and
 * lay narrow screens out as 360dp wide. Normal setups get the system density untouched.
 */
@Composable
private fun rememberFittedDensity(): Density {
    val density = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val shrink = if (widthDp > 0f && widthDp < MIN_LAYOUT_WIDTH_DP) widthDp / MIN_LAYOUT_WIDTH_DP else 1f
    if (shrink == 1f && density.fontScale <= MAX_FONT_SCALE) return density
    return remember(density, shrink) {
        Density(density.density * shrink, density.fontScale.coerceAtMost(MAX_FONT_SCALE))
    }
}
