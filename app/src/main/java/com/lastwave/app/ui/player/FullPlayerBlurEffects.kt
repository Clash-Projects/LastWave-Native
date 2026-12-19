@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player


import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asComposeRenderEffect

/** Blurs only the [top, bottom] band, feathered inside its edges, over the
 *  sharp source. One layer, so a canvas TextureView still plays under it. */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
internal fun lyricsAreaBlur(radius: Float, top: Float, bottom: Float, feather: Float): androidx.compose.ui.graphics.RenderEffect {
    val edge = (feather / (bottom - top)).coerceAtMost(0.5f)
    return maskedArtworkBlur(
        radius,
        android.graphics.LinearGradient(
            0f, top, 0f, bottom,
            intArrayOf(0, android.graphics.Color.BLACK, android.graphics.Color.BLACK, 0),
            floatArrayOf(0f, edge, 1f - edge, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        ),
    )
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
internal fun canvasGradientBlur(radius: Float, height: Float): androidx.compose.ui.graphics.RenderEffect =
    maskedArtworkBlur(
        radius,
        // Keep the top clear and blend across the lower canvas, including behind
        // the controls. A lyrics band plus bottom fade hid most of this blur.
        android.graphics.LinearGradient(
            0f, height * 0.20f, 0f, height * 0.65f,
            android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK,
            android.graphics.Shader.TileMode.CLAMP,
        ),
    )

/**
 * Caches the masked artwork blur [androidx.compose.ui.graphics.RenderEffect]
 * so animated radius changes only rebuild when quantized radius or bounds change.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
internal class LyricsAreaBlurCache {
    private var lastRadiusStep = Int.MIN_VALUE
    private var lastTopStep = Int.MIN_VALUE
    private var lastBottomStep = Int.MIN_VALUE
    private var lastFeatherStep = Int.MIN_VALUE
    private var lastEffect: androidx.compose.ui.graphics.RenderEffect? = null

    fun get(radius: Float, top: Float, bottom: Float, feather: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (radius <= 0.5f || bottom <= top) return null
        val rStep = (radius * 2f).toInt()
        val tStep = top.toInt()
        val bStep = bottom.toInt()
        val fStep = feather.toInt()
        val cached = lastEffect
        if (cached != null && rStep == lastRadiusStep && tStep == lastTopStep &&
            bStep == lastBottomStep && fStep == lastFeatherStep
        ) {
            return cached
        }
        val effect = lyricsAreaBlur(rStep / 2f, tStep.toFloat(), bStep.toFloat(), fStep.toFloat())
        lastRadiusStep = rStep
        lastTopStep = tStep
        lastBottomStep = bStep
        lastFeatherStep = fStep
        lastEffect = effect
        return effect
    }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun maskedArtworkBlur(radius: Float, mask: android.graphics.Shader): androidx.compose.ui.graphics.RenderEffect {
    val band = android.graphics.RenderEffect.createShaderEffect(mask)
    val blur = android.graphics.RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP)
    val blurredBand = android.graphics.RenderEffect.createBlendModeEffect(blur, band, android.graphics.BlendMode.DST_IN)
    // A zero offset is the untouched source: the sharp art around the band.
    val sharp = android.graphics.RenderEffect.createOffsetEffect(0f, 0f)
    return android.graphics.RenderEffect.createBlendModeEffect(sharp, blurredBand, android.graphics.BlendMode.SRC_OVER)
        .asComposeRenderEffect()
}
