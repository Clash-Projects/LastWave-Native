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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class CanvasMotionSource {
    var surface by mutableStateOf<TextureView?>(null)
    var glassFrame by mutableStateOf<ImageBitmap?>(null)
}

internal val LocalCanvasMotionSource = staticCompositionLocalOf<CanvasMotionSource?> { null }

@Composable
internal fun CanvasMotionBackdrop(
    source: CanvasMotionSource,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    clearVideo: Boolean = false,
    captureGlass: Boolean = false,
) {
    val surface = source.surface
    var frame by remember(source, surface) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(surface, isPlaying, clearVideo, captureGlass) {
        source.glassFrame = null
        val view = surface ?: return@LaunchedEffect
        while (isActive) {
            if (!view.isAvailable || view.width == 0 || view.height == 0) {
                delay(125L)
                continue
            }
            // Read back the existing decoder at a bounded size; glass only needs a small
            // live texture, while the ambient backdrop can use a much smaller blurred one.
            val scale = (if (clearVideo || captureGlass) 192f else 48f) / maxOf(view.width, view.height, 1)
            val bitmap = runCatching {
                view.getBitmap(
                    (view.width * scale).roundToInt().coerceAtLeast(1),
                    (view.height * scale).roundToInt().coerceAtLeast(1),
                )
            }.getOrNull()
            if (bitmap != null) {
                if (captureGlass) source.glassFrame = bitmap.asImageBitmap()
                frame = withContext(Dispatchers.Default) {
                    (if (clearVideo) bitmap else FastBlur.stackBlur(
                        bitmap,
                        radius = if (captureGlass) 32 else 8,
                        canReuseInBitmap = !captureGlass,
                    )).asImageBitmap()
                }
                if (!isPlaying) break
            }
            delay(125L)
        }
    }
    Canvas(modifier) {
        frame?.let { drawMotionFrame(it, centerCrop = clearVideo) }
    }
}


internal fun DrawScope.drawMotionFrame(image: ImageBitmap, centerCrop: Boolean = true) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val srcWidth = if (centerCrop) (size.width / scale).roundToInt().coerceIn(1, image.width) else image.width
    val srcHeight = if (centerCrop) (size.height / scale).roundToInt().coerceIn(1, image.height) else image.height
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcWidth) / 2, (image.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    )
}
