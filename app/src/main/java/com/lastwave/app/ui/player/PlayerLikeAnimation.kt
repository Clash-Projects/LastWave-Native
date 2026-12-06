package com.lastwave.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.ExpressiveMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun PlayerLikeAnimation(
    trigger: Int,
    trackKey: String,
    modifier: Modifier = Modifier,
) {
    val initialTrigger = remember(trackKey) { trigger }
    val progress = remember(trackKey) { Animatable(1f) }
    val scale = remember(trackKey) { Animatable(0f) }
    val accent = MaterialTheme.colorScheme.primary
    val foreground = LocalPlayerForeground.current
    LaunchedEffect(trackKey, trigger) {
        if (trigger == initialTrigger) return@LaunchedEffect
        progress.snapTo(0f)
        scale.snapTo(0.25f)
        coroutineScope {
            launch { scale.animateTo(1f, ExpressiveMotion.spatialSlow()) }
            progress.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
        }
    }
    if (progress.value >= 1f) return

    Box(modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = progress.value
            repeat(2) { wave ->
                val travel = ((p - wave * 0.12f) / (1f - wave * 0.12f)).coerceIn(0f, 1f)
                drawCircle(
                    color = accent,
                    radius = size.minDimension * (0.18f + 0.3f * travel),
                    alpha = (1f - travel) * 0.55f,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            repeat(8) { index ->
                val angle = index * Math.PI / 4.0
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val radius = size.minDimension * (0.22f + 0.25f * p)
                drawLine(
                    color = foreground,
                    start = center + direction * radius,
                    end = center + direction * (radius + 10.dp.toPx() * (1f - p)),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    alpha = (1f - p) * 0.8f,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(88.dp).graphicsLayer {
                val p = progress.value
                alpha = ((1f - p) / 0.3f).coerceIn(0f, 1f)
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = -12f * (1f - p)
                translationY = -18.dp.toPx() * p * p
            },
        )
    }
}
