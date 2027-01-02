#!/usr/bin/env bash
# Device tests (app/src/androidTest) on a running emulator: tools/device-tests.sh
# Only one, several times (for a test that fails now and then): tools/device-tests.sh RemoteFrameDeviceTest#portrait 5
#
# Only the optimized build: tools/device-tests.sh optimized
# SHARD=0 SHARDS=3: only every third part, for several emulators side by side (device-tests.yml), without the optimized build.
#
# Installs, resets and uninstalls Northstar. On a real device that would delete its maps and tracks, so only emulators
# are accepted. Every part starts with a fresh app; the restart test is cut in two by killing the app.
set -euo pipefail
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:?ANDROID_HOME is not set}/platform-tools/adb"
APP=io.github.duc985.northstar
CODE=app.northstar   # package of the test classes (namespace), not the application id
RUNNER=$APP.test/app.northstar.NorthstarTestRunner
SHARD=${SHARD:-0} SHARDS=${SHARDS:-1}
[[ $SHARD =~ ^[0-9]+$ && $SHARDS =~ ^[1-9][0-9]*$ ]] && (( SHARD < SHARDS )) || { echo "SHARD=$SHARD SHARDS=$SHARDS: no such share"; exit 1; }

SERIAL=$("$ADB" devices | awk '/^emulator-[0-9]+[ \t]+device/ {print $1; exit}')
[ -n "$SERIAL" ] || { echo "No running emulator (real devices are never used)"; exit 1; }
adb() { "$ADB" -s "$SERIAL" "$@"; }
# Android's "Viewing full screen" takes the first taps on a new emulator: every test has to work as the first one
adb shell settings put secure immersive_mode_confirmations confirmed

# A test that is not named below would never run, and nobody would notice
for f in app/src/androidTest/kotlin/app/northstar/device/*DeviceTest.kt; do
  c=$(basename "$f" .kt)
  grep -v '^#' tools/device-tests.sh | grep -qE "$c([ ;]|\$)" && continue   # the whole class
  for t in $(grep -A1 '@Test' "$f" | sed -n 's/.*fun \([A-Za-z0-9_]*\)(.*/\1/p'); do
    grep -v '^#' tools/device-tests.sh | grep -qE "$c#.*\b$t\b" || { echo "$c#$t is missing in tools/device-tests.sh"; exit 1; }
  done
done

# The build of a release: what only the optimizer breaks. Signed with the debug key unless keystore/ is there
optimized() {
  echo "== Optimized build"
  ./gradlew --quiet :app:assembleFieldtest
  python3 tools/optimized-test.py "$ADB" "$SERIAL" app/build/outputs/apk/fieldtest/app-fieldtest.apk || FAILED=1
}
FAILED=0
if [ "${1:-}" = optimized ]; then
  for _ in $(seq "${2:-1}"); do optimized; done
  [ $FAILED = 0 ] || { echo "Device tests FAILED"; exit 1; }
  echo "Passed"; exit 0
fi

./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb uninstall $APP >/dev/null 2>&1 || true
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

fresh() { adb shell pm clear $APP >/dev/null; }   # also takes the permissions back
allow() { for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $APP android.permission.$p || true; done; }
run() {   # the test, then further options of "am instrument"
  local out test=$1
  shift
  echo "== $test"
  # The 7" screen of the remote's tests (see RemoteFrameDeviceTest.open)
  case $test in RemoteFrame*) adb shell wm size 800x1280; adb shell wm density 216; sleep 5 ;; esac
  out=$(adb shell am instrument -w -e class "$CODE.device.$test" "$@" $RUNNER) || true
  echo "$out"
  case $test in RemoteFrame*) adb shell wm size reset; adb shell wm density reset; sleep 5 ;; esac
  # "am instrument" reports success even when tests fail
  grep -q '^OK (' <<<"$out" || FAILED=1
}

if [ -n "${1:-}" ]; then
  for _ in $(seq "${2:-1}"); do fresh; allow; run "$1"; done
  [ $FAILED = 0 ] || { echo "Device tests FAILED"; exit 1; }
  echo "Passed"; exit 0
fi

# Each part belongs to one share: the next one to the next share, and so on
PART=0
mine() { local p=$PART; PART=$((PART + 1)); (( p % SHARDS == SHARD )); }

if mine; then fresh; run PermissionFlowDeviceTest; fi
for t in SettingsBackupDeviceTest SettingsWaitDeviceTest SyncFolderQuestionDeviceTest OfflineRoutingDeviceTest DestinationCardDeviceTest OrientationDeviceTest; do
  if mine; then fresh; allow; run "$t"; fi
done

# As long as all others together: every share takes some of its tests, chosen by the test runner
fresh; allow; run RemoteFrameDeviceTest -e numShards "$SHARDS" -e shardIndex "$SHARD"

for t in RideDeviceTest#{zoomGlidesWithTheSpeed,touchDuringTheGlide,mapStaysStillWhileStandingInABend,followingEndsBehindTheLastPoint} \
    FirstStartDeviceTest#{firstPositionBringsTheMapCloser,levelChosenBeforeStays,trackShownBeforeTheFirstPosition} \
    SosDeviceTest ShareDeviceTest; do
  if mine; then fresh; allow; run "$t"; fi
done

if mine; then
  fresh; allow; run RestartDeviceTest#before
  adb shell am force-stop $APP
  run RestartDeviceTest#after
fi

# A real crash (the app dies, as on the road), then the report at the next start
if mine; then
  fresh; allow
  adb shell am start -W -n $APP/$CODE.MainActivity >/dev/null
  adb shell am crash $APP; sleep 3
  adb shell am force-stop $APP   # closes the system's "Northstar keeps stopping"
  run CrashReportDeviceTest
fi

# Opened before the shared storage is there, as right after the device's start: Northstar waits instead of crashing
if mine; then
  echo "== Start without the shared storage"
  VOLUME=$(adb shell sm list-volumes | awk '/^emulated/ {print $1; exit}')
  fresh; allow
  adb shell sm unmount "'$VOLUME'"
  adb shell sm list-volumes | grep -q '^emulated.* unmounted' || { echo "The storage could not be taken away"; FAILED=1; }
  adb shell am start -W -n $APP/$CODE.MainActivity >/dev/null; sleep 5
  BEFORE=$(adb shell pidof $APP | tr -d '\r') || true
  adb shell sm mount "'$VOLUME'"; sleep 10
  AFTER=$(adb shell pidof $APP | tr -d '\r') || true
  FILES=$(adb shell ls /sdcard/Android/data/$APP/files 2>&1) || true   # "maps" is made once the map screen is there
  if [ -n "$BEFORE" ] && [ "$BEFORE" = "$AFTER" ] && grep -q '^maps' <<<"$FILES"; then echo OK; else echo "FAILED: process '$BEFORE' / '$AFTER', files: $FILES"; FAILED=1; fi
fi

adb uninstall $APP >/dev/null
[ "$SHARDS" != 1 ] || optimized
[ $FAILED = 0 ] && echo "All device tests passed$([ "$SHARDS" = 1 ] || echo " (share $((SHARD + 1)) of $SHARDS)")" || { echo "Device tests FAILED"; exit 1; }
