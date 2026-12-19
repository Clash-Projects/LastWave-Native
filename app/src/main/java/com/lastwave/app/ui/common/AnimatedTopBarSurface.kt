package com.lastwave.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Floating top bar that fades in its colour and elevation once a list scrolls under it.
 * The animated values are read here, so each frame of the fade recomposes only this bar,
 * not the whole screen and list around it.
 */
@Composable
internal fun AnimatedTopBarSurface(
    color: Color,
    durationMillis: Int,
    modifier: Modifier = Modifier,
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val animatedColor by animateColorAsState(color, tween(durationMillis), label = "topBarBg")
    val animatedElevation by animateDpAsState(elevation, tween(durationMillis), label = "topBarElevation")
    Surface(
        color = animatedColor,
        tonalElevation = animatedElevation,
        shadowElevation = animatedElevation,
        modifier = modifier,
        content = content,
    )
}
