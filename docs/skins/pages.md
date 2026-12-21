# Skin pages

`pages` in `skin.json` lists app pages the skin draws itself, as blocks in a scrolling list. A page can stand
in for one of LastWave's, or be a page of its own that a block opens. Everything a page lists comes from what
the app already has: your library, liked songs, downloads, plays, the queue, the Home feed and the open album,
artist or playlist.

```json
"pages": [
  { "id": "home", "replace": "home", "title": "Today", "background": { "type": "artwork", "blur": 40, "dim": 0.4 },
    "blocks": [
      { "type": "search" },
      { "type": "nowplaying" },
      { "type": "tabs", "setting": "look" },
      { "type": "songs", "text": "Quick picks", "source": "feed", "limit": 8, "when": "$look=list" },
      { "type": "albums", "text": "Albums", "source": "feed", "layout": "row" },
      { "type": "card", "background": "#203040", "go": "page:about", "blocks": [
        { "type": "heading", "text": "About this skin" }
      ] }
    ] },
  { "id": "about", "title": "About", "blocks": [ { "type": "text", "text": "Made for night drives." } ] }
]
```

## Pages

| Key | Values |
|---|---|
| `id` | letters, digits, `-` and `_` |
| `title` | shown in the header, 48 characters; empty takes the open album's, artist's or playlist's name |
| `replace` | `home`, `library`, `album`, `artist`, `playlist`, `search`; leave it out for a page of its own |
| `when` | with `replace`: the page stands in only while this holds, like a block's `when` (`$night`, `$look=list`). A `when` that cannot be read drops the page. Several pages may replace the same one; the first whose `when` holds wins |
| `edge` | `true` draws the page edge to edge: when the first block is a `picture`, `artist`, `blur`, `shader` or `cover` it runs full width under the status bar (and under the header, if shown); any other first block keeps clear of the status bar |
| `inSettings` | `true` lists a page of its own as a row under **From your skin** on the first page of Settings |
| `header` | `false` hides the header bar |
| `background` | like the player's `background` (`color`, `gradient`, `image`, `artwork`) |
| `blocks` | up to 60 |

At most 12 pages are read. Settings, sign-in and the Skins page can never be replaced, so a skin can always be
switched off. A page that stands in for another always has a small round button in the bottom corner that
shows LastWave's own page, and back again. When nothing on a page has anything to show (every block is hidden,
or only spaces and dividers are left), or an album, artist or playlist could not be loaded, LastWave's page
shows instead. A playlist page does not stand in for the Local songs hub.

## Blocks

Every block can have `when`, which shows it only while a setting fits: `$extra`, `!$extra`, `$look=list`,
`$look!=list` (see [settings](settings.md)). A `when` that cannot be read hides the block.

