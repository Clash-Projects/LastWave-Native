@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player


import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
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
