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
