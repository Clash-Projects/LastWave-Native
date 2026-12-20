# LastWave skins

A skin restyles the whole app and, if it wants, replaces the Now Playing page.
It is a `.zip` with a `skin.json` at its root (or inside one top folder) plus any
pictures, fonts and shaders it names. Import it from **Settings → Appearance → Skins**.

You can also make one in the app: the brush on the Skins page starts a new skin, and the
pencil edits any installed one. Changes show at once, and the editor's export button saves the zip.
The editor covers the common settings; shaders, sounds, options, menus and groups are written by hand.

A `preview` picture next to `name` is shown in the Skins list.

Everything is optional except `name`. Anything a skin leaves out keeps LastWave's look.
Numbers are clamped to the ranges below and unknown keys are ignored.

```json
{
  "format": 1,
  "id": "neon-tty",
  "name": "Neon TTY",
  "author": "you",
  "version": "1.0",

  "theme": {
    "colors": {
      "accent": "#39FF14",
      "dark":  { "background": "#000000", "surface": "#050805", "ink": "#C8FFC8" },
      "light": { "background": "#F4FFF4", "ink": "#0B1F0B" }
    },
    "corners": "square",
    "outline": 1,
    "cornerScale": 1,
    "font": "fonts/mono.ttf",
    "glass": false,
    "motion": "flicker",
    "press": "flicker",
    "screenShader": { "file": "shaders/scanlines.agsl", "animated": false }
  },

  "player": {
    "layout": ["topbar", "spacer", "artwork", "spacer", "info", "seekbar", "controls", "actions"],
    "background": { "type": "gradient", "colors": ["#001100", "#000000"], "angle": 0 },
    "foreground": "#C8FFC8",
    "accent": "#39FF14",
    "artwork": { "shape": "circle", "size": 0.8, "spin": true, "spinSeconds": 8, "frame": "img/vinyl.png" },
    "info": { "align": "center", "titleSize": 26, "artistSize": 16, "font": "fonts/mono.ttf", "uppercase": true },
    "seekbar": "wavy",
    "controls": { "size": 80, "icons": { "play": "icons/play.png", "pause": "icons/pause.png" } },
    "overlay": "img/crt-frame.png",
    "backgroundShader": { "file": "shaders/noise.agsl", "animated": true, "uniforms": { "amount": 0.3 } }
  }
}
```

## `theme`: the whole app

