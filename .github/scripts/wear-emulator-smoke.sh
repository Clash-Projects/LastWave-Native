#!/usr/bin/env bash
set -euo pipefail

# A fake phone sender feeds the production decoder in-process: hosted runners
# do not provide a paired physical phone or a signed-in phone companion.
trap 'adb logcat -d -v threadtime > wear-logcat.txt || true' EXIT
adb logcat -c
# First boot opens ChargingActivity above the test unless the virtual charger is removed.
adb shell dumpsys battery unplug
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
APP_APK=$(find wear-emulator-apks -name wear-debug.apk -print -quit)
TEST_APK=$(find wear-emulator-apks -name wear-debug-androidTest.apk -print -quit)
test -n "$APP_APK"
test -n "$TEST_APK"
adb install -r "$APP_APK"
adb install -r "$TEST_APK"
adb shell am instrument -w -r \
  -e class com.lastwave.wear.WearSmokeTest \
  com.lastwave.app.test/androidx.test.runner.AndroidJUnitRunner | tee wear-instrumentation.txt
for screen in home player more player-disconnected settings update home-update lyrics lyrics-disconnected playlists playlist-disconnected queue; do
  adb pull "/sdcard/Android/data/com.lastwave.app/files/wear-$screen.png" "wear-$screen.png" || true
done
grep -Eq '^OK \([1-9][0-9]* tests?\)' wear-instrumentation.txt
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|shortMsg=' wear-instrumentation.txt; then
  exit 1
fi

adb shell am start -W -n com.lastwave.app/com.lastwave.wear.ui.MainActivity
adb shell input keyevent KEYCODE_NAVIGATE_NEXT
adb shell input keyevent KEYCODE_NAVIGATE_PREVIOUS
adb shell input keyevent KEYCODE_BACK
adb shell uiautomator dump /sdcard/wear-window.xml
adb pull /sdcard/wear-window.xml wear-window.xml
adb logcat -d -v threadtime > wear-logcat.txt
if grep -E -A 2 'FATAL EXCEPTION' wear-logcat.txt | grep -q 'Process: com.lastwave.app'; then
  echo 'Watch process crashed during smoke navigation' >&2
  exit 1
fi
