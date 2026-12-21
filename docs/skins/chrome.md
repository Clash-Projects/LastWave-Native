# Skins: the app around the player

These keys sit at the top level of `skin.json`, next to `theme` and `player`. Each is optional, and
`"enabled": false` inside one switches it off. Numbers are clamped to the ranges below.

```json
"navBar": {
  "tabs": ["feed", "playlists"],
  "icons": { "feed": "icons/home.png" }, "activeIcons": { "feed": "icons/home-on.png" },
  "labels": "selected", "indicator": "glow", "height": 60, "margin": 20, "corner": 30,
  "colors": ["#101020", "#202040"], "ink": "#8888AA", "active": "#39FF14"
},
"sheet": { "surface": "#101014", "ink": "#EEEEEE", "corner": 20, "dim": 0.6, "handleColor": "#39FF14" },
"menu": { "surface": "#18181C", "corner": 8, "borderWidth": 1, "borderColor": "#39FF14" },
"dialog": { "surface": "#18181C", "corner": 12 },
"appBackground": { "type": "artwork", "blur": 80, "screens": ["feed", "playlists", "search"] },
"topBar": "compact"
```

## `navBar`: the tab bar

| Key | Values |
|---|---|
| `tabs` | the order of `feed`, `stats`, `playlists`; leave one out to hide it. `feed` always stays, because Settings opens from it |
| `icons`, `activeIcons` | pictures by tab, drawn in their own colours; `activeIcons` show while the tab is open. Tabs without one use LastWave's icons |
| `labels` | `always`, `selected`, `never` (screen readers still get the name) |
| `height`, `iconSize` | `48`–`88` dp, `16`–`48` dp (smaller when a label needs the room) |
| `margin` | `0`–`64` dp at the sides; `0` runs the bar edge to edge |
| `corner` | `0`–`44` dp |
| `background`, `colors`, `angle` | a fill, or a gradient of up to 8 colours over it |
| `glass` | `true` puts the bar on liquid glass when the user has it on (Android 12+); use a translucent `background` or none |
| `borderWidth`, `borderColor` | `0`–`8` dp |
| `ink`, `active` | icon and label colour, and the open tab's; left out, they follow the fill |
| `indicator`, `indicatorColor` | `pill`, `dot`, `line`, `glow`, `none` |

Sliding along the bar, shrinking on scroll and hiding the bar in Settings work as on LastWave's own bar.
It replaces both the floating and the full-width bar.

## `sheet`, `menu`, `dialog`

| Key | Values |
|---|---|
| `surface`, `ink`, `accent` | fill, text, and buttons inside it. A `surface` without `ink` gets black or white text |
| `corner` | `0`–`48` dp |
| `borderWidth`, `borderColor` | `0`–`8` dp |
| `dim` | `0`–`1`, how dark the app gets behind it (`sheet` only) |
| `handle`, `handleColor` | `false` hides the drag handle (`sheet` only) |

They reach every standard sheet, dropdown menu and alert dialog. The full-screen and custom dialogs keep the
theme's colours: lyrics sharing and style, signal path, synced video, the update prompt, the picture viewer,
the AutoEQ editor and the Automix bubble.

## `appBackground`: behind the screens

