package com.lastwave.app.ui.skin

import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import coil.compose.AsyncImage
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinBackground
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.player.LocalMusicPlayer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.cos
import kotlin.math.sin

/**
 * A screen over the skin's app background. While there is one, the theme's page colour turns
 * see-through for [content], so every surface painted with it lets the background show;
 * cards and bars keep their fills. [tab] names a main tab, other screens go by their route.
 */
@Composable
internal fun SkinScreen(tab: String?, content: @Composable () -> Unit) {
    val skin = LocalSkin.current
    val spec = skin?.chrome?.background
    val scheme = MaterialTheme.colorScheme
    // Already see-through: a screen nested in one that has the background.
    if (skin == null || spec == null || scheme.background.alpha == 0f) {
        content()
        return
    }
    // The player is hosted outside navigation, so it has no route and keeps its own background.
    val screen = tab
        ?: (LocalViewModelStoreOwner.current as? NavBackStackEntry)?.destination?.route?.substringBefore('?')?.substringBefore('/')
    if (screen == null || !spec.covers(screen)) {
        content()
        return
    }
    SkinAppBackdrop(skin, spec.background)
    val indication = LocalIndication.current
    MaterialTheme(
        colorScheme = remember(scheme) { scheme.copy(background = scheme.background.copy(alpha = 0f)) },
        motionScheme = MaterialTheme.motionScheme,
    ) {
        CompositionLocalProvider(LocalIndication provides indication, content = content)
    }
}

@Composable
private fun SkinAppBackdrop(skin: Skin, bg: SkinBackground) {
    val scheme = MaterialTheme.colorScheme
    val fill = Modifier.fillMaxSize()
    when (bg.type) {
        SkinBackgroundType.DEFAULT -> Unit
        SkinBackgroundType.SHADER -> SkinShaderBox(skin, bg.shader, fill) {}
        SkinBackgroundType.COLOR -> bg.color?.let { Box(fill.background(it.toColor())) }
        SkinBackgroundType.GRADIENT -> if (bg.colors.isNotEmpty()) Box(fill.background(remember(bg) { skinGradient(bg.colors, bg.angle) }))
        SkinBackgroundType.IMAGE -> remember(skin, bg.image) { skin.file(bg.image) }?.let { image ->
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = fill.blur(bg.blur.dp))
        }
        SkinBackgroundType.ARTWORK -> {
            val player = LocalMusicPlayer.current
            val track by remember(player) { player.state.map { it.current }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialValue = player.state.value.current)
            track?.let {
                ArtworkImage(
                    name = it.title,
                    artist = it.artist,
                    embeddedUrl = it.artworkUrl,
                    fallbackIcon = Icons.Rounded.MusicNote,
                    modifier = fill.blur(bg.blur.dp),
                    // Blur needs Android 12; before it, a tiny cover stretched to the screen is soft by itself.
                    decodeSizePx = if (bg.blur > 0f && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 24 else 256,
                )
            }
        }
    }
    val dim = remember(bg, scheme) {
        val colors = when (bg.type) {
            SkinBackgroundType.COLOR -> listOfNotNull(bg.color?.toColor())
            SkinBackgroundType.GRADIENT -> bg.colors.map { it.toColor() }
            // A picture can hold anything, so it is judged by the brightest and darkest it could be.
            else -> listOf(Color.Black, Color.White)
        }
        maxOf(bg.dim, readableDim(colors, page = scheme.background, ink = scheme.onBackground))
    }
    if (dim > 0f) Box(fill.background(scheme.background.copy(alpha = dim)))
}

/** The least of the page colour over [colors] that leaves [ink] readable (4.5:1) on every one of them. */
internal fun readableDim(colors: List<Color>, page: Color, ink: Color): Float {
    fun readable(dim: Float) = colors.all { color ->
        val under = page.copy(alpha = dim).compositeOver(color.compositeOver(page)).luminance() + 0.05f
        val over = ink.luminance() + 0.05f
        maxOf(under, over) / minOf(under, over) >= 4.5f
    }
    return (0..19).map { it / 20f }.firstOrNull(::readable) ?: 0.95f
}

/** [angle] 0 runs top to bottom, turning clockwise as the player's background does. */
internal fun skinGradient(colors: List<SkinColor>, angle: Float): Brush = object : ShaderBrush() {
    private val stops = colors.map { it.toColor() }.let { if (it.size == 1) it + it else it }

    override fun createShader(size: Size): Shader {
        val rad = Math.toRadians(angle.toDouble())
        val reach = Offset((sin(rad) * size.width / 2).toFloat(), (cos(rad) * size.height / 2).toFloat())
        return LinearGradientShader(size.center - reach, size.center + reach, stops)
    }
}
