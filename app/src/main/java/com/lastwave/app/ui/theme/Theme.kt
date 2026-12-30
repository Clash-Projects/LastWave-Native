package com.lastwave.app.ui.theme

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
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
import com.lastwave.app.data.skin.SkinPart
import com.lastwave.app.data.skin.SkinSet
import com.lastwave.app.ui.skin.LocalSkin
import com.lastwave.app.ui.skin.FlickerIndication
import com.lastwave.app.data.skin.SkinPress
import androidx.compose.foundation.LocalIndication
import com.lastwave.app.ui.skin.LocalSkinOutline
import com.lastwave.app.ui.skin.LocalSkinSounds
import com.lastwave.app.ui.skin.rememberSkinSounds
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.skin.LocalSkinCorners
import com.lastwave.app.ui.skin.LocalSkins
import com.lastwave.app.ui.skin.SkinCornerScale
import com.lastwave.app.ui.skin.isDark
import com.lastwave.app.ui.skin.cornerFactor
import com.lastwave.app.ui.skin.rememberSkinShader
import com.lastwave.app.ui.skin.rememberSkinFont
import com.lastwave.app.ui.skin.shapes
import com.lastwave.app.ui.skin.withFontFamily
import com.lastwave.app.ui.skin.withSkin

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.staticCompositionLocalOf
import com.lastwave.app.data.local.AppFont
import com.lastwave.app.data.local.ThemeMode

/** Shared composition local indicating whether the active theme is dark mode. */
internal val LocalIosTheme = staticCompositionLocalOf { false }

val LocalIsDarkTheme = staticCompositionLocalOf { true }
/** Shared composition local indicating whether bottom navigation tabs are hidden. */
val LocalHideNavTabs = staticCompositionLocalOf { false }
/** Selected custom app typeface (Settings > Appearance > App Font). */
val LocalAppFont = staticCompositionLocalOf { AppFont.GOOGLE_SANS_FLEX }
/** Settings "Use Bold Font": every text, lyrics included, drawn heavier. */
val LocalUseBoldFont = staticCompositionLocalOf { false }

/** What the app wears now, kept for a part of it that wears another skin. */
private val LocalThemeState = compositionLocalOf<ThemeUiState?> { null }

private class SkinnedScheme(base: ColorScheme, val isDark: Boolean, custom: Boolean) {
    val tones = if (custom) null else RadioSurfaces(base, isDark)
    val colors = tones?.scheme ?: base
}

@Composable
private fun rememberSkinnedScheme(themeState: ThemeUiState, skin: Skin?): SkinnedScheme {
    val isSystemDark = isSystemInDarkTheme()
    val darkMode = when (themeState.themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val skinColors = skin?.theme?.let { if (darkMode) it.dark else it.light }
    // A skin may keep one palette in both modes: the colours it leaves out must suit its background, not the mode.
    val isDark = skinColors?.isDark() ?: darkMode
    // ThemeRepository resolves the scheme (now-playing artwork, else wallpaper
    // Monet on S+), so the UI, widgets and notification agree. Not animated: the
    // scheme is a static local, so each animation frame recomposed the whole app
    // and froze the full player opening on a new song for ~0.5 s.
    val base = if (isDark) themeState.darkColorScheme else themeState.lightColorScheme
    val outline = (skin?.theme?.outline ?: 0f) > 0f
    val useIosSurfaces = themeState.iosTheme && !(isDark && themeState.amoled) && skin == null && !themeState.isNowPlayingThemed &&
        !themeState.isLastWaveTheme && !themeState.liquidGlass
    return remember(base, skinColors, outline, isDark, useIosSurfaces, themeState.amoled) {
        val colors = when {
            skinColors != null -> base.withSkin(skinColors, outline)
            useIosSurfaces -> base.iosSurfaces(isDark, themeState.amoled)
            else -> base
        }
        // ThemeRepository already applies the release AMOLED tones to the active palette.
        SkinnedScheme(colors, isDark, skinColors != null)
    }
}

/** Everything a skin changes about whatever is drawn in it, whether that is the app or one part of it. */
@Composable
private fun SkinnedTheme(themeState: ThemeUiState, skin: Skin?, scheme: SkinnedScheme, content: @Composable () -> Unit) {
    val policy = RenderingPolicy.forMode(themeState.performanceMode)
    val outline = skin?.theme?.outline ?: 0f
    val cardOutline = remember(outline, scheme) { if (outline > 0f) BorderStroke(outline.dp, scheme.colors.outline) else null }
    val skinFont = rememberSkinFont(skin, skin?.theme?.font)
    val mixed = skinFont == null && themeState.appFont == AppFont.IOS_STYLE
    val family = skinFont ?: when (themeState.appFont) {
        AppFont.LOCAL -> LocalFontFile.legacy.family()
        AppFont.IOS_STYLE -> LocalFontFile.iosBody.family()
        else -> null
    }
    val type = remember(themeState.appFont, themeState.useBoldFont, themeState.iosTheme, family) {
        val base = appTypography(themeState.appFont, themeState.useBoldFont, themeState.iosTheme)
        if (family != null && !mixed) base.withFontFamily(family) else base
    }
    val cornerFactor = skin?.theme?.cornerFactor() ?: 1f
    MaterialExpressiveTheme(
        colorScheme = scheme.colors,
        motionScheme = if (policy.decorativeMotion) MotionScheme.expressive() else MotionScheme.standard(),
        typography = type,
        shapes = skin?.theme?.shapes() ?: if (themeState.iosTheme) IosShapes else LastWaveShapes,
    ) {
        val indication = if (skin?.theme?.press == SkinPress.FLICKER) {
            FlickerIndication(MaterialTheme.colorScheme.onSurface)
        } else if (themeState.iosTheme) {
            IosPressIndication
        } else {
            LocalIndication.current
        }
        CompositionLocalProvider(
            LocalPageHeaders provides if (mixed) remember(themeState.useBoldFont) { iosPageHeaders(themeState.useBoldFont) } else null,
            LocalIndication provides indication,
            LocalIosTheme provides themeState.iosTheme,
            LocalRenderingPolicy provides policy,
            LocalRadioSurfaces provides scheme.tones,
            LocalLiquidGlass provides (policy.liveGlass && themeState.liquidGlass && skin?.theme?.glass != false),
            LocalIsDarkTheme provides scheme.isDark,
            LocalSkin provides skin,
            LocalSkinOutline provides cardOutline,
            LocalSkinCorners provides remember(cornerFactor) { SkinCornerScale(cornerFactor) },
            content = content,
        )
    }
}

/** Draws [content] in the skin [part] wears, when that is not the one around it. */
@Composable
fun SkinPartTheme(part: SkinPart, content: @Composable () -> Unit) {
    val skin = LocalSkins.current[part]
    val themeState = LocalThemeState.current
    if (themeState == null || skin === LocalSkin.current) {
        content()
        return
    }
    val scheme = rememberSkinnedScheme(themeState, skin)
    SkinnedTheme(themeState, skin, scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.colors.onBackground, content = content)
    }
}

