#!/usr/bin/env python3
"""Photographs LastWave on the car emulator's own media screens.

Android Auto and Android Automotive draw the media app themselves from the same
browse tree and media session, so this shows what a driver gets. The app must be
installed and seeded (CarScreenSeed) first.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = "car-screens"
SERVICE = "com.lastwave.app/com.lastwave.app.playback.MusicPlaybackService"
problems = []


def adb(*args, binary=False, timeout=60):
    run = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    return run.stdout if binary else run.stdout.decode(errors="replace")


def shell(command, timeout=60):
    return adb("shell", command, timeout=timeout)


def nodes():
    for _ in range(4):
        # A moving screen gives no dump; the last one must not pass for it.
        shell("rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml")
        text = shell("cat /data/local/tmp/ui.xml")
        start = text.find("<?xml")
        if start >= 0:
            try:
                return list(ET.fromstring(text[start:].strip()).iter("node"))
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def label(node):
    return (node.get("text") or node.get("content-desc") or "").strip()


def center(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    return (left + right) // 2, (top + bottom) // 2


def find(name, tries=1):
    for _ in range(tries):
        for node in nodes():
            if label(node).lower() == name.lower():
                return node
        time.sleep(1)
    return None


def tap(name, tries=3):
    node = find(name, tries)
    for _ in range(4):
        if node is not None:
            break
        scroll()
        node = find(name)
    if node is None:
        problems.append(f"not on screen: {name}")
        return False
    x, y = center(node)
    shell(f"input tap {x} {y}")
    time.sleep(3)
    return True


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as file:
        # Cars have several displays; screencap warns about that in front of the picture.
        picture = adb("exec-out", "screencap", "-p", binary=True)
        file.write(picture[max(picture.find(b"\x89PNG"), 0):])
    seen = [label(node) for node in nodes() if label(node)]
    with open(f"{OUT}/labels.txt", "a", encoding="utf-8") as file:
        file.write(f"== {name}\n" + "\n".join(seen) + "\n\n")
    print(name, "|", " / ".join(seen)[:300], flush=True)


def fling(times):
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
    for _ in range(times):
        shell(f"input swipe {width // 2} {int(height * .8)} {width // 2} {int(height * .3)} 60")
        time.sleep(.4)
    time.sleep(3)


def scroll(times=1):
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
    for _ in range(times):
        shell(f"input swipe {width // 2} {int(height * .75)} {width // 2} {int(height * .35)} 300")
        time.sleep(1.5)


def open_media():
    # Otherwise it comes back in the folder it was left in.
    shell("am force-stop --user current com.android.car.media")
    shell("am start --user current -a android.car.intent.action.MEDIA_TEMPLATE "
          f"-e android.car.intent.extra.MEDIA_COMPONENT {SERVICE}")
    time.sleep(6)


def main():
    os.makedirs(OUT, exist_ok=True)
    open_media()
    shot("01-first-tab")
    for step in STEPS:
        name, *actions = step
        for action in actions:
            if action == "scroll":
                scroll()
            elif action == "end":
                fling(30)
            elif action.startswith("at "):
                shell(f"input tap {action[3:]}")
                time.sleep(2)
            elif action.startswith("type "):
                shell(f"input text {action[5:]}")
                shell("input keyevent KEYCODE_ENTER")
                time.sleep(12)
            elif action == "back":
                shell("input keyevent KEYCODE_BACK")
                time.sleep(2)
            elif action == "reopen":
                open_media()
            else:
                tap(action)
        shot(name)
    with open(f"{OUT}/problems.txt", "w", encoding="utf-8") as file:
        file.write("\n".join(problems))
    print("\n".join(problems) or "every step was found")
    crash = adb("logcat", "-d", "-b", "crash")
    if "com.lastwave.app" in crash or "com.android.car.media" in crash:
        sys.exit("A crash while the car screens were open:\n" + crash)


STEPS = [
    ("02-home-more", "scroll"),
    ("03-library", "Library"),
    ("04-playlists", "Playlists"),
    ("05-long-playlist", "Two Hundred Sixty Songs"),
    ("05b-song-menu", "at 873 462"),
    ("06-long-playlist-end", "reopen", "Library", "Playlists", "Two Hundred Sixty Songs", "end"),
    ("07-long-playlist-rest", "More"),
    ("08-recent", "reopen", "Recent"),
    ("09-podcasts", "Podcasts"),
    ("10-albums", "Library", "Albums"),
    ("11-artists", "reopen", "Library", "Artists"),
    ("12-downloads", "reopen", "Library", "Downloads"),
    ("13-playing", "Midnight Drive"),
    # The player's buttons have no names, so they are tapped by place: pause, then the three dots.
    ("14-player-buttons", "at 512 596", "at 972 596"),
    ("15-lyrics", "at 742 468", "at 972 596", "at 512 596"),
    ("16-spatialisation", "at 972 596", "at 972 468"),
    ("17-queue", "at 972 596", "at 906 126"),
    ("18-search", "reopen", "at 813 124", "type night"),
]

if __name__ == "__main__":
    main()
