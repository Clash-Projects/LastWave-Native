#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

/// Liquid Glass backdrop refraction shader applied to the glass background layer
/// via SwiftUI `.layerEffect`. Uses an exact rounded-rectangle SDF so optical edge
/// dispersion and specular sheen hug pill and card curvature without blurring interior text.
[[stitchable]] half4 liquidGlassRefract(
    float2 position,
    SwiftUI::Layer layer,
    float2 size,
    float cornerRadius,
    float refraction,
    float chromaticShift,
    float edgeHighlight
) {
    float2 safeSize = max(size, float2(2.0));
    float2 uv = position / safeSize;
    float2 halfSize = safeSize * 0.5;
    float r = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));

    float2 p = position - halfSize;
    float2 q = abs(p) - (halfSize - float2(r));
    float sdf = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;

    float bezel = clamp(min(halfSize.x, halfSize.y) * 0.34, 5.0, 12.0);
    float rim = smoothstep(-bezel, 0.0, sdf);

    half4 outColor;
    if (rim > 0.001) {
        float2 sgn = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
        float2 rawNormal = (q.x > 0.0 || q.y > 0.0)
            ? (max(q, 0.0) * sgn)
            : ((q.x > q.y) ? float2(sgn.x, 0.0) : float2(0.0, sgn.y));
        float lenN = length(rawNormal);
        float2 normal = lenN > 0.0001 ? (rawNormal / lenN) : float2(0.0, -1.0);
        float2 offset = normal * (rim * rim * refraction);

        half4 rSample = layer.sample(position - offset * (1.0 + chromaticShift));
        half4 gSample = layer.sample(position - offset);
        half4 bSample = layer.sample(position - offset * (1.0 - chromaticShift));
        outColor = half4(rSample.r, gSample.g, bSample.b, gSample.a);
    } else {
        outColor = layer.sample(position);
    }

    float topSheen = pow(clamp(1.0 - uv.y * 1.55, 0.0, 1.0), 2.2) * 0.055;
    float rimLight = smoothstep(-2.4, 0.0, sdf) * edgeHighlight * (0.45 + 0.55 * clamp(1.0 - uv.y, 0.0, 1.0));
    outColor.rgb += half3((topSheen + rimLight) * float(outColor.a));
    return outColor;
}

/// Subtle animated grain overlay for ambient player backdrops.
[[stitchable]] half4 filmGrain(
    float2 position,
    half4 color,
    float intensity,
    float seed
) {
    float n = fract(sin(dot(position + seed, float2(12.9898, 78.233))) * 43758.5453);
    float delta = (n - 0.5) * intensity;
    return half4(clamp(color.rgb + half3(delta), 0.0h, 1.0h), color.a);
}
