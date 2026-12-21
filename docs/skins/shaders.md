# Shaders and moving covers

A shader is an AGSL file in the skin, at most 64 KB. Name it as a path or as an object:

```json
{ "file": "fx/plasma.agsl", "animated": true, "beat": true, "uniforms": { "speed": 0.4 }, "fallback": "#101018" }
```

| Key | What it does |
|---|---|
| `animated` | `time` runs, so the shader redraws every frame. Leave it off unless the shader moves |
| `beat` | feeds `beat`, `bass`, `mid` and `treble` |
| `uniforms` | up to 16 numbers of your own, by name |
| `fallback` | a colour drawn where a shader that makes its own picture can't run |

## Where shaders go

| Place | Notes |
|---|---|
| `theme.screenShader` | over the whole app, Android 13+ only |
| `theme.coverShader` | over covers: live on the skinned player's cover (unless `player.artwork.shader` is set), one still picture elsewhere; those still ones need Android 13 |
| `player.backgroundShader` | over the player's background |
| `player.background` | `{ "type": "shader", "shader": ... }` makes the shader the background, over its `color` |
| `player.artwork.shader` | over the cover |
| an element | `{ "type": "shader", "x", "y", "width", "height", "corner", "image", "shader": ... }`; fills the page when it has no size, and draws over `image` when there is one |

## Two kinds

- A shader with `uniform shader content;` **changes what is under it**. It needs Android 13.
- One without it **makes its own picture**, drawn on top (return alpha below 1 to let things through; colours are
  premultiplied). It also runs on Android 7 to 12, translated to GLSL ES.

## Uniforms

Declare the ones you want; the rest cost nothing.

| Uniform | Value |
|---|---|
| `float2 resolution` | size of what the shader draws, in pixels |
| `float time` | seconds, while music plays (over the whole app: always). Needs `animated` |
| `float beat`, `bass`, `mid`, `treble` | `0`–`1` with the music. Need `beat` |
| `float progress` | `0`–`1` through the song |
| `float playing` | `1` while music plays |
| `float2 touch` | the finger, in the shader's own pixels; `-1, -1` without one |
| `layout(color) uniform half4 accent` | the player's accent colour. `float3` and `float4` work too |

`beat`, the bands, `progress` and `playing` belong to the Now Playing page and stay `0` elsewhere.

```glsl
uniform float2 resolution;
uniform float time, bass;
layout(color) uniform half4 accent;

half4 main(float2 p) {
    float2 uv = p / resolution - 0.5;
    float ring = smoothstep(0.02, 0.0, abs(length(uv) - 0.3 - bass * 0.1 * sin(time)));
    return half4(accent.rgb * ring, ring);
}
```

## Before Android 13

- `main` must be `half4 main(float2 p)` (or `float4`, `vec4`, `half2`, `vec2`).
- Vector and matrix types, `layout(color)`, `saturate`, `unpremul`, loops, functions and structs work.
  `content`, `#` lines, `gl_` names, `toLinearSrgb` and `fromLinearSrgb` don't.
- Whole numbers used as floats are fixed up where it is safe. Write `2.0` rather than `2` to be sure.
- At most four such shaders are drawn at once. One placed over a button takes its touches, so put it below.

## When one fails

A shader that is missing or doesn't compile draws nothing (or its `fallback`), and the reason is in the app's log under
`SkinShader`. Line numbers are those of your file. A shader that keeps frames too slow for a few seconds is turned off
until the app restarts.

## Moving covers

`player.artwork` and `player.background` take `media`:

| `media` | Plays |
|---|---|
| `canvas` | the song's animated cover, when it has one |
| `video` | the song's music video, silent and in step with the audio |
| `loop` | the skin's own `"loop": "img/disc.mp4"` (`mp4`, `gif` or animated `webp`) |

```json
"artwork": { "shape": "circle", "media": "canvas" },
"background": { "type": "artwork", "blur": 40, "media": "loop", "loop": "img/rain.mp4" }
```

The still cover or background shows until the first frame and whenever there is nothing to play. Playback stops with the
music and off screen. `canvas` and `video` follow the app's animated cover settings, mobile data included. Two covers
with the same media play it once: the background then shows a soft copy of the cover's video. `gif` and `webp` need
Android 9 to move. The skin size limits apply: 24 MB per file, 64 MB per skin.
