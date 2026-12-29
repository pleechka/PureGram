#!/usr/bin/env bash
set -uo pipefail
APK="$1"; OUT="$2"; APP=org.puregram.android
mkdir -p "$OUT"
shot() { adb exec-out screencap -p > "$OUT/$1.png" || true; }
crashes() { adb logcat -d -v brief -b crash,main | grep -E "FATAL EXCEPTION|Fatal signal|AndroidRuntime|DEBUG +:|UnsatisfiedLink|ANR in $APP" | head -120; }
alive() { adb shell pidof "$APP" | tr -d '\r'; }
check() {
  sleep "$2"; shot "$1"
  local pid; pid="$(alive)"
  echo "== $1: pid=${pid:-none}"
  if [ -z "$pid" ] || adb logcat -d -b crash | grep -q "$APP"; then
    echo "::error::The app crashed at: $1"; crashes; exit 1
  fi
}
adb shell getprop ro.product.cpu.abilist
adb install -g "$APK" || exit 1
adb logcat -c
adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 >/dev/null
check start 25
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 >/dev/null
check return 6
SIZE="$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)"; W="${SIZE%x*}"; H="${SIZE#*x}"
for y in 80 84 88 92; do adb shell input tap $((W / 2)) $((H * y / 100)); sleep 2; done
check login 6
adb shell cmd uimode night yes; check night 6
adb shell am force-stop "$APP"; adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 >/dev/null
check restart 15
echo "The app starts and keeps running."
adb logcat -d | grep -iE "org\.puregram|Zygote.*$APP" | grep -iE "error|exception|denied" | cut -c1-220 | sort -u | head -40 || true
