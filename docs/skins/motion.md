# Motion

Keyframe animations for the elements of free-form player pages (`elements` or `pages`), and moving backgrounds.
An element's `animation` (`spin`, `pulse`, ...) works as before and can be combined with everything here.

```json
"player": {
  "animations": {
    "rise":  { "seconds": 0.6, "easing": "back-out", "keyframes": [ { "y": 60, "opacity": 0 }, { "y": 0, "opacity": 1 } ] },
    "pop":   { "seconds": 0.4, "keyframes": [ { "scale": 1 }, { "at": 0.3, "scale": 1.3 }, { "scale": 1 } ] },
    "thump": { "clock": "bass", "keyframes": [ { "scale": 1 }, { "scale": 1.15 } ] },
    "cross": { "clock": "progress", "easing": "linear", "keyframes": [ { "x": -140 }, { "x": 140 } ] }
  },
  "elements": [
    { "type": "artwork", "y": 0.35, "animate": "thump",
      "enter": { "animation": "rise", "eachSong": true },
      "on": { "like": "pop" },
      "states": [ { "when": "!playing", "scale": 0.85, "opacity": 0.6, "transition": "spring" } ] },
    { "type": "image", "image": "comet.png", "y": 0.8, "width": 0.1, "animate": "cross" }
  ]
}
```

## `player.animations`

Up to 32 animations by name:

| Key | Values |
|---|---|
| `keyframes` | up to 32 of `{ "at": 0-1, "easing", ...properties }`. Without `at` they are spread evenly. A property may be left out of some keyframes; two keyframes at the same `at` make a jump |
| `clock` | what moves it: `time` (default), `progress` (the song), `line` (the lyric line being sung), `beat`, `bass`, `mid`, `treble` |
| `seconds`, `delay` | `0.05`-`120` (default `1`), `0`-`60` |
| `repeat` | `once` (default, stays on the last keyframe), `loop`, `pingpong` |
| `easing` | used between keyframes that have none of their own; default `ease` |

With any clock but `time`, the value (0 to 1) is the position on the keyframes, so `seconds`, `delay` and `repeat` do nothing.
`line` needs synced lyrics and stays at 0 without them.

| Property | Range |
|---|---|
| `x`, `y` | `-2000`-`2000` dp from the element's place |
| `scale`, `scaleX`, `scaleY` | `0`-`5` |
| `rotate`, `rotateX`, `rotateY` | `-3600`-`3600` degrees |
| `opacity` | `0`-`1`, times the element's `alpha` |
| `blur` | `0`-`64` dp, Android 12 and newer |

Easings: `linear`, `ease`, `ease-in`, `ease-out`, `ease-in-out`, `back-in`, `back-out`, or `cubic-bezier(x1, y1, x2, y2)`.
A keyframe's easing shapes the way from it to the next one.

When several animations move one element, moves, turns and blurs add up; scales and opacities multiply.

## On an element

| Key | Values |
|---|---|
| `animate` | an animation's name, or up to 4. `time` runs while music plays and freezes on pause |
| `enter` | a name, or `{ "animation", "eachSong": true }`: played once when the element appears or the player opens, and with `eachSong` on every new song. It stays on its last keyframe, so end on the normal pose |
| `on` | names by event: `song`, `play`, `pause`, `like`, `unlike`, `open` (the player), `beat`, `line` (a new lyric line), `queue` (songs added or removed). Played once, then gone, so start and end on the normal pose |
| `states` | up to 8 of `{ "when", ...properties, "transition" }`: a pose held while `when` is true |

`enter` and `on` always run on time, one round (`pingpong` goes there and back), and also while paused.

`when` is a player state such as `playing`, `liked`, `shuffle` or `repeat`, or one of the skin's settings as `$id`.
`!liked`, `$mode=night` and `$mode!=night` work too. `transition` is `{ "seconds": 0-10, "easing" }` (default `0.3`, `ease`),
`"spring"`, or `{ "stiffness": 20-5000, "damping": 0.1-1 }`; low damping bounces.

## Background

`background` takes `opacity` (`0`-`1`) and an `animation`: `drift`, `breathe` (fades in and out) or `zoom`,
or `{ "type", "seconds": 2-120, "amount": 0-1 }` (default `20`, `0.5`). It moves while music plays.

`layers` is up to 4 backgrounds drawn over each other instead of the background's own `type`.
Each has the keys of `background` and must name its `type`. The outer `color` lies under them and the outer `dim` over them.

```json
"background": {
  "color": "#000000", "dim": 0.2,
  "layers": [
    { "type": "artwork", "blur": 60, "animation": "drift" },
    { "type": "image", "image": "img/stars.png", "opacity": 0.5, "animation": { "type": "zoom", "seconds": 40 } }
  ]
}
```

## System animations off

With animations turned off in Android, loops, events and music clocks do nothing, `once` and `enter` animations are
at their last keyframe at once, and states switch without a transition. `progress` and `line` still follow the song.

## Round two

- `enter` also takes a ready animation by name, with no keyframes to write: `fade`, `rise`, `drop`, `zoom`, `slidestart`,
  `slideend`. An animation of your own with the same name wins.
- An element's `animation` also takes `shake`, `drift` and `zoom`, with `seconds` and `amount` as the others.
- `clock: "word"` follows the syllable being sung, 0 to 1, with word-timed lyrics; it stays at 0 without them and between words.
- `origin` (see [blocks](blocks.md)) sets the point keyframe `rotate` and `scale` turn and grow about.
