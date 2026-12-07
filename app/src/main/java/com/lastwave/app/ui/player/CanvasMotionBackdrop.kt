package com.lastwave.app.ui.player

import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class CanvasMotionSource {
    var surface by mutableStateOf<TextureView?>(null)
}

internal val LocalCanvasMotionSource = staticCompositionLocalOf<CanvasMotionSource?> { null }

@Composable
internal fun CanvasMotionBackdrop(
    source: CanvasMotionSource,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val surface = source.surface
    var frame by remember(source, surface) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(surface, isPlaying) {
        val view = surface ?: return@LaunchedEffect
        while (isActive && view.isAvailable) {
            // Tiny samples keep readback and software blur cheap, including on Android 7–11.
            val scale = 48f / maxOf(view.width, view.height, 1)
            val bitmap = runCatching {
                view.getBitmap(
                    (view.width * scale).roundToInt().coerceAtLeast(1),
                    (view.height * scale).roundToInt().coerceAtLeast(1),
                )
            }.getOrNull()
            if (bitmap != null) {
                frame = withContext(Dispatchers.Default) {
                    FastBlur.stackBlur(bitmap, radius = 8, canReuseInBitmap = true).asImageBitmap()
                }
            }
            if (!isPlaying) break
            delay(125L)
        }
    }
    Canvas(modifier) {
        frame?.let { image ->
            drawImage(
                image = image,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            )
        }
    }
}