/**
 * Wraps the whole app. Supports System Default, Light, and Dark modes.
 * Kyant0 Backdrop captures underlying content into a hardware-accelerated layer
 * shared app-wide; screens add their own sibling sources for local content
 * (nav bar, player, headers). The app wears [skins]' interface; the player and
 * the lyrics put on their own with [SkinPartTheme].
 */
@Composable
fun LastWaveTheme(
    themeState: ThemeUiState,
    skins: SkinSet = SkinSet(),
    content: @Composable () -> Unit,
) {
    val skin = skins.ui
    val scheme = rememberSkinnedScheme(themeState, skin)

    // A screen that paints its own surface (the full player) can state what its bar
    // icons need; this theme is still the one place that writes the window, so a
    // theme update re-applies the override instead of undoing it.
    val darkIconsOverride by SystemBarIconAppearance.darkIconsOverride.collectAsState()
    val darkIcons = darkIconsOverride ?: !scheme.isDark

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

    SkinnedTheme(themeState, skin, scheme) {
        Surface(
            modifier = Modifier.fillMaxSize().then(rememberSkinShader(skin, skin?.let { com.lastwave.app.ui.skin.screenShaderOf(it) })),
            color = MaterialTheme.colorScheme.background,
        ) {
            // Settings > Haptic Feedback gates every LocalHapticFeedback call in
            // the app from this single point (the system "touch feedback"
            // setting still applies on top when it is on).
            val systemHaptics = LocalHapticFeedback.current
            val hapticsEnabled = rememberUpdatedState(themeState.uiHaptics)
            val appHaptics = remember(systemHaptics) {
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        if (hapticsEnabled.value) systemHaptics.performHapticFeedback(hapticFeedbackType)
                    }
                }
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
            CompositionLocalProvider(
                LocalDensity provides rememberFittedDensity(),
                LocalFontFamilyResolver provides fontResolver,
                LocalHapticFeedback provides appHaptics,
                LocalMd3NavBar provides themeState.md3NavBar,
                LocalLiquidTabsNavBar provides (themeState.liquidTabsNavBar && !themeState.performanceMode),
                LocalHideNavTabs provides (themeState.hideNavTabs && skin?.chrome?.navBar == null),
                LocalAppFont provides themeState.appFont,
                LocalUseBoldFont provides themeState.useBoldFont,
                com.lastwave.app.ui.common.LocalPredictiveBackEnabled provides themeState.predictiveBackGestures,
                com.lastwave.app.ui.common.LocalPredictiveBackBlur provides (themeState.predictiveBackBlur && !themeState.performanceMode),
                LocalThemeState provides themeState,
                LocalSkins provides skins,
                LocalSkinSounds provides rememberSkinSounds(skin),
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
