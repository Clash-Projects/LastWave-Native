package com.lastwave.app.ui.sdui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import com.lastwave.app.data.sdui.SduiAction
import com.lastwave.app.data.sdui.SduiColor
import com.lastwave.app.data.sdui.SduiFill
import com.lastwave.app.ui.navigation.Screen
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Theme colors a payload may name. */
internal val SDUI_COLORS: Map<String, ColorScheme.() -> Color> = mapOf(
    "primary" to { primary }, "onPrimary" to { onPrimary },
    "primaryContainer" to { primaryContainer }, "onPrimaryContainer" to { onPrimaryContainer },
    "secondary" to { secondary }, "onSecondary" to { onSecondary },
    "secondaryContainer" to { secondaryContainer }, "onSecondaryContainer" to { onSecondaryContainer },
    "tertiary" to { tertiary }, "onTertiary" to { onTertiary },
    "tertiaryContainer" to { tertiaryContainer }, "onTertiaryContainer" to { onTertiaryContainer },
    "error" to { error }, "onError" to { onError },
    "errorContainer" to { errorContainer }, "onErrorContainer" to { onErrorContainer },
    "surface" to { surface }, "onSurface" to { onSurface }, "onSurfaceVariant" to { onSurfaceVariant },
    "surfaceContainerLow" to { surfaceContainerLow }, "surfaceContainer" to { surfaceContainer },
    "surfaceContainerHigh" to { surfaceContainerHigh }, "surfaceContainerHighest" to { surfaceContainerHighest },
    "inverseSurface" to { inverseSurface }, "inverseOnSurface" to { inverseOnSurface },
    "outline" to { outline }, "outlineVariant" to { outlineVariant }, "transparent" to { Color.Transparent },
)

/** Null when this app does not know the token; the caller then uses its default. */
internal fun SduiColor.resolve(scheme: ColorScheme, dark: Boolean): Color? {
    val paint = if (dark) this.dark else light
    val token = paint.token ?: return Color(paint.argb)
    val base = SDUI_COLORS[token]?.invoke(scheme) ?: return null
    return if (paint.alpha == 1f) base else base.copy(alpha = base.alpha * paint.alpha)
}

/** The text color that belongs on a plain theme color, or null for custom, see-through and mixed ones. */
internal fun SduiColor.on(scheme: ColorScheme): Color? {
    val token = light.token?.takeIf { light == dark && light.alpha == 1f } ?: return null
    val name = when {
        token.startsWith("surface") -> "onSurface"
        token == "inverseSurface" -> "inverseOnSurface"
        else -> "on" + token.replaceFirstChar(Char::uppercaseChar)
    }
    return SDUI_COLORS[name]?.invoke(scheme)
}

internal fun SduiFill.brush(scheme: ColorScheme, dark: Boolean): Brush? {
    val found = colors.mapNotNull { it.resolve(scheme, dark) }
    if (found.size < 2) return found.firstOrNull()?.let(::SolidColor)
    // Fully transparent is black underneath, which would show up as a gray band next to a color.
    val clean = found.mapIndexed { i, c -> if (c.alpha > 0f) c else found[if (i > 0) i - 1 else 1].copy(alpha = 0f) }
    return CssGradient(clean, angle)
}

/** Same geometry as CSS linear-gradient: 90 runs left to right, 180 top to bottom. */
private data class CssGradient(val colors: List<Color>, val angle: Float) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val radians = Math.toRadians(angle.toDouble())
        val x = sin(radians).toFloat()
        val y = -cos(radians).toFloat()
        val half = (abs(size.width * x) + abs(size.height * y)) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(center - Offset(x, y) * half, center + Offset(x, y) * half, colors)
    }
}

internal fun Typography.sdui(name: String) = when (name) {
    "displaySmall" -> displaySmall
    "headlineLarge" -> headlineLarge
    "headlineMedium" -> headlineMedium
    "headlineSmall" -> headlineSmall
    "titleLarge" -> titleLarge
    "titleMedium" -> titleMedium
    "titleSmall" -> titleSmall
    "bodyLarge" -> bodyLarge
    "bodyMedium" -> bodyMedium
    "bodySmall" -> bodySmall
    "labelLarge" -> labelLarge
    "labelMedium" -> labelMedium
    "labelSmall" -> labelSmall
    else -> null
}

