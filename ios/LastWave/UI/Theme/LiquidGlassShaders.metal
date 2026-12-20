#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

/// Liquid Glass backdrop refraction shader applied via SwiftUI `.layerEffect`.
/// Gently bends sampled backdrop pixels near rounded glass rims with subtle
/// chromatic dispersion and specular edge sheen — no heavy per-frame loops.
[[stitchable]] half4 liquidGlassRefract(
    float2 position,
    SwiftUI::Layer layer,
    float2 size,
    float refraction,
    float chromaticShift,
    float edgeHighlight
) {
    float2 safeSize = max(size, float2(1.0));
    float2 uv = position / safeSize;
    float2 centered = uv - 0.5;
    float distEdge = max(abs(centered.x), abs(centered.y)) * 2.0;
    float rim = smoothstep(0.62, 1.0, distEdge);

    float2 normal = normalize(centered + float2(0.0001));
    float2 offset = normal * (rim * rim * refraction);

    half4 rSample = layer.sample(position - offset * (1.0 + chromaticShift));
    half4 gSample = layer.sample(position - offset);
    half4 bSample = layer.sample(position - offset * (1.0 - chromaticShift));
    half4 outColor = half4(rSample.r, gSample.g, bSample.b, gSample.a);

    float topSheen = pow(clamp(1.0 - uv.y * 1.45, 0.0, 1.0), 2.0) * 0.09;
    float rimLight = smoothstep(0.88, 1.0, distEdge) * edgeHighlight;
    outColor.rgb += half3(topSheen + rimLight);
    return outColor;
}

/// Subtle animated grain overlay for lyric share cards and ambient player backdrops.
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