| Key | Values |
|---|---|
| `type` | `color`, `gradient`, `image` or `artwork` (the playing song's cover) |
| `color`, `colors`, `angle`, `image` | as in the player's `background` |
| `blur` | `0`–`100`, default `60` for `artwork`; pictures need Android 12 to blur |
| `dim` | `0`–`1`: how much of the theme's own background colour is laid over it |
| `screens` | only these: `feed`, `stats`, `playlists`, `search`, `settings`, `downloads`, `storage`, `discover`, `genres`, `listening_stats`, `new_releases`, `podcasts`, `podcast_show`, `feed_playlist` and others by route |

Text has to stay readable, so LastWave raises `dim` as far as the theme's `background` and `ink` need
(about half for a picture, often nothing for a plain colour). Cards and bars keep their fills.
Album, artist and playlist pages, the player, and the Skins pages never take it.

## `topBar`

`compact` makes page titles smaller and drops their second line. `hidden` also removes the bar and title of
pushed pages and keeps their buttons; the main tabs go compact instead. Pages with Android's standard top bar
(Skins, Storage, modules, companion) do not change.

## More on `navBar`

```json
"navBar": {
  "shader": { "file": "fx/scan.agsl", "animated": true },
  "animations": {
    "press":  { "seconds": 0.25, "keyframes": [ { "scale": 1 }, { "scale": 0.85 }, { "scale": 1 } ] },
    "select": { "seconds": 0.4, "easing": "back-out", "keyframes": [ { "y": 6 }, { "y": 0 } ] },
    "idle":   { "seconds": 2, "repeat": "pingpong", "keyframes": [ { "rotate": -4 }, { "rotate": 4 } ] }
  },
  "standalone": { "page": "search", "icon": "icons/search.png" },
  "mergeMini": true,
  "glass": { "shader": "fx/frost.agsl", "blur": 20, "margin": 8, "tint": "#40000000",
             "uniforms": { "amount": 0.5 }, "bindings": { "amount": "frost" } }
}
```

| Key | Values |
|---|---|
| `shader` | a [shader](shaders.md) drawn over the fill and under the tabs. One that makes its own picture also runs on Android 7 to 12 |
| `animations` | `press` plays on a tap, `select` when a tab opens, `idle` loops while a tab is open (give it `"repeat": "loop"` or `"pingpong"`). The keys of [`player.animations`](motion.md), on the `time` clock only. `idle` runs only while the app is on screen |
| `standalone` | `search`, `discover` or `settings`, or `{ "page", "icon" }`: a round button of the bar's look beside it that opens that page |
| `mergeMini` | `true`: while the bar is collapsed and a song is loaded, the mini player takes the whole row and gets a button that brings the tabs back, instead of sitting beside a pill |
| `glass` | `true` for LastWave's glass, or an object for the skin's own (below) |

### Skin glass

`navBar.glass` and `miniPlayer.glass` take an object. The screen behind is blurred, then run through the skin's
shader, which reads the blurred picture as `uniform shader content;`.

| Key | Values |
|---|---|
| `shader` | a shader that reads `content`; one that does not is ignored here (use `navBar.shader`) |
| `blur` | `0`–`64` dp, default `16` |
| `margin` | `0`–`32` dp of the screen past the edges that is read too, so the blur does not fade there |
| `tint` | a colour laid over the glass |
| `uniforms` | up to 16 numbers, added to the shader's own |
| `bindings` | uniform names to setting ids (`"frost"` or `"$frost"`); the setting's value goes into the uniform, so a slider moves the glass |

It needs Android 13 and the user's glass on, and uses the same picture of the screen as LastWave's glass.
Elsewhere the bar or mini player is filled with `tint`, else its `background`. A `background` with some
transparency is laid over the glass.

## Album and playlist pages

`theme.detailLayout`: `default`, `terminal` or `compact`.

- `terminal`: no cover behind the header, which sits in a plain frame; all text is monospace and each song is
  one line of text, `>` before the one playing.
- `compact`: no cover behind the header, which sits higher, and dense rows with a small cover.

Taps, long presses, swiping a song to the queue and every menu work as before.

## Dropdowns

`theme.dropdown`: `outlined` draws dropdown triggers (the sort button on Stats, the engine picker in audio
settings) as a line in the theme's `line` colour instead of a fill. `theme.chevron`: `{ "closed": "img/down.png",
"open": "img/up.png" }` replaces their arrow; without `open` the closed picture stays.

## Bubble menus

An element's `menu` on a free-form page can be an object, drawn as the skin's own bubble instead of a dropdown:

```json
"menu": { "items": ["like", "share", "toggle:eq"], "layout": "grid", "columns": 3,
          "dim": 0.5, "blur": 16, "fill": "#E0101018", "ink": "#FFFFFF", "corner": 24, "borderWidth": 1, "borderColor": "#39FF14" }
```

| Key | Values |
|---|---|
| `items` | the actions, as in a plain `menu` list |
| `layout` | `stack` (a list), `pill` (one row of icons), `card` (each its own card), `grid` (icons and names) |
| `columns` | `1`–`6`, for `grid`; default `3` |
| `dim`, `blur` | `0`–`1` (default `0.3`) and `0`–`64` dp over the screen behind; blur needs Android 12 |
| `fill`, `ink`, `corner`, `borderWidth`, `borderColor` | the bubble's look; `ink` follows `fill` when left out |

A tap beside the bubble or Back closes it.

## Shaders by rule

`theme.coverShaders` and `theme.screenShaders` are lists of up to 8 `{ "shader", "when" }`. The first whose
`when` holds is used; one without `when` always holds. When none does, `coverShader` or `screenShader` is used,
so a skin can keep those as the fallback.

```json
"screenShaders": [ { "shader": "fx/crt.agsl", "when": "$crt" }, { "shader": "fx/soft.agsl" } ]
```

On the skinned player's cover, `when` can name player states (`playing`, `liked`, ...) and settings. Everywhere
else only settings (`$id`) count, and a player state reads as off.
