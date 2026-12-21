# Skins: several players, sheets, menu rows and the mini bar

## `players`: more than one player

A skin can offer several Now Playing pages. Each entry of `players` is a whole player spec (the same keys as
`player`) plus an `id` and a `name`. A lone `player` still works; next to `players` it is the first one, with
the id `main`.

```json
"player": { "name": "Classic", "layout": ["artwork", "info", "seekbar", "controls"] },
"players": [
  { "id": "disc", "name": "Turntable", "artwork": { "shape": "circle", "spin": true },
    "variants": [
      { "id": "dark", "name": "Dark", "patch": { "foreground": "#FFFFFF" } },
      { "id": "big", "name": "Big type", "patch": { "info": { "titleSize": 36 } }, "values": { "glow": true } }
    ] }
]
```

| Key | Values |
|---|---|
| `id` | letters, digits, `.`, `-`, `_`; players without one are skipped, and repeats after the first too |
| `name` | up to 48 characters, shown in the picker; the id when left out |
| `enabled` | `false` leaves the player out |
| `variants` | up to 12 sub-styles, each with an `id`, a `name`, a `patch` merged over the player (JSON Merge Patch: objects merge, `null` removes, anything else replaces) and `values`: setting ids and the values they hold while the sub-style is picked |

Up to 8 players. The user picks the player and its sub-style in **Player style**, under the skin on the Skins page
and in the skinned player's song menu. The pick is kept by id, so it survives an update of the skin; an id the
skin no longer has falls back to the first player or the first sub-style. Each player remembers its own sub-style.

## `sheets`: panels the skin draws

```json
"sheets": [
  { "id": "about", "title": "About this song", "look": "own", "height": 0.5, "corner": 24, "dim": 0.6,
    "background": { "type": "artwork", "blur": 60, "dim": 0.4 },
    "elements": [ { "type": "text", "text": "{title}", "y": 0.2, "textSize": 24 } ] }
]
```

| Key | Values |
|---|---|
| `id` | needed; up to 12 sheets |
| `title` | what a screen reader says for the button that opens it |
| `look` | `app` (default) takes the app's sheet, with the skin's `sheet` look from `chrome.md`; `own` draws only the sheet's own `background` |
| `height` | `0.2`–`1` of the screen, and the elements are placed by `x` and `y` like on a free-form page; `fit` (or left out) stacks them top to bottom at their own size |
| `corner` | `0`–`48` dp at the top corners |
| `dim` | `0`–`1`, how dark the app behind it gets |
| `handle` | the drag handle; on for `app`, off for `own` |
| `background` | a background as in the player's `background` |
| `elements` | any player block: containers, text tokens, buttons, conditions, motion |

A button, box or menu entry opens a sheet with `"action": "sheet:<id>"`. `"action": "page:<id>"` closes the player
and opens one of the skin's own pages (see `pages.md`).

## `player.menu`: rows in the song menu

```json
"player": {
  "menu": [
    { "title": "About this song", "icon": "icons/info.png", "action": "sheet:about", "when": "playing" },
    { "action": "radio" }
  ]
}
```

Up to 8 rows, put above the app's own rows in the song menu the player's `menu` button opens. `action` is any
button action, `sheet:<id>` or `page:<id>`. `title` may be left out only for a button action, which then uses its
own name; `icon` is a picture in the skin, else the action's own icon. `when` hides the row unless it holds.

## `miniPlayer.blocks`: the mini bar from blocks

```json
"miniPlayer": {
  "height": 72, "margin": 8, "progress": false,
  "blocks": [
    { "type": "row", "width": 1, "height": 1, "padding": 8, "gap": 12, "children": [
      { "type": "artwork", "width": 0.16 },
      { "type": "text", "text": "{title} · {artist}", "weight": 1, "align": "start" },
      { "type": "button", "action": "play" }
    ] }
  ]
}
```

`blocks` are placed over the bar like a free-form page's elements, with `x`, `y`, `width` and `height` as shares of
the bar. Tapping the bar still opens the player and its swipes still skip and close; a block with an action takes
its own tap. `lyrics` and `queue` open the player. Without `blocks` the bar keeps its styled face.
`margin` is `0`–`48` dp at each side (14 when left out) and applies with or without blocks; `height` stays
`52`–`80` dp.
