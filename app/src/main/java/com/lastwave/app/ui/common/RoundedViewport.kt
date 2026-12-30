package com.lastwave.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.skin.SkinCornerShape

/** Clip the presented pixels outside the scroll/elastic transforms. A glass source
 * inside this clip still records the full list, including the part behind the header.
 * A simple round rect keeps this on the hardware outline path during flings.
 */
@Composable
internal fun Modifier.roundedViewport(
    top: Dp = 0.dp,
    gutter: Dp = 0.dp,
    radius: Dp = GroupOuterRadius,
    topRadius: Dp = radius,
): Modifier {
    val corners = SkinCornerShape(topStart = topRadius, topEnd = topRadius, bottomEnd = radius, bottomStart = radius)
    if (top == 0.dp && gutter == 0.dp) return clip(corners)
    return clip(remember(corners, top, gutter) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                val bounds = with(density) {
                    val x = gutter.roundToPx().toFloat().coerceIn(0f, size.width / 2)
                    val y = top.roundToPx().toFloat().coerceIn(0f, size.height)
                    Rect(x, y, size.width - x, size.height)
                }
                val maxR = bounds.size.minDimension / 2
                val ltr = layoutDirection == LayoutDirection.Ltr
                val tl = (if (ltr) corners.topStart else corners.topEnd).toPx(bounds.size, density).coerceIn(0f, maxR)
                val tr = (if (ltr) corners.topEnd else corners.topStart).toPx(bounds.size, density).coerceIn(0f, maxR)
                val br = (if (ltr) corners.bottomEnd else corners.bottomStart).toPx(bounds.size, density).coerceIn(0f, maxR)
                val bl = (if (ltr) corners.bottomStart else corners.bottomEnd).toPx(bounds.size, density).coerceIn(0f, maxR)
                return when {
                    tl == 0f && tr == 0f && br == 0f && bl == 0f -> Outline.Rectangle(bounds)
                    tl == tr && tr == br && br == bl -> Outline.Rounded(RoundRect(bounds, CornerRadius(tl)))
                    else -> Outline.Rounded(
                        RoundRect(
                            bounds,
                            topLeft = CornerRadius(tl),
                            topRight = CornerRadius(tr),
                            bottomRight = CornerRadius(br),
                            bottomLeft = CornerRadius(bl),
                        ),
                    )
                }
            }
        }
    })
}
