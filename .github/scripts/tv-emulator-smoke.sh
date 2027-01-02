#!/usr/bin/env bash
set -euo pipefail

trap 'adb logcat -d > tv-logcat.txt || true' EXIT

adb install tv-apk/*.apk
adb shell pm grant com.lastwave.app android.permission.READ_MEDIA_AUDIO
adb shell pm grant com.lastwave.app android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -W -n com.lastwave.app/.tv.TvActivity
sleep 5
adb shell uiautomator dump /sdcard/tv-focus-initial.xml
adb pull /sdcard/tv-focus-initial.xml tv-focus-initial.xml
grep -Fq 'text="Continue as guest"' tv-focus-initial.xml
before=$(grep -o 'focused="true"[^>]*bounds="[^"]*"' tv-focus-initial.xml | sed -E 's/.*bounds="([^"]*)"/\1/')
test -n "$before"
adb shell input keyevent KEYCODE_DPAD_DOWN
sleep 1
adb shell uiautomator dump /sdcard/tv-focus-moved.xml
adb pull /sdcard/tv-focus-moved.xml tv-focus-moved.xml
after=$(grep -o 'focused="true"[^>]*bounds="[^"]*"' tv-focus-moved.xml | sed -E 's/.*bounds="([^"]*)"/\1/')
test -n "$after"
test "$before" != "$after"
adb shell input keyevent KEYCODE_DPAD_UP KEYCODE_DPAD_CENTER
sleep 3
adb shell uiautomator dump /sdcard/tv-home.xml
adb pull /sdcard/tv-home.xml tv-home.xml
grep -Fq 'content-desc="Home"' tv-home.xml
adb shell mkdir -p /sdcard/Music
adb push lastwave-tv-smoke.wav /sdcard/Music/lastwave-tv-smoke.wav
adb shell am start -W -n com.lastwave.app/.tv.TvActivity -a android.intent.action.VIEW -d file:///sdcard/Music/lastwave-tv-smoke.wav -t audio/wav
sleep 8
adb shell dumpsys media_session > tv-session-playing.txt
grep -Fq 'state=PlaybackState {state=PLAYING(3)' tv-session-playing.txt
grep -Fq 'description=lastwave-tv-smoke' tv-session-playing.txt
adb shell uiautomator dump /sdcard/tv-player.xml
adb pull /sdcard/tv-player.xml tv-player.xml
grep -Fq 'lastwave-tv-smoke' tv-player.xml
adb shell input keyevent KEYCODE_MEDIA_PAUSE
sleep 1
adb shell dumpsys media_session > tv-session-paused.txt
grep -Fq 'state=PlaybackState {state=PAUSED(2)' tv-session-paused.txt
adb shell input keyevent KEYCODE_MEDIA_PLAY KEYCODE_MEDIA_FAST_FORWARD KEYCODE_MEDIA_REWIND
sleep 2
adb shell dumpsys media_session > tv-session-resumed.txt
grep -Fq 'state=PlaybackState {state=PLAYING(3)' tv-session-resumed.txt
adb shell input keyevent KEYCODE_MEDIA_STOP
sleep 1
adb shell dumpsys media_session > tv-session-stopped.txt
grep -Fq 'state=PlaybackState {state=PAUSED(2)' tv-session-stopped.txt
adb shell input keyevent KEYCODE_MEDIA_PLAY
adb shell pidof com.lastwave.app
adb logcat -d > tv-logcat.txt
if grep -E 'FATAL EXCEPTION|Fatal signal|ANR in com.lastwave.app' tv-logcat.txt; then
    exit 1
fi
