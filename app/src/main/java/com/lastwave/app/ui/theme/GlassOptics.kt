package com.lastwave.app.ui.theme

import androidx.compose.ui.geometry.isSpecified
import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.shapes.RoundedRectangularShape

/** Dimensions are in dp. Type and icons draw after this pass and are never sampled. */
internal enum class GlassOptics(
    val frost: Float, val bevel: Float, val bend: Float, val glint: Float, val fringe: Float,
) {
    Capsule(2.6f, 12f, 8.5f, 0.60f, 1.4f),
    Control(1.8f, 9f, 6f, 0.52f, 1.0f),
    Media(3f, 8f, 5f, 0.44f, 0f),
    Header(9f, 13f, 7f, 0.25f, 0.7f),
    Panel(11f, 10f, 5f, 0.22f, 0f),
    Selector(0f, 12f, 9f, 0.45f, 1.1f),
}

/**
 * One cached program per backdrop node. Preserve the actual corner radii, including
 * asymmetric corners on joined controls. Large panes have no RGB split and the
 * header bends only at its free edge. Android 12 retains native frost and tint.
 */
internal fun BackdropEffectScope.glassOptics(
    optics: GlassOptics,
    dark: Boolean,
    amount: Float = 1f,
    illuminate: Boolean = true,
    adaptive: Boolean = true,
) {
    if (!size.isSpecified || size.isEmpty() || amount <= 0f) return
    val modern = Build.VERSION.SDK_INT >= 33
    if (optics.frost > 0f) {
        colorControls(saturation = if (optics == GlassOptics.Header) 1.25f else 1.12f)
        blur((if (modern) optics.frost else maxOf(optics.frost, 6f)).dp.toPx())
    }
    if (!modern) return
    val limit = size.minDimension * 0.5f
    val band = minOf(optics.bevel.dp.toPx(), limit * 0.72f)
    val tl: Float
    val tr: Float
    val br: Float
    val bl: Float
    when (val corners = shape) {
        is RoundedRectangularShape -> {
            val r = corners.corners(size, layoutDirection, this)
            tl = r.topLeft
            tr = r.topRight
            br = r.bottomRight
            bl = r.bottomLeft
        }
        is CornerBasedShape -> {
            val ltr = layoutDirection == LayoutDirection.Ltr
            tl = (if (ltr) corners.topStart else corners.topEnd).toPx(size, this)
            tr = (if (ltr) corners.topEnd else corners.topStart).toPx(size, this)
            br = (if (ltr) corners.bottomEnd else corners.bottomStart).toPx(size, this)
            bl = (if (ltr) corners.bottomStart else corners.bottomEnd).toPx(size, this)
        }
        else -> return // Custom paths keep their original clip and frost.
    }
    val inset = padding
    val extent = size
    val unit = density
    val displacement = minOf(optics.bend.dp.toPx(), band * 0.86f) * amount
    val contrast = if (!adaptive) 0f else if (dark) -1f else 1f
    runtimeShaderEffect("LastWaveOptics", GlassShader, "scene") {
        setFloatUniform("extent", extent.width, extent.height)
        setFloatUniform("radii", minOf(tl, limit), minOf(tr, limit), minOf(br, limit), minOf(bl, limit))
        setFloatUniform("geometry", inset, unit, band, displacement)
        setFloatUniform("finish", if (illuminate) optics.glint * amount else 0f,
            optics.fringe * unit * amount, contrast, if (optics == GlassOptics.Header) 1f else 0f)
    }
}

private const val GlassShader = """
uniform shader scene;
uniform float2 extent;
uniform float4 radii;
uniform float4 geometry;
uniform float4 finish;

half4 main(float2 xy) {
    float2 h = extent * 0.5;
    float2 p = xy - geometry.x - h;
    float r = p.y < 0.0 ? (p.x < 0.0 ? radii.x : radii.y)
                        : (p.x < 0.0 ? radii.w : radii.z);
    float2 q = abs(p) - h + r;
    float2 arc = max(q, 0.0);
    float corner = length(arc);
    float depth = r - corner - min(0.0, max(q.x, q.y));
    float2 normal = sign(p) * (corner > 0.001 ? arc / max(corner, 0.001) :
        (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
    float t = clamp(1.0 - depth / geometry.z, 0.0, 1.0);
    float bevel = t * t * mix(1.0, max(normal.y, 0.0), finish.w);
    // Across a long straight edge, a normal-only offset leaves every vertical
    // feature perfectly straight. Include the tangential component of the
    // ray from the lens center to magnify details towards the two ends.
    float2 radial = p / h;
    float2 tangent = radial - normal * dot(radial, normal);
    float2 ray = normal + 0.85 * tangent;
    float2 sampleAt = xy - ray * (bevel * geometry.w);
    half4 pixel = scene.eval(sampleAt);
    float3 rgb = float3(pixel.rgb);
    if (bevel > 0.02 && finish.y > 0.0) {
        float2 delta = ray * (finish.y * bevel);
        rgb.r = scene.eval(sampleAt + delta).r;
        rgb.b = scene.eval(sampleAt - delta).b;
    }
    // Compress just the values that would wash out foreground text. No readback.
    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
    if (finish.z < 0.0) rgb *= 1.0 - 0.53 * smoothstep(0.22, 0.95, luma);
    if (finish.z > 0.0) rgb = mix(rgb, float3(pixel.a), 0.52 * (1.0 - smoothstep(0.0, 0.80, luma)));
    // A broad reflected shoulder and narrow, oblique key light at the wall.
    float facing = dot(normal, float2(-0.58, -0.8146));
    float light = max(facing, 0.0) + 0.72 * max(-facing, 0.0);
    float rim = 1.0 - smoothstep(0.0, 1.35 * geometry.y, depth);
    float shine = finish.x * bevel * (0.16 + 0.84 * light * light) * (0.20 + 0.80 * rim);
    rgb = mix(rgb, float3(pixel.a), shine);
    return half4(half3(clamp(rgb, 0.0, float(pixel.a))), pixel.a);
}
"""
