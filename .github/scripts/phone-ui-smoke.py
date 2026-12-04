#!/usr/bin/env python3
"""Guest UI smoke on an already booted Android emulator; no third-party Python deps."""
import argparse
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import time
import wave
import xml.etree.ElementTree as ET


PROFILES = [
    ("small-phone-light", 1080, 1920, 480, "no"),
    ("small-phone-dark", 1080, 1920, 480, "yes"),
    ("phone-landscape", 1920, 1080, 480, "yes"),
    ("tablet-light", 1600, 2560, 240, "no"),
    ("tablet-dark", 1600, 2560, 240, "yes"),
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, help="APK to install; omit to test an installed build")
    parser.add_argument("--package", default=os.environ.get("APP_PACKAGE", "com.lastwave.app"))
    parser.add_argument("--out", type=Path, default=Path("phone-ui-smoke"))
    parser.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL"))
    parser.add_argument("--profile", choices=[item[0] for item in PROFILES],
                        help="Run one geometry/theme profile; omit to run all five")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    adb = ["adb"] + (["-s", args.serial] if args.serial else [])
    report = {"package": args.package, "requested_profile": args.profile or "all", "screenshots": [], "checks": [], "status": "running"}
    profile = "startup"
    width, height = 1080, 1920
    launcher_component = None

    def command(*parts, check=True, binary=False, timeout=40):
        result = subprocess.run(adb + list(parts), capture_output=True, timeout=timeout)
        if check and result.returncode:
            raise RuntimeError(f"adb {' '.join(parts)}: {result.stderr.decode(errors='replace')}")
        return result.stdout if binary else result.stdout.decode(errors="replace")

    def shell(*parts, **kwargs):
        return command("shell", *parts, **kwargs)

    def hierarchy():
        for _ in range(3):
            result = shell("uiautomator", "dump", "--compressed", "/sdcard/lastwave-smoke.xml", check=False, timeout=25)
            if "dumped" in result.lower():
                raw = shell("cat", "/sdcard/lastwave-smoke.xml")
                try:
                    return raw, ET.fromstring(raw)
                except ET.ParseError:
                    pass
            time.sleep(0.5)
        raise RuntimeError("Unable to dump UI hierarchy after three attempts")

    def find(root, label=None, klass=None):
        for node in root.iter("node"):
            if label is not None and label.casefold() not in {
                node.get("text", "").casefold(), node.get("content-desc", "").casefold()
            }:
                continue
            if klass is not None and node.get("class") != klass:
                continue
            rect = [int(value) for value in re.findall(r"-?\d+", node.get("bounds", ""))]
            if (len(rect) != 4 or rect[2] <= max(0, rect[0]) or rect[3] <= max(0, rect[1]) or
                    rect[0] >= width or rect[1] >= height):
                continue
            if node.get("enabled", "true") == "true":
                return node
        return None

    def bounds(node):
        values = [int(value) for value in re.findall(r"-?\d+", node.get("bounds", ""))]
        if len(values) != 4:
            raise RuntimeError("UI node has no usable bounds")
        return values

    def tap(node):
        x1, y1, x2, y2 = bounds(node)
        shell("input", "tap", str((max(0, x1) + min(width, x2)) // 2),
              str((max(0, y1) + min(height, y2)) // 2))
        time.sleep(0.65)

    def wait_for(label=None, klass=None, seconds=12):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            _, root = hierarchy()
            node = find(root, label, klass)
            if node is not None:
                return node
            time.sleep(0.5)
        raise RuntimeError(f"UI element did not appear: {label or klass}")

    def scroll_to(label, attempts=12, required=True):
        for _ in range(attempts):
            _, root = hierarchy()
            node = find(root, label)
            if node is not None:
                return node
            shell("input", "swipe", str(width // 2), str(int(height * 0.80)),
                  str(width // 2), str(int(height * 0.30)), "350")
            time.sleep(0.4)
        if required:
            raise RuntimeError(f"Could not find UI element after scrolling: {label}")
        return None

    def healthy():
        if not shell("pidof", args.package, check=False).strip():
            raise RuntimeError("LastWave process exited")
        logs = command("logcat", "-d", "-v", "brief")
        (args.out / "logcat.txt").write_text(logs)
        escaped = re.escape(args.package)
        patterns = [rf"ANR in {escaped}(?:\s|$)", rf"am_anr.*{escaped}",
                    rf"Process: {escaped}(?:,|\s|$)", rf">>> {escaped}(?::[^ ]+)? <<<"]
        if any(re.search(pattern, logs) for pattern in patterns):
            raise RuntimeError("Crash or ANR for LastWave found in logcat.txt")

    def capture(name):
        healthy()
        raw, root = hierarchy()
        nodes = list(root.iter("node"))
        app_nodes = [node for node in nodes if node.get("package") == args.package]
        if len(app_nodes) < 3:
            raise RuntimeError(f"{name}: LastWave content is not visible")
        stem = args.out / f"{profile}-{name}"
        stem.with_suffix(".xml").write_text(raw)
        png = command("exec-out", "screencap", "-p", binary=True)
        if not png.startswith(b"\x89PNG\r\n\x1a\n") or len(png) < 2000:
            raise RuntimeError(f"{name}: empty or invalid screenshot")
        actual_width, actual_height = struct.unpack(">II", png[16:24])
        if (actual_width > actual_height) != (width > height):
            raise RuntimeError(f"{name}: screenshot orientation does not match requested profile")
        stem.with_suffix(".png").write_bytes(png)
        report["screenshots"].append({"name": stem.name, "width": actual_width, "height": actual_height})
        print(f"Captured {stem.name} ({actual_width}x{actual_height})", flush=True)
        return root

    def dismiss_prompts():
        for _ in range(8):
            _, root = hierarchy()
            for label in ("Continue as Guest", "OK, thanks", "Close", "Not now", "Allow"):
                node = find(root, label)
                if node is not None:
                    tap(node)
                    break
            else:
                return

    def launch():
        nonlocal launcher_component
        shell("am", "force-stop", args.package)
        resolved = shell("cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN",
                         "-c", "android.intent.category.LAUNCHER", args.package).strip().splitlines()
        component = next((line.strip() for line in reversed(resolved) if "/" in line), None)
        if component is None:
            raise RuntimeError("No launcher alias resolves to MainShellActivity for installed package")
        launcher_component = component
        shell("am", "start", "-W", "-n", launcher_component)
        time.sleep(2)
        dismiss_prompts()
        wait_for("Search", seconds=20)
        healthy()

    def open_account_menu():
        _, root = hierarchy()
        search = find(root, "Search")
        if search is None:
            raise RuntimeError("Home search action is missing")
        sx1, sy1, sx2, sy2 = bounds(search)
        candidates = []
        for node in root.iter("node"):
            if node.get("clickable") != "true":
                continue
            x1, y1, x2, y2 = bounds(node)
            if x1 >= sx2 and y1 <= (sy1 + sy2) // 2 <= y2:
                candidates.append(node)
        if not candidates:
            raise RuntimeError("Home account button is missing beside Search")
        tap(min(candidates, key=lambda node: bounds(node)[2] - bounds(node)[0]))
        wait_for("Quick Actions")

    def open_settings():
        open_account_menu()
        tap(wait_for("Settings"))
        wait_for("Search settings")

    def back():
        shell("input", "keyevent", "KEYCODE_BACK")
        time.sleep(0.7)

    def inspect_statistics():
        tap(wait_for("Stats"))
        wait_for("Statistics")
        main_stats = capture("statistics")
        report["checks"].append({
            "profile": profile,
            "statistics_guest_pill": any(node.get("text") == "On this device" for node in main_stats.iter("node")),
        })
        open_account_menu()
        tap(scroll_to("Listening stats", attempts=3))
        wait_for("Your listening, in focus")
        capture("listening-stats")
        tap(wait_for("Choose statistics provider"))
        wait_for("Local (this device)")
        capture("listening-providers")
        tap(wait_for("Local (this device)"))
        empty_state = scroll_to("Your next listen starts the story", attempts=5, required=False)
        capture("listening-empty" if empty_state is not None else "listening-history")
        report["checks"].append({"profile": profile, "listening_provider": "Local (this device)",
                                 "listening_empty_state": empty_state is not None})
        back()
        wait_for("Statistics")

    def inspect_local_audio_controls():
        # Exercise the production Open With resolver and widget navigation using real local PCM.
        shell("am", "start", "-W", "-n", launcher_component, "-a", "android.intent.action.VIEW",
              "-d", "file:///sdcard/Music/lastwave-ui-smoke.wav", "-t", "audio/wav",
              "--grant-read-uri-permission")
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            session = shell("dumpsys", "media_session")
            (args.out / f"{profile}-media-session.txt").write_text(session)
            if (args.package in session and "lastwave-ui-smoke" in session and
                    re.search(r"state=(?:PLAYING\()?3\b", session)):
                break
            time.sleep(0.5)
        else:
            raise RuntimeError("The local WAV fixture did not reach PLAYING; see media-session.txt")
        shell("am", "start", "-W", "-n", launcher_component,
              "-a", "com.lastwave.app.action.OPEN_NOW_PLAYING")
        wait_for("Minimize player")
        capture("now-playing")
        tap(scroll_to("Audio controls", attempts=5))
        wait_for("In-App Volume")
        capture("audio-controls")
        tap(scroll_to("Equalizer"))
        wait_for("Shape your sound")
        capture("equalizer")
        scroll_to("Sub Bass")
        capture("equalizer-bass-presets")
        # The Auto EQ tab can be above the viewport after inspecting the bass presets.
        for _ in range(3):
            _, root = hierarchy()
            if find(root, "Auto EQ") is not None:
                break
            shell("input", "swipe", str(width // 2), str(int(height * 0.35)),
                  str(width // 2), str(int(height * 0.80)), "350")
            time.sleep(0.4)
        tap(wait_for("Auto EQ"))
        wait_for("AutoEQ")
        capture("auto-eq")
        shell("input", "keyevent", "KEYCODE_MEDIA_PAUSE")
        healthy()
        report["checks"].append({"profile": profile, "local_audio_playback": "passed", "eq_navigation": "passed"})

    def assert_bold_font_removed():
        for _ in range(12):
            _, root = hierarchy()
            if any("use bold font" in node.get("text", "").casefold() for node in root.iter("node")):
                raise RuntimeError("Removed Use Bold Font option is still present in Appearance")
            if find(root, "Navigation & menus") is not None:
                report["checks"].append({"profile": profile, "bold_font_option_removed": True})
                return
            shell("input", "swipe", str(width // 2), str(int(height * 0.80)),
                  str(width // 2), str(int(height * 0.35)), "350")
            time.sleep(0.4)
        raise RuntimeError("Could not inspect Appearance through the end of its typography options")

    def inspect_player_designs():
        # Each design is selected through its production setting while a real
        # local stream plays. No network video or external account is required.
        launch()
        open_settings()
        tap(scroll_to("Appearance & Visuals"))
        tap(scroll_to("Now Playing"))
        tap(scroll_to("Now Playing Background"))
        background = "Solid Surface" if dark == "no" else "Fluid Artwork"
        tap(wait_for(background))
        report["checks"].append({"profile": profile, "player_background": background})
        selector = "Now Playing Design (Experimental)"
        scroll_to(selector)
        capture("player-design-settings")
        for design in ("Classic", "Orbit", "Mosaic", "Focus", "Gallery"):
            tap(scroll_to(selector))
            wait_for("Now Playing Design")
            capture("player-design-selector-" + design.lower())
            tap(scroll_to(design, attempts=4))
            wait_for(selector)
            _, selected = hierarchy()
            if not any(design + " •" in node.get("text", "")
                       for node in selected.iter("node")):
                raise RuntimeError(f"Now Playing Design setting did not update to {design}")
            shell("am", "start", "-W", "-n", launcher_component, "-a", "android.intent.action.VIEW",
                  "-d", "file:///sdcard/Music/lastwave-ui-smoke.wav", "-t", "audio/wav",
                  "--grant-read-uri-permission")
            shell("am", "start", "-W", "-n", launcher_component,
                  "-a", "com.lastwave.app.action.OPEN_NOW_PLAYING")
            wait_for("Minimize player")
            capture("player-" + design.lower())
            scroll_to("Next", attempts=5)
            controls = capture("player-" + design.lower() + "-controls")
            if find(controls, "Previous") is None:
                raise RuntimeError(f"{design} player lost its previous-track control")
            # Exercise the player action instead of just proving its icon renders.
            tap(scroll_to("Audio controls", attempts=5))
            wait_for("In-App Volume")
            capture("player-" + design.lower() + "-audio")
            back()
            tap(wait_for("Minimize player"))
            wait_for(selector)
            report["checks"].append({"profile": profile, "player_design": design,
                                     "transport_visible": True, "audio_sheet": "passed"})
        # Restore Classic for subsequent profiles when running all geometries.
        tap(scroll_to(selector))
        tap(scroll_to("Classic", attempts=4))
        wait_for(selector)
        shell("input", "keyevent", "KEYCODE_MEDIA_PAUSE")
        healthy()

    try:
        command("wait-for-device", timeout=120)
        if args.apk:
            command("install", "-r", "-g", str(args.apk), timeout=180)
        command("logcat", "-c")
        for setting in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
            shell("settings", "put", "global", setting, "0")
        shell("settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
        shell("settings", "put", "system", "accelerometer_rotation", "0")
        shell("settings", "put", "system", "user_rotation", "0")
        fixture = args.out / "lastwave-ui-smoke.wav"
        with wave.open(str(fixture), "wb") as audio:
            audio.setparams((1, 2, 8000, 0, "NONE", "not compressed"))
            audio.writeframes(b"\0\0" * (8000 * 180))
        shell("mkdir", "-p", "/sdcard/Music")
        command("push", str(fixture), "/sdcard/Music/lastwave-ui-smoke.wav")
        profiles = [item for item in PROFILES if args.profile is None or item[0] == args.profile]
        for profile, width, height, density, dark in profiles:
            shell("wm", "size", f"{width}x{height}")
            shell("wm", "density", str(density))
            shell("cmd", "uimode", "night", dark)
            time.sleep(1)
            launch()
            capture("home")
            inspect_statistics()
            open_settings()
            capture("settings")
            tap(scroll_to("Audio & Playback"))
            capture("audio")
            scroll_to("Output & Loudness")
            scroll_to("Bit-Perfect Mode (Direct Passthrough)", attempts=3)
            capture("audio-output")
            back()
            tap(scroll_to("Appearance & Visuals"))
            capture("appearance")
            assert_bold_font_removed()
            appearance = capture("appearance-menus")
            if find(appearance, "Song menu blur") is not None:
                raise RuntimeError("Removed Song menu blur row is still present")
            back()
            tap(scroll_to("Discord Rich Presence"))
            discord = capture("discord")
            if not any(node.get("checkable") == "true" for node in discord.iter("node")):
                raise RuntimeError("Discord detail screen does not expose its toggle")
            back()
            back()
            tap(wait_for("Search"))
            wait_for("Search by voice")
            capture("search")
            tap(wait_for(klass="android.widget.EditText"))
            time.sleep(1)
            focused = capture("search-focused")
            if find(focused, "Search by voice") is not None:
                raise RuntimeError("Search actions remain visible while field is focused")
            back()
            wait_for("Search by voice")
            capture("search-restored")
            back()
            inspect_local_audio_controls()
            inspect_player_designs()
            report["checks"].append({"profile": profile, "guest_navigation": "passed", "search_focus": "passed"})
        healthy()
        report["status"] = "passed"
    except Exception as exc:
        report["status"] = "failed"
        report["error"] = str(exc)
        try:
            (args.out / "failure.png").write_bytes(command("exec-out", "screencap", "-p", binary=True))
            raw, _ = hierarchy()
            (args.out / "failure.xml").write_text(raw)
        except Exception:
            pass
        raise
    finally:
        (args.out / "summary.json").write_text(json.dumps(report, indent=2))
        try:
            (args.out / "logcat.txt").write_text(command("logcat", "-d", "-v", "threadtime"))
            shell("wm", "size", "reset", check=False)
            shell("wm", "density", "reset", check=False)
            shell("cmd", "uimode", "night", "auto", check=False)
        except Exception:
            pass


if __name__ == "__main__":
    main()
