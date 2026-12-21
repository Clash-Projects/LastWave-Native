# Lyrics and queue in skins

`theme.lyrics` and `theme.queue` pick the style of those two pages. `terminal` and `tree` are
ready-made; `custom` is laid out by your values. The same values style a `lyrics` or `queue`
element on a free-form player page.

```json
"theme": {
  "lyrics": {
    "style": "custom", "textSize": 30, "align": "center", "anchor": 0.4, "lines": 5,
    "current": { "color": "#FFFFFF", "scale": 1.15 },
    "next": { "opacity": 0.4, "blur": 2 },
    "past": { "opacity": 0.2, "blur": 4 },
    "transition": 500, "bounce": 0.3
  },
  "queue": { "style": "custom", "coverSize": 56, "coverCorner": 28, "numbers": true }
},
"player": {
  "elements": [
    { "type": "lyrics", "x": 0.5, "y": 0.4, "width": 0.9, "height": 0.4, "lyrics": { "textSize": 24, "lines": 3 } },
    { "type": "queue", "x": 0.5, "y": 0.8, "height": 0.25, "queue": { "limit": 4, "reorder": false, "remove": false } },
    { "type": "text", "x": 0.5, "y": 0.95, "text": "{line}" }
  ]
}
```

An element without its own `lyrics` or `queue` object uses the look of the `custom` page, or the
defaults. Without a `height` it takes 0.4 of the page. Neither can be part of a `layout` list.

## Custom lyrics

| Key | Values |
|---|---|
| `textSize`, `weight`, `font` | `8`–`96`, `100`–`900`, a font in the zip |
| `align` | `start`, `center`, `end` |
| `gap` | `0`–`96` dp between lines |
| `anchor` | `0`–`1`, how far down the sung line rests |
| `lines` | `0`–`40` lines shown at once, `0` for all that fit. Scrolling by hand shows every line |
| `past`, `current`, `next` | `{ "color", "scale": 0.3–2, "opacity": 0–1, "blur": 0–40 }`. Blur needs Android 12. The colour of `current` is the sung colour |
| `unsung` | colour of the words of the current line still to come |
| `words` | `false` lights whole lines, even when the lyrics have word times |
| `transition` | `0`–`3000` ms from one line to the next |
| `bounce` | `0`–`1`; above 0 the transition is a spring that swings past its end this much |
| `seek` | `false` stops a tapped line from seeking |
| `subLine` | `none`, `translated` or `romanized`: a second line from the app's own translation. The lyrics page also has buttons for both, and for sharing |
| `subLineSize`, `subLineColor` | `8`–`64`, a colour |
| `fade` | `0`–`0.45` of the height fading out at each end |

Lyrics without times are a plain list in the `current` look.

### Moving words

`word` gives each word of the sung line its own animation. It needs lyrics with word times; lyrics
timed by line keep the line look.

```json
"word": {
  "animation": { "easing": "linear", "keyframes": [
    { "scale": 1, "y": 0, "color": "#9AA0A6" },
    { "at": 0.4, "scale": 1.2, "y": -6, "rotate": -3 },
    { "scale": 1, "y": 0, "color": "#FFFFFF" }
  ] },
  "past": { "opacity": 0.8 },
  "upcoming": { "y": 4, "opacity": 0.6 }
}
```

| Key | Values |
|---|---|
| `animation` | keyframes as in the motion animations (see [motion.md](motion.md)), with `at` and `easing`, plus a `color` per keyframe. `seconds`, `clock` and `repeat` are ignored: a word's keyframes run from `0` when it starts to `1` when it ends |
| `past`, `upcoming` | a still pose for the words of the sung line already sung and still to come: `x`, `y`, `scale`, `scaleX`, `scaleY`, `rotate`, `opacity`, `color`. Without one, sung words hold the last keyframe and the others the first |

`x` and `y` are in dp, `rotate` in degrees, around the word's centre. `blur`, `rotateX` and
`rotateY` are not drawn per word. A word without a colour of its own is lit by the usual sweep in the
`current` and `unsung` colours. When the line ends, its words ease back into the `past` line look.

### Shaders

| Key | Values |
|---|---|
| `textShader` | an AGSL shader (same form as other shaders, see [shaders.md](shaders.md)) that paints the sung words, Android 13 and newer. Older Android uses the sung colour |
| `shader` | a shader over the whole lyrics; add `"behind": true` to draw it behind them. Below Android 13 shaders that don't read `content` run through the older-Android translation |

Besides the usual uniforms (`resolution`, `time`, `beat`, `progress`, `accent`, ...), a text shader
may declare `uniform float word;` (how far the word being sung is, 0 to 1; for lyrics timed by line,
how far the line is) and `layout(color) uniform half4 sung;` and `unsung;` (the lyrics' colours).
The sung words are drawn in the shader's colour over the lyrics, so its alpha shows the plain colour
through.

`translated` and `romanized` send each song's lyrics to the translation service as soon as they
load, the same request the translate button makes.

## Lyrics in text elements

`{line}`, `{nextline}`, `{prevline}` and `{word}` (the word being sung) work in any text element.
They are empty when the song has no synced lyrics, and `{word}` when it has no word times.
`{translation}` is the sung line in the app's translation language; using it sends the song's
lyrics to the translation service, as the translate button does.

The condition `singing` holds while a lyric line is being sung, and not in the gaps between lines,
before the first or after the last. A line whose lyrics give no end lasts until the next one.

## Custom queue

| Key | Values |
|---|---|
| `title` | heading of the queue page, up to 40 characters |
| `covers`, `coverSize`, `coverCorner` | `true`/`false`, `24`–`120` dp, `0`–`60` dp |
| `numbers`, `times` | `true`/`false` |
| `textSize`, `weight`, `font`, `uppercase` | `8`–`40`, `100`–`900`, a font in the zip, `true`/`false` |
| `color`, `muted`, `current` | titles; artists, numbers and times; the playing title |
| `currentBackground`, `corner` | fill behind the playing song, `0`–`48` dp |
| `gap` | `0`–`48` dp between songs |
| `limit` | `0`–`500` songs from the playing one on; `0` is the whole queue |
| `tap`, `reorder`, `remove` | `false` takes away playing a tapped song, the drag handle or the remove button |

## Terminal lyrics and tree queue

`terminal` also takes `"tools": false` to hide the translate, romanize and share row.
`tree` also takes `"reorder": false` to hide the `[=]` handle; songs are dragged within their folder.
