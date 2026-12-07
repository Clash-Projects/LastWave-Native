package com.lastwave.app.data.local

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import com.lastwave.app.R

enum class AppIcon(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val componentName: String,
    @DrawableRes val logoRes: Int,
    @ColorRes val backgroundRes: Int,
    @ColorRes val foregroundRes: Int,
    @StyleRes val splashThemeRes: Int,
) {
    DEFAULT(
        id = "default",
        titleRes = R.string.app_icon_default,
        subtitleRes = R.string.app_icon_default_sub,
        componentName = "com.lastwave.app.MainActivity",
        logoRes = R.drawable.ic_launcher_logo,
        backgroundRes = R.color.ic_launcher_background,
        foregroundRes = R.color.splash_logo_foreground,
        splashThemeRes = R.style.Theme_LastWave_Splash,
    ),
    DESKTOP(
        id = "desktop",
        titleRes = R.string.app_icon_desktop,
        subtitleRes = R.string.app_icon_desktop_sub,
        componentName = "com.lastwave.app.MainActivityDesktop",
        logoRes = R.drawable.ic_launcher_logo_desktop,
        backgroundRes = R.color.ic_launcher_background_desktop,
        foregroundRes = R.color.splash_logo_foreground_desktop,
        splashThemeRes = R.style.Theme_LastWave_Splash_Desktop,
    ),
    WHITE(
        id = "white",
        titleRes = R.string.app_icon_white,
        subtitleRes = R.string.app_icon_white_sub,
        componentName = "com.lastwave.app.MainActivityWhite",
        logoRes = R.drawable.ic_launcher_logo_white,
        backgroundRes = R.color.ic_launcher_background_white,
        foregroundRes = R.color.splash_logo_foreground_white,
        splashThemeRes = R.style.Theme_LastWave_Splash_White,
    ),
    BLACK(
        id = "black",
        titleRes = R.string.app_icon_black,
        subtitleRes = R.string.app_icon_black_sub,
        componentName = "com.lastwave.app.MainActivityBlack",
        logoRes = R.drawable.ic_launcher_logo_black,
        backgroundRes = R.color.ic_launcher_background_black,
        foregroundRes = R.color.splash_logo_foreground_black,
        splashThemeRes = R.style.Theme_LastWave_Splash_Black,
    );

    companion object {
        fun fromId(id: String?): AppIcon =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

