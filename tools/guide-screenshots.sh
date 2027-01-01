#!/usr/bin/env bash
# Pictures of the user guide on a running emulator: tools/guide-screenshots.sh <map.map> <out folder> [scene,scene …]
#
# <map.map>: OpenAndroMaps "UK-Wales". Takes the pictures with app/src/androidTest/…/guide/GuideScreenshots.kt and saves
# them as PNG in <out folder>; tools/screenshots/update_images.py puts them into docs/images.
# SHARD=0 SHARDS=3: only every third scene, for several emulators side by side (screenshots.yml).
# Uninstalls Northstar with its maps and tracks and sets the emulator's clock: only for an emulator made for this.
set -euo pipefail
MAP=$(realpath "${1:?map file missing}"); mkdir -p "${2:?out folder missing}"; OUT=$(realpath "$2"); SCENES=${3:-}
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:?ANDROID_HOME is not set}/platform-tools/adb"
APP=io.github.duc985.northstar
FILES=/sdcard/Android/data/$APP/files
TERRAIN=https://s3.amazonaws.com/elevation-tiles-prod/skadi   # where the app gets its elevation data

SERIAL=$("$ADB" devices | awk '/^emulator-[0-9]+[ \t]+device/ {print $1; exit}')
[ -n "$SERIAL" ] || { echo "No running emulator (real devices are never used)"; exit 1; }
adb() { "$ADB" -s "$SERIAL" "$@"; }

# Again when it fails: now and then a repository on the net doesn't answer
for try in 1 2 3; do
  ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest && break
  [ $try -lt 3 ] || exit 1
  sleep 30
done

adb root >/dev/null; adb wait-for-device
adb uninstall $APP >/dev/null 2>&1 || true
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS BLUETOOTH_CONNECT BLUETOOTH_SCAN BLUETOOTH_ADVERTISE; do adb shell pm grant $APP android.permission.$p || true; done
adb shell appops set $APP android:mock_location allow

# The same look every time: 7" tablet in landscape, late morning in Wales, metric, no animations
adb shell wm size 1280x800; adb shell wm density 213
adb shell wm set-ignore-orientation-request false
adb shell settings put global auto_time 0
adb shell setprop persist.sys.timezone Europe/London
adb shell "date $(date +%m%d)1130$(date +%Y).00" >/dev/null
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell svc power stayon true
# Android's own hint "Viewing full screen" would cover every picture and swallow taps
adb shell settings put secure immersive_mode_confirmations confirmed

# Map and terrain, in the folders the app itself uses
# (a fresh emulator now and then loses its shared storage for a moment: "connection abort", "failed to read copy response")
again() { for try in 1 2 3 4 5 6; do "$@" && return 0; echo "Again: $*"; sleep 10; done; return 1; }
again adb shell mkdir -p $FILES/maps $FILES/dem $FILES/brouter
again adb push "$MAP" "$FILES/maps/UK-Wales_oam.osm.map" >/dev/null
# Routing file beside the map, so that the workflow keeps it too (140 MB, brouter.de is run on donations)
SEGMENT=$(dirname "$MAP")/W5_N50.rd5
[ -s "$SEGMENT" ] || { curl -fsSL --retry 3 -o "$SEGMENT.part" https://brouter.de/brouter/segments4/W5_N50.rd5 && mv "$SEGMENT.part" "$SEGMENT"; }
again adb push "$SEGMENT" "$FILES/brouter/W5_N50.rd5" >/dev/null
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
for t in N52W004 N52W005; do
  curl -fsSL --retry 3 "$TERRAIN/${t:0:3}/$t.hgt.gz" | gunzip > "$TMP/$t.hgt"
  again adb push "$TMP/$t.hgt" "$FILES/dem/$t.hgt" >/dev/null
done
# Written by the shell: hand them to the app
OWNER=$(adb shell stat -c %u /data/data/$APP | tr -d '\r')
adb shell "chown -R $OWNER:ext_data_rw /data/media/0/Android/data/$APP/files && chmod -R u+rwX,g+rwX /data/media/0/Android/data/$APP/files"

# One start per scene: a scene that hangs or crashes the app costs only itself
SOURCE=app/src/androidTest/kotlin/app/northstar/guide/GuideScreenshots.kt
[ -n "$SCENES" ] || SCENES=$(grep -o ' scene("[^"]*"' $SOURCE | cut -d'"' -f2 | awk -v s="${SHARD:-0}" -v n="${SHARDS:-1}" '(NR - 1) % n == s')
FAILED=(); DONE=0
adb logcat -c || true
adb logcat -s Guide:V Overlays:W AndroidRuntime:E & LOG=$!
run_scene() { # "am instrument" reports success even when tests fail
  RESULT=$(timeout 270 "$ADB" -s "$SERIAL" shell am instrument -w -e class app.northstar.guide.GuideScreenshots -e scenes "$1" \
    $APP.test/app.northstar.NorthstarTestRunner </dev/null) || true
  grep -q '^OK (' <<<"$RESULT"
}
for scene in ${SCENES//,/ }; do
  if run_scene "$scene"; then DONE=1
  # A fresh emulator now and then loses its shared storage for a moment: the first scene that fails gets a second try
  elif [ $DONE = 0 ] && sleep 10 && run_scene "$scene"; then DONE=1
  else FAILED+=("$scene"); echo "$RESULT" | head -20; adb exec-out screencap -p > "$OUT/FAILED-$scene-end.png" || true; fi
  adb shell am force-stop $APP
  adb pull "$FILES/guide/." "$OUT" >/dev/null 2>&1 || true   # after every scene: a run that is cut off keeps its pictures
  [ $DONE = 1 ] || [ ${#FAILED[@]} -lt 3 ] || { echo "Nothing works, stopped"; break; }
done
kill $LOG 2>/dev/null || true
ls "$OUT"
[ ${#FAILED[@]} = 0 ] || { echo "Scenes that failed: ${FAILED[*]}"; exit 1; }
