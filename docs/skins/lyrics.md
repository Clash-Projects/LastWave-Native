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

`translated` and `romanized` send each song's lyrics to the translation service as soon as they
load, the same request the translate button makes.

## Lyrics in text elements

`{line}`, `{nextline}`, `{prevline}` and `{word}` (the word being sung) work in any text element.
They are empty when the song has no synced lyrics, and `{word}` when it has no word times.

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
