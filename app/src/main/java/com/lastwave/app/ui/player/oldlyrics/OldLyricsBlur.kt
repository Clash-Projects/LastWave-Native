package com.lastwave.app.ui.player.oldlyrics

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.roundToInt

private val cachedOldLyricsBlurs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    AtomicReferenceArray<RenderEffect>(129)
} else null

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun cachedOldBlurEffect(radius: Float): RenderEffect {
    val step = (radius * 2f).roundToInt()
    val cache = cachedOldLyricsBlurs
    if (cache == null || step !in 1..128) {
        return android.graphics.RenderEffect.createBlurEffect(
            radius, radius,
            android.graphics.Shader.TileMode.CLAMP,
        ).asComposeRenderEffect()
    }
    cache.get(step)?.let { return it }
    val quantized = step / 2f
    return android.graphics.RenderEffect.createBlurEffect(
        quantized, quantized,
        android.graphics.Shader.TileMode.CLAMP,
    ).asComposeRenderEffect().also { cache.compareAndSet(step, null, it) }
}

/**
 * Applies a Gaussian blur effect to the composable for the lyrics themes.
 *
 * Strategy:
 * - API 31+ (Android 12): hardware-accelerated RenderEffect, quantized and cached in 0.5 px steps.
 * - API < 31: graceful alpha-only degradation (no actual blur).
 */
fun Modifier.lyricsBlurEffect(blurRadius: Float): Modifier {
    if (blurRadius < 0.5f) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val effect = cachedOldBlurEffect(blurRadius)
        this.graphicsLayer {
            renderEffect = effect
        }
    } else {
        // Pre-API 31 fallback: reduce alpha proportionally to blur amount.
        this.graphicsLayer {
            alpha *= (1f - (blurRadius / 40f).coerceIn(0f, 0.4f))
        }
    }
}