internal fun sduiIcon(name: String): ImageVector? = when (name) {
    "album" -> Icons.Rounded.Album
    "arrow_forward" -> Icons.AutoMirrored.Rounded.ArrowForward
    "bolt" -> Icons.Rounded.Bolt
    "cake" -> Icons.Rounded.Cake
    "calendar" -> Icons.Rounded.CalendarMonth
    "campaign" -> Icons.Rounded.Campaign
    "celebration" -> Icons.Rounded.Celebration
    "check" -> Icons.Rounded.Check
    "close" -> Icons.Rounded.Close
    "cloud_download" -> Icons.Rounded.CloudDownload
    "download" -> Icons.Rounded.Download
    "equalizer" -> Icons.Rounded.Equalizer
    "explore" -> Icons.Rounded.Explore
    "favorite" -> Icons.Rounded.Favorite
    "gift" -> Icons.Rounded.CardGiftcard
    "group" -> Icons.Rounded.Group
    "headphones" -> Icons.Rounded.Headphones
    "info" -> Icons.Rounded.Info
    "library_music" -> Icons.Rounded.LibraryMusic
    "lock" -> Icons.Rounded.Lock
    "lyrics" -> Icons.Rounded.Lyrics
    "mic" -> Icons.Rounded.Mic
    "music_note" -> Icons.Rounded.MusicNote
    "new_releases" -> Icons.Rounded.NewReleases
    "notifications" -> Icons.Rounded.Notifications
    "open_in_new" -> Icons.AutoMirrored.Rounded.OpenInNew
    "palette" -> Icons.Rounded.Palette
    "play" -> Icons.Rounded.PlayArrow
    "podcasts" -> Icons.Rounded.Podcasts
    "rocket" -> Icons.Rounded.RocketLaunch
    "schedule" -> Icons.Rounded.Schedule
    "search" -> Icons.Rounded.Search
    "settings" -> Icons.Rounded.Settings
    "share" -> Icons.Rounded.Share
    "sparkle" -> Icons.Rounded.AutoAwesome
    "star" -> Icons.Rounded.Star
    "system_update" -> Icons.Rounded.SystemUpdate
    "trending_up" -> Icons.AutoMirrored.Rounded.TrendingUp
    "warning" -> Icons.Rounded.Warning
    "widgets" -> Icons.Rounded.Widgets
    else -> null
}

/** The app screen an "open" action means, or null when it is unknown or lacks something it needs. */
internal fun sduiRoute(action: SduiAction, language: String): String? {
    fun arg(name: String) = action.args[name]?.get(language)?.takeIf { it.isNotBlank() }
    return when (arg("route")) {
        "settings" -> Screen.Settings.route
        "search" -> Screen.Search.createRoute(arg("query").orEmpty())
        "downloads" -> Screen.Downloads.route
        "storage" -> Screen.Storage.route
        "marketplace" -> Screen.Marketplace.route
        "provider_modules" -> Screen.ProviderModules.route
        "home_sections" -> Screen.HomeSections.route
        "discover" -> Screen.Discover.route
        "genres" -> Screen.Genres.route
        "listening_stats" -> Screen.ListeningStats.route
        "wrapped" -> Screen.Wrapped.route
        "new_releases" -> Screen.NewReleases.route
        "podcasts" -> Screen.Podcasts.route
        "jam" -> Screen.Jam.createRoute()
        "youtube_import" -> Screen.YouTubeImport.route
        "playlist_import" -> Screen.ExternalPlaylistImport.route
        "artist" -> arg("name")?.let { Screen.ArtistDetail.createRoute(it, arg("id")) }
        "album" -> arg("title")?.let { Screen.AlbumDetail.createRoute(it, arg("artist").orEmpty(), arg("id")) }
        "playlist" -> arg("id")?.let(Screen.FeedPlaylistDetail::createRoute)
        "podcast_show" -> arg("id")?.let(Screen.PodcastShow::createRoute)
        else -> null
    }
}
