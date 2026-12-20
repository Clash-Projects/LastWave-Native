package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.lastwave.app.data.skin.SkinBackground
import com.lastwave.app.data.skin.SkinMotionProperty
import com.lastwave.app.data.skin.SkinPose

/** The page's background: still as ever, or with its loop, or its layers one over the other. */
@Composable
internal fun SkinMovingBackground(page: SkinPage) {
    val bg = page.spec.background
    if (bg.layers.isEmpty() && bg.loop == null && bg.opacity == 1f) {
        SkinPlayerBackground(page.skin, bg, page.track)
        return
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(bg.color?.toColor() ?: MaterialTheme.colorScheme.background)) {
        bg.layers.ifEmpty { listOf(bg) }.forEach { layer ->
            SkinPlayerBackground(page.skin, layer, page.track, Modifier.backgroundLoop(layer, page.active), base = Color.Transparent)
        }
        // Without layers the background draws its own.
        if (bg.layers.isNotEmpty() && bg.dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bg.dim)))
    }
}

@Composable
private fun Modifier.backgroundLoop(layer: SkinBackground, active: Boolean): Modifier {
    val loop = layer.loop
    val phase = rememberSkinPhase(active && loop != null, loop?.seconds ?: 1f)
    val pose = remember { SkinPose() }
    return graphicsLayer {
        pose.reset()
        loop?.addTo(pose, phase.value)
        translationX = pose[SkinMotionProperty.X] * size.width
        translationY = pose[SkinMotionProperty.Y] * size.height
        scaleX = pose[SkinMotionProperty.SCALE]
        scaleY = scaleX
        alpha = layer.opacity * pose[SkinMotionProperty.OPACITY]
    }
}
