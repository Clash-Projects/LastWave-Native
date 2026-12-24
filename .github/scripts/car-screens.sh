#!/usr/bin/env bash
set -uo pipefail
mkdir -p car-screens
trap 'adb logcat -d -v threadtime > car-screens/logcat.txt || true' EXIT
adb root || true
adb wait-for-device
# Cars run apps as their own driver user, not as user 0.
USER_ID=$(adb shell am get-current-user | tr -d '\r')
echo "Car user: $USER_ID"
adb shell settings put system screen_off_timeout 1800000
adb install -r -g apks/debug/app-debug.apk || exit 1
adb install -r -g apks/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell pm install-existing --user "$USER_ID" com.lastwave.app
adb shell pm install-existing --user "$USER_ID" com.lastwave.app.test
if [ "${1:-}" = "service-test" ]; then
  adb shell am instrument --user "$USER_ID" -w -r \
    -e class com.lastwave.app.playback.auto.AndroidAutoServiceTest \
    com.lastwave.app.test/androidx.test.runner.AndroidJUnitRunner | tee car-screens/service-test.txt
  # Its fixtures must not show up in the pictures.
  adb shell pm clear --user "$USER_ID" com.lastwave.app
fi
adb shell am instrument --user "$USER_ID" -w -r -e seedCarScreens true \
  -e class com.lastwave.app.playback.auto.CarScreenSeed \
  com.lastwave.app.test/androidx.test.runner.AndroidJUnitRunner | tee car-screens/seed.txt
grep -Eq '^OK \([1-9][0-9]* tests?\)' car-screens/seed.txt || exit 1
adb logcat -c
python3 .github/scripts/car-screens.py
