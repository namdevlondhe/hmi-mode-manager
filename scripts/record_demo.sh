#!/usr/bin/env bash
# Records docs/demo.gif on a running Android Automotive emulator (userdebug image, so `adb root` works).
# Ignition, gear and speed are written into the emulator's vehicle HAL through its debug interface (dumpsys --set),
# and the app reads them through CarPropertyManager like any other VHAL value. (`cmd car_service inject-vhal-event`
# is not enough for speed: the HAL republishes its own stored value several times a second.)
# Taps on the head unit are found in the UI by their text.
#
#   ./gradlew :sample:assembleDebug && ADB_SERIAL=emulator-5554 ./scripts/record_demo.sh
set -euo pipefail
cd "$(dirname "$0")/.."
ADB=(adb -s "${ADB_SERIAL:-emulator-5554}")
PKG=dev.namdev.hmimode.sample
OUT=docs/demo.gif
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

VHAL=android.hardware.automotive.vehicle.IVehicle/default
ignition() { "${ADB[@]}" shell dumpsys $VHAL --set 0x11400409 -i "$1" >/dev/null; } # IGNITION_STATE: OFF 2, ON 4
gear() { "${ADB[@]}" shell dumpsys $VHAL --set 0x11400400 -i "$1" >/dev/null; }     # GEAR_SELECTION: R 2, P 4, D 8
speed() { "${ADB[@]}" shell dumpsys $VHAL --set 0x11600207 -f "$1" >/dev/null; }    # PERF_VEHICLE_SPEED, m/s

# Centre of the n-th (default first) view whose attribute matches, from a UI dump.
center() {
  "${ADB[@]}" shell uiautomator dump /sdcard/ui.xml >/dev/null
  "${ADB[@]}" shell cat /sdcard/ui.xml | python3 -c '
import re, sys
xml, attr, value, nth = sys.stdin.read(), sys.argv[1], sys.argv[2], int(sys.argv[3])
hits = [n for n in re.findall(r"<node [^>]*>", xml) if f"{attr}=\"{value}\"" in n]
x1, y1, x2, y2 = map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", hits[nth]).groups())
print((x1 + x2) // 2, (y1 + y2) // 2)
' "$1" "$2" "${3:-0}"
}
tap() {
  local at
  at=$(center "$@" 2>/dev/null) || { echo "Not on screen: $*" >&2; exit 1; }
  "${ADB[@]}" shell input tap $at
}
# Types a PIN and presses the on-screen keyboard's Done key (a key event from adb would leave touch mode).
pin() {
  tap class android.widget.EditText; sleep 0.8
  "${ADB[@]}" shell input text "$1"; sleep 0.6
  local key
  key=$("${ADB[@]}" shell "uiautomator dump --windows /sdcard/ime.xml >/dev/null 2>&1; cat /sdcard/ime.xml" | python3 -c '
import re, sys
node = re.search(r"<node [^>]*resource-id=\"[^\"]*:id/key_pos_ime_action\"[^>]*>", sys.stdin.read())[0]
x1, y1, x2, y2 = map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", node).groups())
print((x1 + x2) // 2, (y1 + y2) // 2)')
  "${ADB[@]}" shell input tap $key
}

"${ADB[@]}" root >/dev/null && sleep 2
DISPLAY_ID=$("${ADB[@]}" shell dumpsys SurfaceFlinger --display-id | head -1 | awk '{print $2}')
"${ADB[@]}" install -r sample/build/outputs/apk/debug/sample-debug.apk >/dev/null
"${ADB[@]}" shell pm clear "$PKG" >/dev/null
"${ADB[@]}" shell pm grant "$PKG" android.car.permission.CAR_SPEED
speed 0; gear 4; ignition 2
"${ADB[@]}" shell settings put system show_touches 1
"${ADB[@]}" shell am start -n "$PKG/.MainActivity" >/dev/null
sleep 4

"${ADB[@]}" shell screenrecord --display-id "$DISPLAY_ID" --bit-rate 6000000 --time-limit 120 /sdcard/demo.mp4 &
REC=$!
sleep 1.5
ignition 4; sleep 2                            # On: Parked · Home · Owner
tap text "Media"; sleep 2
gear 8; sleep 1.5                              # Drive: Idling
speed 8.4; sleep 3                             # 30 km/h: Moving, video paused, UX restricted
speed 0; sleep 1.5                             # Idling
gear 2; sleep 2.5                              # Reverse: rear camera, no app bar
gear 8; sleep 3                                # Drive: the camera holds for manoeuvring
speed 4.2; sleep 2.5                           # 15 km/h: back to Media (history)
speed 0; gear 4; sleep 1.5                     # Parked
tap text "Home"; sleep 1.5
pin 2468; sleep 2.5                            # Valet mode
ignition 2; sleep 2                            # Ignition off
ignition 4; sleep 2.5                          # Still in valet mode (history)
pin 1111; sleep 2.5                            # Wrong PIN
pin 2468; sleep 3                              # Owner again
"${ADB[@]}" shell pkill -INT screenrecord || true
wait $REC || true
sleep 1
"${ADB[@]}" shell settings put system show_touches 0
speed 0; gear 4; ignition 4                    # leave the HAL as the emulator boots: parked, ignition on
"${ADB[@]}" pull /sdcard/demo.mp4 "$TMP/demo.mp4" >/dev/null

mkdir -p docs
ffmpeg -loglevel error -y -i "$TMP/demo.mp4" \
  -vf "crop=iw:ih-130:0:56,fps=8,split[a][b];[a]palettegen=max_colors=96:stats_mode=diff[p];[b][p]paletteuse=dither=none:diff_mode=rectangle" \
  "$OUT"
echo "Wrote $OUT ($(du -h "$OUT" | cut -f1))"
