# Code in skins

A skin can bring a small compiled program (a `.dex` file) that draws into a `surface`
on a free-form player page and fills `{code.name}` tokens in its texts. Use it for things
the manifest cannot say: a game of life that follows the beat, a clock face, a spectrum
drawn your own way.

The code is off when a skin is imported. The user turns it on under the skin in
**Settings > Appearance > Skins**, after a warning. The yes is for that exact file
(its SHA-256): if the skin is updated with different code, it is off again until they
allow the new file. Deleting the skin forgets it. Needs Android 8.1 or newer.

## Manifest

```json
"code": { "file": "code/clock.dex", "class": "com.example.ClockSkin" },
"player": {
  "elements": [
    { "type": "surface", "x": 0.5, "y": 0.4, "width": 0.8, "text": "Analogue clock" },
    { "type": "text", "x": 0.5, "y": 0.75, "text": "{code.mood}" }
  ]
}
```

| Key | Values |
|---|---|
| `code.file` | a `.dex` in the zip, up to 8 MB. Native libraries, jars and apks are never unpacked |
| `code.class` | the class to start; it implements `SkinCode` and has a public constructor without arguments |
| `surface` | an element showing what the code draws. Without `height` it is square. Its `text` is what screen readers say. Use one per page |
| `{code.name}` | a text the code set with `setText`; empty while the code is off |

## What the code can do

Exactly what `com.lastwave.skin.api` offers (`SkinCode`, `SkinHost`, `SkinEvent`,
`SkinFrame`) plus Android's own classes:

- `onStart(host)` once, then `onEvent` for `SONG` (title, artist, album, duration),
  `PLAY`, `PAUSE`, `BEAT` (0 to 1), `TOUCH` (down, move, up, cancel at 0 to 1 across the
  surface) and `SETTING` (the skin's settings, by id).
- `onDraw(canvas, frame)` with a cleared canvas of at most 720 pixels a side. Frames are
  asked for about 30 times a second while music plays and the player is open; while
  paused, one frame after each event.
- `host.setText(name, value)`: names of up to 24 `a-z 0-9 _`, values up to 200 characters,
  32 names. The page picks them up about four times a second.
- `host.runAction("next")`: one of `play`, `next`, `previous`, `shuffle`, `repeat`, `like`,
  `lyrics`, `queue`, `collapse`, and only right after the user tapped the surface.

All calls arrive on one thread, one after another. The first frame may take up to 10
seconds to come back (loading); after that every frame must be back within 3 seconds.

## What it cannot do

It runs in its own isolated process: a throwaway Android user without the app's files,
databases, accounts or settings, without network and without any permission. It never
gets a binder of the app's, so it cannot call LastWave; it answers only by writing pixels
and texts into memory the app made, which the app copies and checks before use. The
surface's touches never stop the player's own swipes.

A crash, a hang, a missing frame or a thrown exception ends the process; the surface goes
empty and the app carries on. It is tried again the next time the player opens. After
three such failures in a row the code stays off until the user turns it on again.

The process is started only while a `surface` is on screen and is killed when it leaves.

## Example

`ClockSkin.java`:

```java
package com.example;

import android.graphics.Canvas;
import android.graphics.Paint;
import com.lastwave.skin.api.SkinCode;
import com.lastwave.skin.api.SkinEvent;
import com.lastwave.skin.api.SkinFrame;
import com.lastwave.skin.api.SkinHost;

public final class ClockSkin implements SkinCode {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private SkinHost host;
    private long durationMs = 1;

    @Override public void onStart(SkinHost host) {
        this.host = host;
        paint.setStrokeWidth(host.width() / 40f);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void onEvent(SkinEvent event) {
        if (event.type == SkinEvent.SONG) {
            durationMs = Math.max(1, event.durationMs);
            host.setText("mood", event.artist.isEmpty() ? "" : "with " + event.artist);
        } else if (event.type == SkinEvent.TOUCH && event.tap) {
            host.runAction(event.x < 0.5f ? "previous" : "next");
        }
    }

    @Override public void onDraw(Canvas canvas, SkinFrame frame) {
        float cx = canvas.getWidth() / 2f, cy = canvas.getHeight() / 2f;
        float r = Math.min(cx, cy) * (0.8f + 0.1f * frame.beat);
        double angle = 2 * Math.PI * frame.positionMs / durationMs - Math.PI / 2;
        paint.setColor(0xFFFFFFFF);
        canvas.drawLine(cx, cy, cx + (float) Math.cos(angle) * r, cy + (float) Math.sin(angle) * r, paint);
    }
}
```

## Building the dex

You need a JDK and the Android SDK (`platforms/android-34/android.jar` and `build-tools/<version>/d8`).
Copy the four files from LastWave's `app/src/main/java/com/lastwave/skin/api/` next to
your source so `javac` can see them, but leave them out of the dex: LastWave supplies its own.

```sh
SDK=$ANDROID_HOME
javac --release 8 -cp "$SDK/platforms/android-34/android.jar" -d classes \
  com/lastwave/skin/api/*.java com/example/ClockSkin.java
"$SDK/build-tools/34.0.0/d8" --release --min-api 27 \
  --lib "$SDK/platforms/android-34/android.jar" --classpath classes \
  --output out classes/com/example/*.class
mkdir -p code && mv out/classes.dex code/clock.dex
```

Zip `skin.json` and `code/clock.dex` together and import the zip. If the surface stays
empty after you allowed the code, `adb logcat -s SkinCode` shows why it stopped.

## For whoever reviews this feature

The isolated process is the boundary, not the class loader (reflection gets around a
loader) and not the allowlist of API classes. Treat a skin's code as untrusted native
code inside an isolated process. That process can still talk to Android's system
services the way any isolated app process can, and a kernel, driver, graphics or system
service exploit would get out of it. It can also burn processor time and battery while
its surface is on screen.
