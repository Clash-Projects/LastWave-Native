package com.lastwave.app.ui.wrapped.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.data.SlidePalette
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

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

/**
 * Shared Wrapped backdrop: obsidian base, technical grid, and a liquid-chrome waveform topography
 * refracting cyan / ultraviolet / silver. [palette] only tints a faint aurora so each card keeps a
 * hint of identity while the whole story reads as one object.
 */
@Composable
fun AnimatedMeshGradient(
    palette: SlidePalette,
    animated: Boolean,
    elapsedMsProvider: () -> Long = { 0L },
    modifier: Modifier = Modifier,
) {
    val tint by animateColorAsState(palette.accent, tween(700), label = "prismTint")
    val noiseShader = remember { WrappedNoiseShaderCache.getOrCreate() }
    val noisePaint = remember { android.graphics.Paint().apply { shader = noiseShader; alpha = 14 } }
    val wavePath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = elapsedMsProvider()
        val sec = if (animated) t / 1000f else 0f
        val maxDim = max(w, h)

        drawRect(Brush.verticalGradient(listOf(Color(0xFF080A12), Color(0xFF06070D), Color(0xFF05060B))))

        // Faint aurora: per-card tint top-right, ultraviolet low-left.
        val drift = WrappedTimeMath.pingPongPhase(t, 14_000L, animated)
        drawRect(
            Brush.radialGradient(
                listOf(tint.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(w * (0.78f + 0.08f * drift), h * 0.08f),
                radius = maxDim * 0.62f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color(0x1F7B5CFF), Color.Transparent),
                center = Offset(w * (0.12f - 0.06f * drift), h * 0.86f),
                radius = maxDim * 0.55f,
            ),
        )

        // Technical grid with registration crosses every fourth intersection.
        val cell = 28.dp.toPx()
        val gridColor = Color.White.copy(alpha = 0.022f)
        var gx = 0f
        while (gx <= w) { drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), 1f); gx += cell }
        var gy = 0f
        while (gy <= h) { drawLine(gridColor, Offset(0f, gy), Offset(w, gy), 1f); gy += cell }
        val cross = 3.dp.toPx()
        val crossColor = Color.White.copy(alpha = 0.10f)
        var ix = cell * 4f
        while (ix < w) {
            var iy = cell * 4f
            while (iy < h) {
                drawLine(crossColor, Offset(ix - cross, iy), Offset(ix + cross, iy), 1f)
                drawLine(crossColor, Offset(ix, iy - cross), Offset(ix, iy + cross), 1f)
                iy += cell * 4f
            }
            ix += cell * 4f
        }

        // Liquid-chrome waveform topography: stacked frequency contours in perspective.
        val lines = 30
        val step = 5.dp.toPx()
        // Colour flows along the contours: a mirrored spectrum sliding slowly sideways.
        val flow = sec * w * 0.035f
        val front = Brush.horizontalGradient(
            0.00f to Color(0xFF7DF4FF),
            0.30f to Color(0xFFA48BFF),
            0.55f to Color(0xFFE9EDF4),
            0.80f to tint,
            1.00f to Color(0xFF7DF4FF),
            startX = -flow,
            endX = w * 1.3f - flow,
            tileMode = TileMode.Mirror,
        )
        // Edge fade so contours dissolve into the vignette rather than hitting the bezel.
        val edgeFade = Brush.horizontalGradient(
            0.0f to Color(0xFF06070D),
            0.10f to Color.Transparent,
            0.90f to Color.Transparent,
            1.0f to Color(0xFF06070D),
        )
        for (j in 0 until lines) {
            val d = j / (lines - 1f)
            val depth = d * d
            val baseY = h * (0.56f + 0.40f * depth)
            val amp = h * (0.018f + 0.060f * d)
            val k1 = (2f * PI.toFloat() / w) * (1.1f + 0.4f * (1f - d))
            val k2 = (2f * PI.toFloat() / w) * 2.7f
            val centre = w * (0.5f + 0.18f * sin(sec * 0.11f + j * 0.05f))
            wavePath.reset()
            var x = 0f
            var first = true
            while (x <= w + step) {
                val e = (x - centre) / (w * 0.42f)
                val envelope = kotlin.math.exp(-e * e)
                val y = baseY - amp * envelope * (
                    0.62f * sin(x * k1 + sec * 0.55f + j * 0.23f) +
                        0.28f * sin(x * k2 - sec * 0.85f + j * 0.11f) +
                        0.10f * sin(x * k2 * 2.3f + sec * 1.3f)
                    ) - amp * 0.9f * envelope
                if (first) { wavePath.moveTo(x, y); first = false } else wavePath.lineTo(x, y)
                x += step
            }
            val alpha = 0.10f + 0.42f * d
            drawPath(wavePath, front, alpha = alpha, style = Stroke(width = (0.6f + 1.0f * d).dp.toPx()))
            // Molten crest: a bright specular contour with a soft halo.
            if (j == (lines * 0.62f).toInt()) {
                drawPath(wavePath, front, alpha = 0.10f, style = Stroke(width = 10.dp.toPx()))
                drawPath(wavePath, front, alpha = 0.22f, style = Stroke(width = 4.dp.toPx()))
                drawPath(wavePath, Color.White, alpha = 0.75f, style = Stroke(width = 1.2.dp.toPx()))
            }
        }

        drawRect(edgeFade, topLeft = Offset(0f, h * 0.45f), size = androidx.compose.ui.geometry.Size(w, h * 0.55f), alpha = 0.85f)

        // Vignette, then film grain.
        drawRect(
            Brush.radialGradient(
                0.45f to Color.Transparent,
                1.0f to Color(0xCC030408),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = maxDim * 0.82f,
            ),
        )
        drawRect(Brush.verticalGradient(0.0f to Color(0x9906070D), 0.16f to Color.Transparent))
        drawIntoCanvas { canvas -> canvas.nativeCanvas.drawPaint(noisePaint) }
    }
}
