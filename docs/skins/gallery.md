# Skin gallery

**Settings → Appearance → Skins** lists three sections:

- **Installed**: the skins on this phone.
- **Samples**: skins that ship inside the app. **Get** installs one and turns it on. Once installed it is an
  ordinary skin: edit it, export it or delete it like any other. Deleting it brings back its **Get** button.
- **Online**: skins shared through this repository. Nothing is downloaded until you tap **Browse online skins**.

## Online skins

The list is [`docs/skins/index.json`](index.json) on the `main` branch, read from
`raw.githubusercontent.com`. The app asks for it only when you open the online section or tap refresh,
and sends no account, device or user details with it.

Every download:

- uses HTTPS and only these hosts, redirects included: `github.com`, `raw.githubusercontent.com`,
  `objects.githubusercontent.com`, `release-assets.githubusercontent.com`;
- is at most 32 MB, and must have exactly the listed size and SHA-256, or it is thrown away;
- then goes through the same checks as a zip you import yourself, and must hold the skin with the listed `id`.

The downloaded file is deleted afterwards.

### Updates

Refresh in the online section compares each online skin you installed with the list. When the list has a newer
`version` (dotted numbers, `1.10` is newer than `1.9`), its row shows **Update**. Updates never happen on their own.
An update keeps your options and settings. If you changed the skin in the editor, the app asks first, because
the update replaces those changes. A skin you imported yourself is never offered an update, even when it has the
same `id` as one in the list.

## Sharing your skin

1. Give `skin.json` a unique `id` (lower-case letters, digits, `.`, `-`, `_`) and a `version`, and add a
   `preview` picture (a 9:16 screenshot works well). Only use pictures, fonts and sounds you made or may share.
2. Put the zip somewhere on GitHub that won't change: a release asset of your own repository is best.
3. Work out its size in bytes and its SHA-256:

   ```sh
   wc -c < my-skin.zip
   sha256sum my-skin.zip        # macOS: shasum -a 256 my-skin.zip
   ```

4. Fork this repository, add an entry to `docs/skins/index.json` and open a pull request:

   ```json
   [
     {
       "id": "my-skin",
       "name": "My Skin",
       "author": "your GitHub name",
       "version": "1.0",
       "description": "One line about how it looks",
       "preview": "https://raw.githubusercontent.com/you/my-skin/main/preview.png",
       "download": "https://github.com/you/my-skin/releases/download/v1.0/my-skin.zip",
       "sha256": "64 hex characters",
       "size": 123456,
       "format": 1
     }
   ]
   ```

| Key | Values |
|---|---|
| `id` | the skin's `id` in `skin.json`, exactly |
| `name`, `author`, `description` | up to 48, 48 and 160 characters |
| `version` | dotted numbers; raise it with every update |
| `preview`, `download` | HTTPS links on the hosts above |
| `sha256`, `size` | of the zip at `download`, which must never change after the entry is merged |
| `format` | the skin format it needs, `1` today; newer formats show "Needs a newer LastWave" |

To update a skin, upload the new zip under a new link and change `version`, `download`, `sha256` and `size`
in your entry. Entries with a missing or bad value are skipped by the app; `OnlineSkinsTest` checks that every
entry in the list is read, so a broken one fails CI.

Reviewers check that the skin installs, looks like its preview, and uses no one else's art, fonts or names.

## Bundled samples

Samples live as plain folders in `app/src/main/assets/skins/<id>/`, named by their `id`. `SampleSkinsTest`
checks that each one parses, keeps all its elements and ships every file it names.
