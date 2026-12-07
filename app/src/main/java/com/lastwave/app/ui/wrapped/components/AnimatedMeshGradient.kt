package com.lastwave.app.ui.wrapped.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.data.SlidePalette
import kotlin.math.max
import kotlin.math.roundToInt

internal object WrappedNoiseShaderCache {
    @Volatile
    private var shader: BitmapShader? = null

    fun getOrCreate(): BitmapShader {
        shader?.let { return it }
        synchronized(this) {
            shader?.let { return it }
            val size = 256
            val pixels = IntArray(size * size)
            var state = 0x51a7f319
            for (i in pixels.indices) {
                state += 0x6d2b79f5
                var t = (state xor (state ushr 15)) * (1 or state)
                t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
                val shade = (t xor (t ushr 14)) ushr 24
                pixels[i] = android.graphics.Color.argb(255, shade, shade, shade)
            }
            val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
            return BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
                shader = it
            }
        }
    }
}

@Composable
fun AnimatedMeshGradient(
    palette: SlidePalette,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    modifier: Modifier = Modifier,
) {
    val baseColor by animateColorAsState(palette.base, tween(550), label = "meshBase")
    val stop0 by animateColorAsState(palette.stops.first, tween(550), label = "meshStop0")
    val stop1 by animateColorAsState(palette.stops.second, tween(550), label = "meshStop1")
    val stop2 by animateColorAsState(palette.stops.third, tween(550), label = "meshStop2")

    val cycleMs = (palette.cycleSeconds * 1000f).roundToInt().coerceAtLeast(8000).toLong()
    val slowCycleMs = ((palette.cycleSeconds + 6f) * 1000f).roundToInt().coerceAtLeast(10000).toLong()

    val noiseShader = remember { WrappedNoiseShaderCache.getOrCreate() }
    val noisePaint = remember { android.graphics.Paint() }.apply {
        shader = noiseShader
        alpha = (palette.grainAlpha * 255f).roundToInt().coerceIn(0, 36)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = baseColor)

        val w = size.width
        val h = size.height
        val maxDim = max(w, h)
        if (w <= 0f || h <= 0f) return@Canvas

        // Read monotonic elapsed time inside Canvas draw phase -> pauses cleanly on hold with zero recomposition
        val elapsedMs = elapsedMsProvider()
        val phaseA = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(elapsedMs, cycleMs, animated))
        val phaseB = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(elapsedMs, slowCycleMs, animated))
        val phaseC = FastOutSlowInEasing.transform(WrappedTimeMath.pingPongPhase(elapsedMs, cycleMs, animated))

        val shift = maxDim * 0.11f

        val o0 = palette.origins.getOrElse(0) { 0.2f to 0.2f }
        val center0 = Offset(
            x = w * o0.first + lerpTri(phaseA, 0f, shift, -shift * 0.55f),
            y = h * o0.second + lerpTri(phaseA, 0f, shift * 0.65f, -shift * 0.4f),
        )
        val r0 = maxDim * lerpTri(phaseA, 0.72f, 0.80f, 0.68f)
        drawRect(
            brush = Brush.radialGradient(
                0.0f to stop0.copy(alpha = 0.84f),
                0.38f to stop0.copy(alpha = 0.42f),
                0.76f to Color.Transparent,
                center = center0,
                radius = r0,
            ),
        )

        val o1 = palette.origins.getOrElse(1) { 0.8f to 0.38f }
        val center1 = Offset(
            x = w * o1.first + lerpTri(phaseB, 0f, -shift * 0.8f, shift * 0.6f),
            y = h * o1.second + lerpTri(phaseB, 0f, shift * 0.5f, -shift * 0.7f),
        )
        val r1 = maxDim * lerpTri(phaseB, 0.74f, 0.70f, 0.82f)
        drawRect(
            brush = Brush.radialGradient(
                0.0f to stop1.copy(alpha = 0.80f),
                0.36f to stop1.copy(alpha = 0.38f),
                0.74f to Color.Transparent,
                center = center1,
                radius = r1,
            ),
        )

        val o2 = palette.origins.getOrElse(2) { 0.5f to 0.84f }
        val center2 = Offset(
            x = w * o2.first + (phaseC * 0.75f * shift),
            y = h * o2.second - (phaseC * 0.65f * shift),
        )
        val r2 = maxDim * (0.66f + 0.10f * phaseC)
        drawRect(
            brush = Brush.radialGradient(
                0.0f to stop2.copy(alpha = 0.46f),
                0.34f to stop2.copy(alpha = 0.18f),
                0.72f to Color.Transparent,
                center = center2,
                radius = r2,
            ),
        )

        drawRect(
            brush = Brush.radialGradient(
                0.35f to Color.Transparent,
                1.0f to Color(0x4704060E),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = maxDim * 0.85f,
            ),
        )

        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawPaint(noisePaint)
        }
    }
}

private fun lerpTri(t: Float, a: Float, b: Float, c: Float): Float =
    if (t <= 0.5f) a + (b - a) * (t * 2f) else b + (c - b) * ((t - 0.5f) * 2f)
