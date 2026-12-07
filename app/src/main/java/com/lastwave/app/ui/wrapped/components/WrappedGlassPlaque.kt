package com.lastwave.app.ui.wrapped.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Card 09 frosted glass plaque surface matching .glass-plaque-v2.
 * Top highlight border, deep shadow elevation, and multi-stop translucent slate tint.
 * Paired with Card 09's blurred artwork layer (native RenderEffect blur on API 31+,
 * pre-blurred bitmap fallback on API 24-30) so every Android version renders smoothly.
 */
@Composable
fun WrappedGlassPlaque(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 24.dp,
                shape = shape,
                ambientColor = Color(0x7A000000),
                spotColor = Color(0x7A000000),
            )
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x2EF1F5F9),
                        Color(0x751C1F2A),
                        Color(0x990A0E18),
                    ),
                ),
            )
            .border(
                BorderStroke(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0x57F1F5F9),
                            Color(0x1FF1F5F9),
                            Color(0x28F1F5F9),
                        ),
                    ),
                ),
                shape = shape,
            ),
        content = content,
    )
}
