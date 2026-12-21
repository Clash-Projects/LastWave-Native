# Looks and layered skins

## `looks`: the app's own look settings

A skin can set LastWave's own look settings while it is on. The user's values come back when it goes off.

```json
"looks": { "playerStyle": "orbit", "pureBlack": true, "lyricsStyle": "flow", "accent": "#C9FB00" }
```

| Key | Values | The setting |
|---|---|---|
| `themeMode` | `system`, `light`, `dark` | light or dark |
| `accent` | a colour, `#RGB` or `#RRGGBB` (alpha is dropped) | accent colour; also switches colour mode to manual |
| `colorMode` | `manual`, `dynamic`, `monochrome` | colour mode (dynamic is the wallpaper's colour); wins over `accent`'s manual |
| `nowPlayingColors` | `true`, `false` | app colours follow the song's cover |
| `pureBlack` | `true`, `false` | pure black dark theme |
| `glass` | `true`, `false` | liquid glass |
| `floatingNavBar`, `collapsingNavBar` | `true`, `false` | navigation bar style |
| `appFont`, `boldFont` | `true`, `false` | the app's font, bold text |
| `menuBlur` | `true`, `false` | blur behind menus |
| `classicTrackMenu` | `true`, `false` | the classic track menu |
| `playerStyle` | `classic`, `orbit`, `mosaic`, `focus`, `gallery` | Now Playing buttons |
| `playerBackground` | `fluid`, `static_blur`, `monet_dynamic`, `solid`, `monet_colors` | Now Playing background |
| `playerColors` | `artwork`, `wallpaper`, `custom` | where Now Playing takes its colours |
| `playerColor` | a colour | the custom Now Playing colour; also picks `custom` |
| `playerGlass` | `true`, `false` | glass Now Playing controls |
| `backgroundBeat` | `true`, `false` | the fluid background moves with the beat |
| `seekbar` | `default`, `wavy`, `waveform` | seek bar |
| `lyricsStyle` | `wave` (or `default`), `old`, `flow`, `halo` | lyrics style |
| `lyricsSize` | `0.7` to `1.5` | lyrics text size |
| `lyricsCentered`, `lyricsMovingBackground` | `true`, `false` | centred lyrics, moving lyrics background |
| `playerMiniLyrics` | `true`, `false` | a lyric line on the Now Playing page |
| `miniPlayer` | `bar`, `button` | mini player as a bar or a button |
| `miniTimeline` | `true`, `false` | progress on the mini player |
| `canvasBlur`, `canvasFullBleed`, `videoFullBleed` | `true`, `false` | Canvas blur, full-screen Canvas and music video |

Only settings about how the app looks are offered; nothing about accounts, network, downloads, playback,
audio or privacy. Names are not case sensitive. An unknown name, a value of the wrong type or a word the
setting doesn't have is ignored; `lyricsSize` is clamped. The app has no cover-rounding, blur-quality or
home-style setting, so a skin can't set those here (skins draw covers and pages themselves instead).

The Skins page says under the skins which settings they set right now.

### Giving the setting back

Before a skin changes a setting, the user's own value is saved where a restart can't lose it. When no
skin that is on sets it any more, that value is put back, unless the user changed the setting by hand
after the skin set it: then the user's choice stays, also while the skin is still on.

The saved value is written before the change it guards, and each step can be repeated, so the app
dying at any point is finished correctly at the next start. Switching from one skin's value to
another's keeps the user's first value.

## Layered skins

Under **Layered skins** on the Skins page the user can put more skins on beneath the one picked above,
and order them with the arrows. Together they make one skin: for each part, the first skin in the order
(the picked one, then the list) that has it wins.

- Each top-level part on its own: `player`, `miniPlayer`, `navBar`, `sheet`, `menu`, `dialog`,
  `appBackground`, `topBar`, `pages`, `startup`, and any other.
- Inside `theme` and `looks` each field on its own: `colors` (all of it), `corners`, `font`, `lyrics`,
  `queue`, `sounds`, `screenShader`, ... A part that says `"enabled": false` still counts as set.
- Name, `settings`, `options` and `code` come only from the picked skin.
- Each skin's options and settings are applied to its own parts first, and every skin's settings stay
  on the page under it. A `$id` condition reads the first skin's value when two skins share an id.
- Pictures, fonts, shaders and sounds still come from the skin that gave the part.
- A skin that can't be read is left out; turning the picked skin off turns the layers off too. The
  crash guard turns all of them off.

One skin on behaves exactly as before.
