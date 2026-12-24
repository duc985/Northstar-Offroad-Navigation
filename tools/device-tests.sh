#!/usr/bin/env bash
# Device tests (app/src/androidTest) on a running emulator: tools/device-tests.sh
#
# Installs, resets and uninstalls Northstar. On a real device that would delete its maps and tracks, so only emulators
# are accepted. Every part starts with a fresh app; the restart test is cut in two by killing the app.
set -euo pipefail
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:?ANDROID_HOME is not set}/platform-tools/adb"
APP=io.github.duc985.northstar
CODE=app.northstar   # package of the test classes (namespace), not the application id
RUNNER=$APP.test/androidx.test.runner.AndroidJUnitRunner

SERIAL=$("$ADB" devices | awk '/^emulator-[0-9]+[ \t]+device/ {print $1; exit}')
[ -n "$SERIAL" ] || { echo "No running emulator (real devices are never used)"; exit 1; }
adb() { "$ADB" -s "$SERIAL" "$@"; }

./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb uninstall $APP >/dev/null 2>&1 || true
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

fresh() { adb shell pm clear $APP >/dev/null; }   # also takes the permissions back
allow() { for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $APP android.permission.$p || true; done; }
FAILED=0
run() {
  local out
  echo "== $1"
  out=$(adb shell am instrument -w -e class "$CODE.device.$1" $RUNNER) || true
  echo "$out"
  # "am instrument" reports success even when tests fail
  grep -q '^OK (' <<<"$out" || FAILED=1
}

fresh; run PermissionFlowDeviceTest
fresh; allow; run SettingsBackupDeviceTest
fresh; allow; run OfflineRoutingDeviceTest
fresh; allow; run RestartDeviceTest#before
adb shell am force-stop $APP
run RestartDeviceTest#after

# A real crash (the app dies, as on the road), then the report at the next start
fresh; allow
adb shell am start -W -n $APP/$CODE.MainActivity >/dev/null
adb shell am crash $APP; sleep 3
adb shell am force-stop $APP   # closes the system's "Northstar keeps stopping"
run CrashReportDeviceTest

adb uninstall $APP >/dev/null
[ $FAILED = 0 ] && echo "All device tests passed" || { echo "Device tests FAILED"; exit 1; }
