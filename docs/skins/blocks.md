# Blocks and containers

A free-form page (`player.pages` or `player.elements`) can nest elements and use the blocks below.
Every old page reads and looks as before.

```json
{ "type": "column", "x": 0.5, "y": 0.8, "width": 0.9, "gap": 12, "padding": 16, "corner": 24, "glass": true,
  "children": [
    { "type": "text", "text": "{title}", "textSize": 22, "bold": true },
    { "type": "progress", "style": "knob", "seek": true },
    { "type": "row", "arrange": "between", "children": [
      { "type": "time", "text": "{time}" }, { "type": "spacer" }, { "type": "time", "text": "-{left}" }
    ] },
    { "type": "row", "arrange": "evenly", "children": [
      { "type": "button", "action": "shuffle", "when": "!repeatone" },
      { "type": "button", "action": "previous", "when": "hasprevious" },
      { "type": "button", "action": "play", "size": 72 },
      { "type": "button", "action": "next" },
      { "type": "button", "action": "menu" }
    ] },
    { "type": "volume", "when": "!landscape" }
  ] }
```

## Containers

| Type | Lays its `children` out |
|---|---|
| `row` | side by side |
| `column` | top to bottom |
| `stack`, `box` | on top of each other, later ones in front |
| `scroll` | top to bottom, and scrolls; `"direction": "row"` scrolls sideways |

A child's `x` and `y` are not used. `width` and `height` are still shares of the whole page.
`weight` shares out the room a `row` or `column` has left; a `spacer` (only allowed inside a container) takes weight 1.

| Key | Values |
|---|---|
| `gap` | space between children, 0 to 200 dp |
| `padding` | space inside the edge, 0 to 200 dp |
| `arrange` | along the flow: `start`, `center`, `end`, `between`, `around`, `evenly`. In a `stack` or `box` it places children across |
| `align` | across the flow: `start`, `center`, `end`. In a `stack` or `box` it places children down |
| `color`, `gradient`, `angle` | a fill; `gradient` is up to 8 colours, `angle` in degrees with 0 running top to bottom |
| `borderWidth`, `borderColor` | an outline, 0 to 16 dp |
| `corner` | rounds the fill, outline and glass; a rounded container also clips its children |
| `glass` | `true` frosts what lies behind, using the app's glass; where that is off it falls back to a soft tint |

At most 6 levels deep, 64 children in a list and 200 elements on one page; the rest is left out.
A `box` without children, gradient, glass or outline is the plain box it always was.

## Blocks

| Type | What it is |
|---|---|
| `button` | runs `action`. Draws `image` (`activeImage` while on), else the skin's control icon, else LastWave's icon. `size` 24 to 160 dp, at least 48 dp to touch |
| `progress` | the song's progress with a `style`: `line`, `knob`, `dots`, `segments`, `ring`, `fill`. `seek: true` lets a finger move it. `thickness` 1 to 48 dp, `steps` 2 to 100 for dots and segments, `track` colours the empty part. Without a `style`, `progress` is the old seek bar |
| `volume` | the app's volume slider; with a `style` it draws like `progress` and can always be dragged |
| `time` | text that shows `{time}` unless `text` says otherwise |
| `vector` | SVG path data in `path` (up to 8000 characters) drawn in `viewBox` (default `"0 0 24 24"`), filled or with `stroke` dp. Put spaces between arc flags. A path that cannot be read draws nothing |
| `shape` | a ready `vector`: `"shape"` is `circle`, `square`, `triangle`, `diamond`, `pentagon`, `hexagon`, `star` or `heart` |

`color` paints a block; it otherwise follows the skin's `foreground`, or `accent` while its action is on.
Any element with an `action` can be tapped and is read out by its action's name.

## Showing only when

`when` on any element is one condition or a list that must all hold, as in [settings](settings.md):
`"playing"`, `"!liked"`, `["hasnext", "$mode=night"]`.

| Name | True when |
|---|---|
| `playing`, `paused`, `buffering` | the player is so |
| `liked` | the song is liked |
| `shuffle`, `repeat`, `repeatone` | shuffle is on, repeat is on, repeat is on one song |
| `lyrics` | the song has lyrics |
| `landscape` | the screen lies sideways |
| `hasnext`, `hasprevious` | there is a song to skip to or back to |
| `lossless` | the stream is lossless |
| `muted`, `sleeptimer`, `casting` | volume is off, a sleep timer runs, it plays on another device |
| `$id` | the skin setting `id`, as in settings |

On the page an element fades in and out with the skin's transition. Inside a `row` or `column` it comes and goes at once.

## Actions

`action` names ignore case, `_` and `-`: `add_to_playlist` and `addToPlaylist` are the same.

| Action | Does |
|---|---|
| `play`, `next`, `previous`, `shuffle`, `repeat`, `like`, `lyrics`, `queue`, `collapse` | as before |
| `back_10`, `forward_10`, `back_30`, `forward_30`, `restart` | moves in the song |
| `volume_up`, `volume_down`, `mute` | the app's volume; `mute` brings the old level back |
| `sleep_timer`, `speed`, `equalizer`, `auto_eq`, `output` | the app's sleep timer, speed and pitch, equaliser, AutoEQ and device picker |
| `menu`, `share`, `add_to_playlist`, `download`, `radio`, `artist`, `album`, `details`, `video`, `jam` | the same as in the song's menu |
| `lyrics_style`, `lyrics_size`, `lyrics_offset`, `lyrics_source` | the lyrics settings |
| `rotate` | turns the screen until the player closes |
| `close` | stops and clears the queue |
| `home`, `stats`, `library`, `search`, `settings`, `downloads`, `discover` | closes the player and opens that screen |

## More text

Besides the tokens a text already knew:

| Token | Shows |
|---|---|
| `{nexttitle}`, `{nextartist}` | the next song; empty when there is none |
| `{previoustitle}`, `{previousartist}` | the song before in the queue; empty under shuffle |
| `{queueleft}` | songs after this one |
| `{bitrate}`, `{samplerate}`, `{bitdepth}` | kbps, kHz and bits, when known |
| `{percent}` | how far the song is, 0 to 100 |
| `{date}` | today, as the phone writes dates |
| `{volume}`, `{speed}`, `{sleep}` | volume 0 to 100, speed, and the sleep timer's time left |