| Type | What it is | Keys |
|---|---|---|
| `heading`, `text` | words; on an album, artist or playlist page `{title}`, `{subtitle}` and `{details}` are filled in | `text` (400), `size`, `bold`, `align` (`start`, `center`), `color` |
| `picture` | a picture from the zip | `image`, `height`, `corner`, `text` (read aloud), `go` |
| `button` | a button | `text`, `go`, `background`, `color`, `corner`, `align` |
| `divider`, `space` | a line, or room | `height`, `color` |
| `card` | blocks on a surface | `blocks`, `background`, `color`, `image`, `corner`, `padding`, `gap`, `go` |
| `row`, `column` | blocks side by side or stacked | `blocks`, `gap`; a child's `weight` is its share of a row, `0` fits its content |
| `tabs` | a chip for each choice of a `choice` setting; picking one is the same as picking it in the skin's settings | `setting`: the setting's id, without `$` |
| `search` | on the Search page the search field, with a chip for each kind of result the page lists; elsewhere a bar that opens Search | `text` (hint), `background`, `color`, `corner` |
| `nowplaying` | the playing song with play/pause and next; tap opens the player. Hidden while nothing plays | `background`, `color`, `corner` |
| `library` (`links`) | rows that open parts of the app | `links`: route names below; default liked, downloads, local, stats |
| `stats` | plays, hours, songs and artists from your listening history | |
| `songs`, `albums`, `artists`, `playlists` | a list | `source`, `layout` (`list`, `grid`, `row`), `columns` (2 to 6), `limit` (1 to 500), `covers`, `corner`, `text` (title), `height` (tile width in a `row`) |
| `cover`, `header`, `bio` | the open album's, artist's or playlist's cover; its title, subtitle, details with play and shuffle; the artist's bio | `height`, `corner`, `align`, `covers` |
| `feed` | Home's feed shelves as Home draws them: on a Home page the live ones (with those loaded further down Home since), elsewhere the copy Home last loaded. Shelves hidden in Home sections stay hidden | |
| `speeddial` | Home's quick access tiles; a tap does what it does on Home. Mixes made on the spot need Home's feed, so they only show on a Home page | |
| `explore` | Home's moods and genres mosaic, with its link to all of them | |
| `livesearch` | a search field with up to 8 songs it finds as you type; a tap plays the song with similar ones after it. With one on the page, `search` blocks there are a field too | `text` (hint), `corner`, `covers` |
| `artist` | a banner with the artist's picture, name and play: the open artist on an artist page, elsewhere the one you play most (tap opens them; play plays your most played songs of theirs) | `height` (240), `corner`, `color` |
| `settings.search` | a search over the app's settings; a result opens Settings at it | `text` (hint), `corner` |
| `settings.categories` | the sections of the first page of Settings, each opening Settings there | |
| `settings.item` | one of the app's look switches, flipped in place | `setting`: a `looks` name that is `true`/`false` (see [looks](looks.md)): `pureBlack`, `glass`, `menuBlur`, `lyricsCentered`...; `text` (label) |
| `lyrics` | the playing song's lyrics as the player loaded them, in the skin's lyrics look; they move only while the song plays | `height` (320), `color` |
| `shader` | a skin shader in a box, over a picture if given (see shaders) | `shader` (like an element's), `image`, `height` (200), `corner` |
| `blur` | a band of the open or playing cover, or `image`, blurred, with `text` over it | `image`, `blur` (0 to 100, 24), `height` (120), `text`, `color`, `align`, `corner` |
| `player` | the skin's own mini player (`miniPlayer`) as a preview; a tap opens the player. Without a `miniPlayer` it is the `nowplaying` card | |
| `styles` | chips for the skin's players and the picked one's sub-styles, the same as **Player style**; hidden when there is nothing to pick | |

`cover`, `header` and `bio` only work on album, artist and playlist pages. Cards, rows and columns nest four deep
and hold up to 12 blocks; a list inside one shows at most 12 items.

### Sources

| List | Sources (the first is the default) |
|---|---|
| `songs` | `this` on album, artist and playlist pages, `results` on Search; then `recent`, `liked`, `downloads`, `local`, `top`, `queue`, `feed` |
| `albums` | `this` and `singles` on artist pages, `this` on album pages (other versions), `results` on Search; then `top`, `feed` |
| `artists` | `this` on artist pages (similar artists), `results` on Search; then `top`, `feed` |
| `playlists` | `results` on Search; then `library`, `feed` |

`top` albums and artists come from your plays. `feed` is what Home shows; on pages other than Home it is the
copy Home last loaded. A source a list cannot have on that page drops the block. Tapping a song plays the list
from there (a queue song jumps to it, a search result starts a radio like Search does); a long press opens the
song menu.

Not offered as blocks: charts, and podcast episodes outside the feed's own shelves.

`settings.item` takes only the app's on/off looks: a switch can't set a colour or a choice half-way, and nothing
about accounts, playback or privacy is on that list. Flipping one counts as the user's own change, so it stays
when a skin that set the same look goes off.

### Where `go` can lead

Only these work, so a skin can never reach another screen or a web address:
`search`, `discover`, `genres`, `moods`, `stats`, `downloads`, `podcasts`, `releases`, `liked`, `local`,
`settings`, `skins`, `player`, `back`, `page:<id>` (a page of the skin's own, not one that replaces another),
and on album, artist and playlist pages `play` and `shuffle`. Anything else drops the block.

## Startup

```json
"startup": { "image": "intro.png", "lines": ["booting...", "ready"], "seconds": 2, "background": "#000", "color": "#0f0", "font": "fonts/mono.ttf", "size": 16 }
```

A short intro on a cold start, over the app while it loads underneath: it never holds anything up. The lines
are typed out, then it fades. `seconds` is 0.5 to 3 (1.5 by default) for the whole intro; a tap skips it. Up
to 12 lines of 80 characters. It shows once per start of the app, only when the skin that is on when the launch
animation ends asks for it, and needs an `image`, `lines` or a `shader`.

```json
"startup": { "shader": { "file": "fx/boot.agsl", "animated": true }, "shaderSeconds": 1, "lines": ["login: _"],
             "cursor": true, "letterMs": 40, "seconds": 3 }
```

| Key | Values |
|---|---|
| `shader` | a [shader](shaders.md) that fills the screen before the image and lines |
| `shaderSeconds` | `0`–`2`, default `0.8`; it always leaves the lines a moment before the fade |
| `cursor` | `true` blinks a block after the typed text |
| `letterMs` | `5`–`200` ms per letter; without it the typing takes most of what is left |

All of it still fits in `seconds`, at most 3, and a tap still skips it.

## Lock screen

There is no `lockScreen`. LastWave has no lock-screen or always-on player of its own to style; the lock screen
shows the system's media controls from the playback notification. A separate player shown over the lock screen
would have to start an activity while the app plays in the background, which Android 10 and later block, and
full-screen intents are kept for calls and alarms on Android 14. Letting the main app show over the lock screen
instead would put the whole app, settings and all, in reach without unlocking. So it is left out.
