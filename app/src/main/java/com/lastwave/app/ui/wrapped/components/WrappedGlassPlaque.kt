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
import com.lastwave.app.ui.theme.frostedNavigationGlass
import com.lastwave.app.ui.theme.navigationRailTint
import io.github.fletchmckee.liquid.LiquidState
import kotlin.math.max
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val FROSTED_GLASS_GRAIN_AGSL = """
    half4 main(float2 fragCoord) {
        float n = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);
        float grain = (n - 0.5) * 0.092;
        float a = abs(grain);
        half c = grain >= 0.0 ? 1.0 : 0.0;
        return half4(c * a, c * a, c * a, a);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createFrostedGrainPaint(): Paint = Paint().apply {
    shader = RuntimeShader(FROSTED_GLASS_GRAIN_AGSL)
    isDither = false
}

/**
 * Card 09 frosted glass archive plaque sharing the floating navigation bar's frosted rail
 * material (fletchmckee.liquid on API 33+, kyant.backdrop blur on API 31-32, and static
 * frosted dark glass fallback on older devices) with soft grain, milky diffusion, and rim lighting.
 */
@Composable
fun WrappedGlassPlaque(
    liquidState: LiquidState? = null,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember { RoundedCornerShape(24.dp) }
    val grainPaint = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createFrostedGrainPaint()
        } else {
            Paint().apply {
                shader = WrappedNoiseShaderCache.getOrCreate()
                alpha = 16
            }
        }
    }

    val surfaceModifier = when {
        liquidState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            Modifier
                .frostedNavigationGlass(
                    state = liquidState,
                    shape = shape,
                    tint = navigationRailTint(isDark = true, alpha = 0.42f),
                    blurRadius = 22.dp,
                    refraction = 0.07f,
                    curve = 0.11f,
                    edge = 0.015f,
                    saturation = 1.12f,
                    dispersion = 0.012f,
                    contrast = 1.04f,
                )
                .clip(shape)
                .drawBehind {
                    drawFrostedPlaqueFinish(
                        usesLiquidShader = true,
                        hasLiveBlur = true,
                        grainPaint = grainPaint,
                    )
                }
        }
        backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(
                        brightness = -0.01f,
                        contrast = 1.05f,
                        saturation = 1.12f,
                    )
                    blur(24.dp.toPx())
                },
                onDrawBackdrop = { drawBackdrop -> drawBackdrop() },
                onDrawSurface = {
                    drawFrostedPlaqueFinish(
                        usesLiquidShader = false,
                        hasLiveBlur = true,
                        grainPaint = grainPaint,
                    )
                },
            )
        }
        else -> {
            Modifier
                .clip(shape)
                .drawBehind {
                    drawFrostedPlaqueFinish(
                        usesLiquidShader = false,
                        hasLiveBlur = false,
                        grainPaint = grainPaint,
                    )
                }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.38f),
            )
            .then(surfaceModifier),
        content = content,
    )
}

private fun DrawScope.drawFrostedPlaqueFinish(
    usesLiquidShader: Boolean,
    hasLiveBlur: Boolean,
    grainPaint: Paint,
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val maxDim = max(w, h)
    val outerCornerPx = 24.dp.toPx()

    // 1. Dark glass absorption matching the nav rail tone; kept lighter when liquid's tint is active.
    drawRect(
        brush = Brush.linearGradient(
            colors = when {
                usesLiquidShader -> listOf(
                    Color(0x30171A23),
                    Color(0x46111319),
                    Color(0x5A0D0F15),
                )
                hasLiveBlur -> listOf(
                    Color(0x681A1D26),
                    Color(0x7A111319),
                    Color(0x8E0D0F15),
                )
                else -> listOf(
                    Color(0x9E191C25),
                    Color(0xB0111319),
                    Color(0xC20D0F15),
                )
            },
            start = Offset.Zero,
            end = Offset(w, h),
        ),
    )

    // 2. Subtle milky diffusion + luminous polished nav-bar surface glow.
    drawRect(
        brush = Brush.verticalGradient(
            0.0f to Color(0x18F8FAFC),
            0.28f to Color(0x09F1F5F9),
            0.70f to Color(0x06E2E8F0),
            1.0f to Color(0x12F1F5F9),
        ),
    )
    drawRect(
        brush = Brush.radialGradient(
            0.0f to Color(0x1AF8FAFC),
            0.40f to Color(0x0AE2E8F0),
            0.80f to Color.Transparent,
            center = Offset(w * 0.16f, h * 0.10f),
            radius = maxDim * 0.82f,
        ),
        blendMode = BlendMode.Screen,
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

    // 3. Tactile monochromatic frosted grain across the pane.
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    // 4. Inner soft highlight rim and refined directional outer border (nav-bar capsule cues).
    val bevelInset = 1.25.dp.toPx()
    val bevelStroke = 0.9.dp.toPx()
    val bevelRadius = (outerCornerPx - bevelInset).coerceAtLeast(0f)
    val bevelSize = Size((w - bevelInset * 2f).coerceAtLeast(0f), (h - bevelInset * 2f).coerceAtLeast(0f))
    drawRoundRect(
        brush = Brush.verticalGradient(
            0.0f to Color(0x3EFFFFFF),
            0.18f to Color(0x14FFFFFF),
            0.55f to Color.Transparent,
            0.90f to Color.Transparent,
            1.0f to Color(0x16E2E8F0),
        ),
        topLeft = Offset(bevelInset, bevelInset),
        size = bevelSize,
        cornerRadius = CornerRadius(bevelRadius),
        style = Stroke(width = bevelStroke),
    )

    val edgeStroke = 0.9.dp.toPx()
    val edgeHalf = edgeStroke / 2f
    val edgeRadius = (outerCornerPx - edgeHalf).coerceAtLeast(0f)
    drawRoundRect(
        brush = Brush.linearGradient(
            0.0f to Color(0x70F8FAFC),
            0.24f to Color(0x3AE2E8F0),
            0.56f to Color(0x18CBD5E1),
            0.84f to Color(0x2EE2E8F0),
            1.0f to Color(0x42F1F5F9),
            start = Offset.Zero,
            end = Offset(w, h),
        ),
        topLeft = Offset(edgeHalf, edgeHalf),
        size = Size((w - edgeStroke).coerceAtLeast(0f), (h - edgeStroke).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(edgeRadius),
        style = Stroke(width = edgeStroke),
    )
}
