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
  # Several times from a fresh install: what goes wrong there depends on timing.
  for round in 1 2 3 4 5 6 7 8; do
    adb logcat -c
    echo "== round $round" | tee -a car-screens/service-test.txt >> car-screens/service-log.txt
    adb shell am instrument --user "$USER_ID" -w \
      -e class com.lastwave.app.playback.auto.AndroidAutoServiceTest \
      com.lastwave.app.test/androidx.test.runner.AndroidJUnitRunner | tee -a car-screens/service-test.txt
    adb logcat -d -v time AndroidAuto:V MusicPlaybackService:V SQLiteLog:V SQLiteDatabase:V AndroidRuntime:E TestRunner:V '*:S' >> car-screens/service-log.txt
    # Its fixtures must not show up in the pictures.
    adb shell pm clear --user "$USER_ID" com.lastwave.app
  done
fi
adb shell am instrument --user "$USER_ID" -w -r -e seedCarScreens true \
  -e class com.lastwave.app.playback.auto.CarScreenSeed \
  com.lastwave.app.test/androidx.test.runner.AndroidJUnitRunner | tee car-screens/seed.txt
grep -Eq '^OK \([1-9][0-9]* tests?\)' car-screens/seed.txt || exit 1
adb logcat -c
python3 .github/scripts/car-screens.py || exit 1
if [ "${1:-}" = "service-test" ] && [ "$(grep -c "^OK (" car-screens/service-test.txt)" != 8 ]; then
  echo "The service test failed, see service-test.txt"
  exit 1
fi
