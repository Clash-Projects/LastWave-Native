package com.lastwave.app.ui.wrapped.components

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import kotlin.math.max
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val SMOKED_GLASS_GRAIN_AGSL = """
    half4 main(float2 fragCoord) {
        float n = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);
        float grain = (n - 0.5) * 0.052;
        float a = abs(grain);
        half c = grain >= 0.0 ? 1.0 : 0.0;
        return half4(c * a, c * a, c * a, a);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createAgslGrainPaint(): Paint = Paint().apply {
    shader = RuntimeShader(SMOKED_GLASS_GRAIN_AGSL)
    isDither = false
}

/**
 * Smoked frosted-glass archive plaque replicating dark charcoal/graphite physical glass.
 * On API 31+ with [backdrop], applies strong localized frosted diffusion strictly within the
 * rounded plaque bounds while leaving fullscreen artwork recognizable around it.
 * Falls back cleanly on pre-API 31 and software-rendered surfaces.
 */
@Composable
fun WrappedGlassPlaque(
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember { RoundedCornerShape(24.dp) }
    val grainPaint = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslGrainPaint()
        } else {
            Paint().apply {
                shader = WrappedNoiseShaderCache.getOrCreate()
                alpha = 10
            }
        }
    }

    val surfaceModifier = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                colorControls(
                    brightness = -0.02f,
                    contrast = 1.06f,
                    saturation = 1.12f,
                )
                blur(26.dp.toPx())
            },
            onDrawBackdrop = { drawBackdrop -> drawBackdrop() },
            onDrawSurface = {
                drawSmokedCharcoalGlassSurface(
                    hasLiveBackdrop = true,
                    grainPaint = grainPaint,
                )
            },
        )
    } else {
        Modifier
            .clip(shape)
            .drawBehind {
                drawSmokedCharcoalGlassSurface(
                    hasLiveBackdrop = false,
                    grainPaint = grainPaint,
                )
            }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 22.dp,
                shape = shape,
                ambientColor = Color(0xA6000000),
                spotColor = Color(0xBA000000),
            )
            .then(surfaceModifier),
        content = content,
    )
}

private fun DrawScope.drawSmokedCharcoalGlassSurface(
    hasLiveBackdrop: Boolean,
    grainPaint: Paint,
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val maxDim = max(w, h)
    val outerCornerPx = 24.dp.toPx()

    // 1. Deep smoked charcoal/graphite optical absorption over the blurred artwork.
    drawRect(
        brush = Brush.linearGradient(
            colors = if (hasLiveBackdrop) {
                listOf(
                    Color(0x7824252A),
                    Color(0x8A17181C),
                    Color(0x9C101114),
                )
            } else {
                listOf(
                    Color(0xA624262B),
                    Color(0xB8181A1F),
                    Color(0xC7111216),
                )
            },
            start = Offset.Zero,
            end = Offset(w, h),
        ),
    )

    // 2. Broad, soft studio diffusion reflections across upper-left and lower-right regions.
    drawRect(
        brush = Brush.radialGradient(
            0.0f to Color(0x1CF8FAFC),
            0.38f to Color(0x0DE2E8F0),
            0.78f to Color.Transparent,
            center = Offset(w * 0.16f, h * 0.08f),
            radius = maxDim * 0.85f,
        ),
        blendMode = BlendMode.Screen,
    )
    drawRect(
        brush = Brush.linearGradient(
            0.0f to Color(0x12FFFFFF),
            0.30f to Color(0x07FFFFFF),
            0.65f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(w * 0.92f, h * 0.56f),
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            0.0f to Color(0x18FFFFFF),
            0.07f to Color(0x08FFFFFF),
            0.22f to Color.Transparent,
        ),
    )
    drawRect(
        brush = Brush.radialGradient(
            0.0f to Color(0x10F8FAFC),
            0.46f to Color(0x05F1F5F9),
            0.85f to Color.Transparent,
            center = Offset(w * 0.84f, h * 0.88f),
            radius = maxDim * 0.65f,
        ),
        blendMode = BlendMode.Screen,
    )

    // Subtle lower tonal anchor for depth and crisp footer contrast.
    drawRect(
        brush = Brush.verticalGradient(
            0.64f to Color.Transparent,
            1.0f to Color(0x28000000),
        ),
    )

    // 3. Static, ultra-subtle monochromatic micro-grain (frosted surface tooth).
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    // 4. Inner bevel highlight lip + subtle bottom thickness shadow trough.
    val bevelInset = 1.25.dp.toPx()
    val bevelStroke = 1.dp.toPx()
    val bevelRadius = (outerCornerPx - bevelInset).coerceAtLeast(0f)
    val bevelSize = Size((w - bevelInset * 2f).coerceAtLeast(0f), (h - bevelInset * 2f).coerceAtLeast(0f))
    drawRoundRect(
        brush = Brush.verticalGradient(
            0.0f to Color(0x36FFFFFF),
            0.16f to Color(0x10FFFFFF),
            0.52f to Color.Transparent,
            0.90f to Color.Transparent,
            1.0f to Color(0x14E2E8F0),
        ),
        topLeft = Offset(bevelInset, bevelInset),
        size = bevelSize,
        cornerRadius = CornerRadius(bevelRadius),
        style = Stroke(width = bevelStroke),
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            0.78f to Color.Transparent,
            1.0f to Color(0x36000000),
        ),
        topLeft = Offset(bevelInset, bevelInset),
        size = bevelSize,
        cornerRadius = CornerRadius(bevelRadius),
        style = Stroke(width = bevelStroke),
    )

    // 5. Refined directional outer hairline rim catching light asymmetrically.
    val edgeStroke = 1.dp.toPx()
    val edgeHalf = edgeStroke / 2f
    val edgeRadius = (outerCornerPx - edgeHalf).coerceAtLeast(0f)
    drawRoundRect(
        brush = Brush.linearGradient(
            0.0f to Color(0x6AF8FAFC),
            0.24f to Color(0x38E2E8F0),
            0.56f to Color(0x14CBD5E1),
            0.84f to Color(0x2AE2E8F0),
            1.0f to Color(0x3CF1F5F9),
            start = Offset.Zero,
            end = Offset(w, h),
        ),
        topLeft = Offset(edgeHalf, edgeHalf),
        size = Size((w - edgeStroke).coerceAtLeast(0f), (h - edgeStroke).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(edgeRadius),
        style = Stroke(width = edgeStroke),
    )
}
