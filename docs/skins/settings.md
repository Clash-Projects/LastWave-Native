# Skin settings

`settings` in `skin.json` lists what the user can set. It opens from **Settings → Appearance → Skins**,
under the skin that is on. The app follows every change, and Reset brings the defaults back.

```json
"settings": [
  { "id": "ink", "type": "color", "name": "Text colour", "default": "#C8FFC8", "group": "Colours" },
  { "id": "glow", "type": "slider", "name": "Glow", "min": 0, "max": 100, "step": 5, "default": 40, "unit": "%" },
  { "id": "motto", "type": "text", "name": "Motto", "default": "stay tuned" },
  { "id": "photo", "type": "picture", "name": "Background picture" },
  { "id": "crt", "type": "switch", "name": "CRT screen", "default": true },
  { "id": "mode", "type": "choice", "name": "Mode", "default": "day", "when": "$crt", "choices": [
    { "id": "day", "name": "Day" },
    { "id": "night", "name": "Night", "patch": { "theme": { "colors": { "background": "#000" } } } }
  ] }
]
```

| Key | Values |
|---|---|
| `id` | a letter, then letters, digits, `-` and `_`, up to 32. Case does not matter |
| `type` | `slider`, `color`, `choice`, `switch`, `text`, `picture` |
| `name`, `description`, `group` | what the user reads (48, 200 and 48 characters); settings of one `group` stand together |
| `default` | the value until the user picks one. A `picture` default is a file in the zip |
| `when` | shows the setting only while another one fits: `$crt`, `!$crt`, `$mode=night`, `$mode!=night`. A hidden setting keeps its value |
| `min`, `max`, `step`, `unit` | `slider` only; `0` to `1` without steps unless you say otherwise |
| `choices` | `choice` only, up to 24: a word, or `{ "id", "name", "patch" }` |

At most 40 settings are read. A text can be 200 characters long.

## Using a value

Write `"$id"` where the value should go, anywhere in `skin.json`. It becomes a number, `true`/`false` or text
as the setting's type asks, and the usual limits still apply. Inside a longer text write `{$id}`:

```json
"theme": {
  "colors": { "ink": "$ink" },
  "screenShader": { "file": "shaders/glow.agsl", "uniforms": { "amount": "$glow" } }
},
"player": {
  "background": { "type": "image", "image": "$photo" },
  "elements": [ { "type": "text", "text": "{$motto}: {$glow}%" } ]
}
```

- A `color` or `picture` nobody picked, with no `default`, leaves its key out, so LastWave's look shows.
- A `choice` gives its `id`, so ids can be colours, numbers, words of the format or file names: `"seekbar": "$bar"`.
- The `patch` of the picked choice is merged like an option's `on` and `off`: `null` removes a key, lists are
  replaced whole. It may use `"$id"` too. [Options](../skins.md#options-switches-for-the-user) are merged first.
- A `$id` that names no setting stays as written. Texts over 1000 characters are not filled in.

## Where values live

Values stay on the phone: they survive an update of the skin, go when it is deleted, and are not in an
exported zip. A value that no longer fits the setting goes back to the default.

Changing a bound value in the in-app editor replaces the `"$id"` in `skin.json`; undo puts it back.
