package com.lastwave.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.ExpressiveMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@Stable
internal class PlayerLikeMotion {
    var button by mutableStateOf<Offset?>(null)
    var buttonWidth by mutableFloatStateOf(0f)
    var artwork by mutableStateOf<Offset?>(null)
}

internal val LocalPlayerLikeMotion = staticCompositionLocalOf<PlayerLikeMotion?> { null }

@Composable
internal fun Modifier.playerLikeArtwork(): Modifier {
    val motion = LocalPlayerLikeMotion.current ?: return this
    return onGloballyPositioned { coordinates ->
        motion.artwork = coordinates.positionInRoot() +
            Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
    }
}

@Composable
internal fun PlayerLikeAnimation(
    trigger: Int,
    trackKey: String,
    modifier: Modifier = Modifier,
) {
    val motion = LocalPlayerLikeMotion.current ?: return
    val initialTrigger = remember(trackKey) { trigger }
    val progress = remember(trackKey) { Animatable(1f) }
    val scale = remember(trackKey) { Animatable(1f) }
    var origin by remember(trackKey) { mutableStateOf(Offset.Zero) }
    var destination by remember(trackKey) { mutableStateOf(Offset.Zero) }
    var originScale by remember(trackKey) { mutableFloatStateOf(0.25f) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val iconPixels = with(LocalDensity.current) { 88.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    val foreground = LocalPlayerForeground.current
    LaunchedEffect(trackKey, trigger) {
        if (trigger == initialTrigger) return@LaunchedEffect
        destination = motion.artwork ?: motion.button ?: return@LaunchedEffect
        origin = motion.button ?: destination
        originScale = (motion.buttonWidth * 0.52f / iconPixels).coerceIn(0.2f, 1f)
        progress.snapTo(0f)
        scale.snapTo(0.8f)
        coroutineScope {
            launch { scale.animateTo(1f, ExpressiveMotion.spatialSlow()) }
            progress.animateTo(1f, tween(1300, easing = LinearEasing))
        }
    }
    // Draw above the complete player so the return path cannot be clipped by the artwork pane.
    Box(
        modifier.onGloballyPositioned { overlayOrigin = it.positionInRoot() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        if (progress.value >= 1f) return@Box
        Canvas(Modifier.fillMaxSize()) {
            val p = progress.value
            val burst = ((p - 0.22f) / 0.5f).coerceIn(0f, 1f)
            val visibility = ((p - 0.20f) / 0.10f).coerceIn(0f, 1f)
            val center = destination - overlayOrigin
            repeat(2) { wave ->
                val travel = ((burst - wave * 0.12f) / (1f - wave * 0.12f)).coerceIn(0f, 1f)
                drawCircle(
                    color = accent,
                    center = center,
                    radius = 90.dp.toPx() * (0.36f + 0.6f * travel),
                    alpha = (1f - travel) * 0.55f * visibility,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            repeat(8) { index ->
                val angle = index * Math.PI / 4.0
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val radius = 90.dp.toPx() * (0.44f + 0.5f * burst)
                drawLine(
                    color = foreground,
                    start = center + direction * radius,
                    end = center + direction * (radius + 10.dp.toPx() * (1f - burst)),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    alpha = (1f - burst) * 0.8f * visibility,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(88.dp).graphicsLayer {
                val p = progress.value
                val flight = when {
                    p < 0.30f -> FastOutSlowInEasing.transform(p / 0.30f)
                    p < 0.60f -> 1f
                    else -> 1f - FastOutSlowInEasing.transform((p - 0.60f) / 0.40f)
                }
                val arc = sin(Math.PI * flight).toFloat()
                val center = origin + (destination - origin) * flight - overlayOrigin
                translationX = center.x - size.width / 2f + 20.dp.toPx() * arc
                translationY = center.y - size.height / 2f
                scaleX = (originScale + (1f - originScale) * flight) * scale.value
                scaleY = scaleX
                rotationZ = -12f * arc
                alpha = ((1f - p) / 0.04f).coerceIn(0f, 1f)
            },
        )
    }
}