| Key | Values |
|---|---|
| `colors` | Shared keys apply to both modes; `dark` / `light` override them. Roles: `background`, `surface`, `container`, `ink` (text and icons), `muted` (secondary text), `accent`, `onAccent`, `line`, `error`. Colours are `#RGB`, `#RRGGBB` or `#AARRGGBB`. |
| `corners` | `default`, `square` or `round`: every rounded corner in the app, pills and circles included (`square` flattens them) |
| `cornerScale` | `0`–`2`, multiplies every corner radius |
| `outline` | `0`–`4` dp: cards lose their fill and get a line this wide in the `line` colour |
| `font` | a `.ttf` / `.otf` in the zip, used for all text |
| `glass` | `false` turns liquid glass off while the skin is on |
| `coverTint` | `false` drops the colour washes taken from cover art (feed playlist cards, the Search top result) |
| `motion` | how screens come and go: `default`, `fade`, `cut`, `flicker` or `glitch` (stepped, with sync jitter) |
| `motionFps` | `4`–`30`, the frame rate of `flicker` and `glitch` |
| `press` | `flicker`: a tap flashes and flickers out instead of rippling (plain clickable rows; Material buttons keep their ripple) |
| `screenShader` | an AGSL pass over the whole app (Android 13+) |
| `lyrics` | `"terminal"` or `{ "style": "terminal", "header", "prompt", "timestamps", "cursor", "transport" }`: the lyrics page as plain text, the sung line at the prompt; tap a line to jump to it |
| `sounds` | sound files by moment: `tap` (the skin's own player, lyrics and queue buttons), `screen` (moving to another screen), `open` and `close` (the player). Up to 1 MB each |
| `soundVolume` | `0`–`1`, default `0.5` |
| `queue` | `"tree"` or `{ "style": "tree", "header" }`: the queue as a folder tree of played, playing and next; tap a folder to fold it, a song to play it, `[rm]` to remove it (no drag to reorder) |

## `player`: the Now Playing page

Leave `player` out to keep LastWave's player with the skin's colours. With it, the
skin lays out Now Playing itself; the lyrics and queue pages follow `theme` and open
from the top bar (or by swiping up). Swiping down closes the player.

| Key | Values |
|---|---|
| `enabled` | `false` keeps LastWave's player without deleting this part (also in `miniPlayer`) |
| `free` | `false` uses `layout` even when there are `elements` or `pages` |
| `layout` | the order of `topbar`, `artwork`, `info`, `seekbar`, `controls`, `actions`, `visualizer`, `spacer` (spacers share the free height) |
| `elements` | a free-form page instead of `layout`, see below |
| `pages` | up to 5 such lists, swiped sideways |
| `background.type` | `artwork` (blurred cover), `color`, `gradient`, `image`; plus `color`, `colors` (up to 8), `angle` (degrees, 0 = top to bottom), `image`, `blur` (0–100), `dim` (0–1) |
| `foreground` / `accent` | text and icon colour / seekbar and active-toggle colour |
| `artwork` | `shape` (`rounded`, `square`, `circle`), `corner` (0–64), `size` (0.3–1 of the width), `spin`, `spinSeconds` (2–120), `borderWidth` (0–16), `borderColor`, `shadow` (0–48), `frame` (picture drawn over the cover), `beat` (0–1, how much it swells with the music), `shader` |
| `info` | `align` (`center`, `start`), `titleSize` (12–48), `artistSize` (10–32), `font`, `uppercase` |
| `seekbar` | `default`, `wavy`, `waveform` |
| `controls` | `size` (48–120), `icons` by role: `play`, `pause`, `next`, `previous`, `shuffle`, `repeat`, `like`, `liked`, `lyrics`, `queue`, `collapse`. Roles without a picture use LastWave's icons. |
| `visualizer` | `style` (`bars`, `mirror`, `line`, `ring`), `height` (16–320 dp), `color`, `thickness` (0.05–1) |
| `overlay` | a picture over the whole page that never takes touches |
| `backgroundShader` | an AGSL pass over the background |

### Free-form pages

`elements` is a list of up to 64 things drawn in order, later ones on top:

```json
"elements": [
  { "type": "artwork", "x": 0.5, "y": 0.35, "width": 0.7 },
  { "type": "text", "x": 0.5, "y": 0.66, "width": 0.9, "text": "{title}", "textSize": 30, "bold": true },
  { "type": "text", "x": 0.5, "y": 0.71, "text": "{artist} / {time} of {duration}", "color": "#88C8FFC8" },
  { "type": "image", "x": 0.5, "y": 0.85, "width": 0.2, "image": "play.png", "activeImage": "pause.png", "action": "play" }
]
```

| Key | Values |
|---|---|
| `type` | `artwork`, `info`, `seekbar`, `controls`, `actions`, `topbar`, `visualizer` (the parts above), `text`, `image`, `box` |
| `x`, `y` | where its centre sits, `0`–`1` across and down the page |
| `width`, `height` | a fraction of the page; leave out to fit the content |
| `rotation`, `alpha` | degrees, `0`–`1` |
| `text` | up to 200 characters with tokens: `{title}`, `{artist}`, `{album}`, `{source}`, `{time}`, `{duration}`, `{left}`, `{index}`, `{count}`, `{codec}`, `{clock}` |
| `textSize`, `bold`, `align`, `font`, `color` | `textSize` is `6`–`160`; `align` is `center` or `start`; `color` is also a box's fill |
| `corner` | `0`–`200`, rounds an `image` or `box` |
| `image`, `activeImage` | pictures; `activeImage` shows while the action is on (playing, shuffling, repeating, liked) |
| `action` | makes it a button: `play`, `next`, `previous`, `shuffle`, `repeat`, `like`, `lyrics`, `queue`, `collapse`, or `toggle:<group>` to show and hide a group |
| `group`, `hidden` | puts the element in a named group; `hidden` ones wait for a `toggle:`. Use it for panels |
| `menu` | a list of up to 12 actions; tapping the element opens them in a bubble |
| `animation` | `spin`, `pulse`, `float`, `sway`, `blink` or `beat` (swells with the music), or `{ "type", "seconds": 0.2–120, "amount": 0–1 }`; runs while music plays |

## `miniPlayer`: the bar above the navigation

Leave it out to keep LastWave's bar. Swipes, docking and the opening animation stay the same.

| Key | Values |
|---|---|
| `background`, `image` | a colour, a picture over it |
| `foreground` | text and icon colour |
| `height`, `corner` | `52`–`80` dp, `0`–`40` dp |
| `borderWidth`, `borderColor` | `0`–`8` dp |
| `artworkShape` | `rounded`, `square`, `circle` |
| `previous`, `progress`, `uppercase` | a previous button, the progress line, capitals |

Its buttons use the pictures in `player.controls.icons`.

## `options`: switches for the user

Up to 16 switches shown under the skin in **Settings > Appearance > Skins** while it is on.
`on` and `off` hold any part of `skin.json`; the one that applies is merged over the rest,
and a `null` removes a key. Lists are replaced whole. `default` is `true` unless you say otherwise.

```json
"options": [
  { "id": "crt", "name": "CRT screen", "off": { "theme": { "screenShader": null } } },
  { "id": "big", "name": "Big titles", "default": false, "on": { "player": { "info": { "titleSize": 40 } } } }
]
```

## Shaders

Shaders are AGSL and run on Android 13 and newer; on older phones they are skipped.
Name them as a path or as `{ "file", "animated", "uniforms" }`. The content under the
shader is `content`. LastWave also sets `resolution` and, when `animated` is true, `time` in seconds.
With `"beat": true` a player shader also gets `beat`, 0 to 1 with the music.
Leave `animated` off unless the shader moves: an animated shader redraws every frame.

```glsl
uniform shader content;
uniform float2 resolution;

half4 main(float2 p) {
    half4 c = content.eval(p);
    float line = 0.85 + 0.15 * step(1.0, mod(p.y, 3.0));
    return half4(c.rgb * line, c.a);
}
```

## Limits

- Only `json`, `png`, `jpg`, `jpeg`, `webp`, `gif`, `ttf`, `otf`, `agsl`, `ogg`, `wav` and `mp3` files are kept.
- At most 300 files, 24 MB per file and 64 MB per skin. Shaders can be at most 64 KB.
- Paths stay inside the skin: `..`, absolute paths and hidden files are ignored.
- A font or shader that fails to load is skipped, and the rest of the skin still applies.
