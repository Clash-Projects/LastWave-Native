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
        shell("uiautomator dump /data/local/tmp/ui.xml")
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


def tap(name, tries=5):
    node = find(name, tries)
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


def scroll(times=1):
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
    for _ in range(times):
        shell(f"input swipe {width // 2} {int(height * .75)} {width // 2} {int(height * .35)} 300")
        time.sleep(1.5)


def open_media():
    shell("am start --user current -a android.car.intent.action.MEDIA_TEMPLATE "
          f"-e android.car.intent.extra.MEDIA_COMPONENT {SERVICE}")
    time.sleep(8)


def main():
    os.makedirs(OUT, exist_ok=True)
    open_media()
    shot("01-first-tab")
    for step in STEPS:
        name, *actions = step
        for action in actions:
            if action == "scroll":
                scroll()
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
    ("06-recent", "reopen", "Recent"),
    ("07-podcasts", "Podcasts"),
    ("08-downloads", "Library", "Downloads"),
    ("09-playing", "Midnight Drive"),
    ("10-albums", "reopen", "Library", "Albums"),
    ("11-artists", "reopen", "Library", "Artists"),
]

if __name__ == "__main__":
    main()
