package com.lastwave.app.tv

import android.app.ActivityManager
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import com.lastwave.app.ui.player.BlurTransformation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DRIFT_SECONDS = 80f

/** Blurring greys a cover out; this gives its colours back. */
private val vivid = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.4f) })

private class TvWash(val image: ImageBitmap, val brightness: Float)

/** A soft wash of the cover behind a page, fading into the theme's background and from one cover to the next.
 *  With [ambient] two copies of it lie over each other, and while [drift] is on they wander slowly in opposite
 *  directions. That costs two small pictures moved by the graphics chip; weak TVs get one, standing still. */
@Composable
internal fun TvBackdrop(url: String?, modifier: Modifier = Modifier, strength: Float = 0.5f, drift: Boolean = false, ambient: Boolean = false) {
    val background = MaterialTheme.colorScheme.background
    val context = LocalContext.current
    val weak = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    var wash by remember { mutableStateOf<TvWash?>(null) }
    LaunchedEffect(url) {
        // The old colours stay until the new ones are ready, so a song change has no dark gap. A slow network ends that.
        val giveUp = launch { delay(3_000); wash = null }
        val next = if (url.isNullOrBlank()) null else loadWash(context, url)
        giveUp.cancel()
        wash = next
    }
    val turn = remember { mutableFloatStateOf(0f) }
    val moving = ambient && drift && !weak && wash != null
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            // Every second frame is plenty for a blur. Compose hands out no frames while the app is in the background.
            delay(25)
            val now = withFrameNanos { it }
            turn.floatValue = (turn.floatValue + ((now - last) / 1e9f).coerceAtMost(0.1f) / DRIFT_SECONDS) % 1f
            last = now
        }
    }
    val dark = background.luminance() < 0.5f
    val scrim = remember(background, ambient) {
        val shades = if (ambient) listOf(0.3f, 0.4f, 0.9f) else listOf(0.15f, 0.9f)
        Brush.verticalGradient(shades.map { background.copy(alpha = it) })
    }
    Box(modifier.fillMaxSize().clipToBounds()) {
        Crossfade(wash, animationSpec = tween(if (ambient) 900 else 600), label = "tvBackdrop") { shown ->
            if (shown != null) {
                val alpha = tvWashStrength(strength, if (dark) shown.brightness else 1f - shown.brightness)
                Canvas(Modifier.fillMaxSize()) {
                    if (!ambient || weak) return@Canvas drawWash(shown.image, alpha, zoom = 1f)
                    val angle = turn.floatValue * 2f * PI.toFloat()
                    val x = cos(angle) * 0.12f
                    val y = sin(angle) * 0.12f
                    drawWash(shown.image, alpha, zoom = 1.35f, x, y)
                    // Turned round, so other colours of the cover meet and mix.
                    rotate(180f) { drawWash(shown.image, alpha * 0.4f, zoom = 1.6f, x, -y) }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(scrim))
    }
}

/** Fills the screen with the square [image], moved by [x] and [y] parts of the screen's size. */
private fun DrawScope.drawWash(image: ImageBitmap, alpha: Float, zoom: Float, x: Float = 0f, y: Float = 0f) {
    val side = size.maxDimension * zoom
    drawImage(
        image,
        dstOffset = IntOffset(((size.width - side) / 2 + x * size.width).roundToInt(), ((size.height - side) / 2 + y * size.height).roundToInt()),
        dstSize = IntSize(side.roundToInt(), side.roundToInt()),
        alpha = alpha, colorFilter = vivid,
    )
}

private suspend fun loadWash(context: Context, url: String): TvWash? {
    val request = ImageRequest.Builder(context).data(tvCoverUrl(url, 128)).size(128).allowHardware(false)
        .transformations(BlurTransformation(radius = 24, maxDimension = 96)).build()
    val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return null
    return withContext(Dispatchers.Default) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        TvWash(bitmap.asImageBitmap(), tvBrightness(pixels))
    }
}

/** How bright a picture looks on average, from 0 (black) to 1 (white). */
internal fun tvBrightness(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    val sum = pixels.sumOf { 0.2126 * (it shr 16 and 0xFF) + 0.7152 * (it shr 8 and 0xFF) + 0.0722 * (it and 0xFF) }
    return (sum / pixels.size / 255.0).toFloat()
}

/** Text lies on the wash, so a cover that is as bright as the text is toned down. */
internal fun tvWashStrength(strength: Float, glare: Float): Float = strength * 0.4f / glare.coerceAtLeast(0.4f)
