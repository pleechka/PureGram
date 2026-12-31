#!/usr/bin/env bash
# android-start-check.sh <apk> <folder for the pictures> <start|usual-N|all-on-N>, N: 0 chats, 1-3 a third of the settings, usual-4 masks in a round video
set -uo pipefail
APK="$1"; OUT="$2"; PART="$3"; APP=org.puregram.android
mkdir -p "$OUT"
adb() { timeout 60 "$ANDROID_HOME/platform-tools/adb" "$@"; }
lost() {
  [ "$(adb get-state 2> /dev/null)" = device ] && return 1
  echo "::error::The virtual phone stopped at: $1"; tail -40 "$(dirname "$OUT")/emulator.log"; exit 1
}
NAMES="$(ls "$(dirname "$APK")"/names-*.txt 2>/dev/null | head -1)"
readable() { if [ -n "$NAMES" ]; then "$ANDROID_HOME/cmdline-tools/latest/bin/retrace" "$NAMES" "$1" 2>/dev/null || cat "$1"; else cat "$1"; fi; }
shot() { adb exec-out screencap -p < /dev/null > "$OUT/$1.png" || true; }
launch() { adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 < /dev/null > /dev/null 2>&1; }
alive() { adb shell pidof "$APP" < /dev/null | tr -d '\r'; }
crashes() {
  adb logcat -d -v raw -b crash > "$OUT/crash.txt"
  readable "$OUT/crash.txt" | head -150
}
check() {
  sleep "$2"; shot "$1"
  local pid; pid="$(alive)"
  echo "== $1: pid=${pid:-none}"
  if [ -z "$pid" ] || adb logcat -d -b crash | grep -q "$APP"; then
    echo "::error::The app crashed at: $1"; crashes; exit 1
  fi
}

walk() {
  local mode="$1" name="$2" done=0 line number what="" x y
  adb shell am force-stop "$APP"
  adb shell settings put global puregram_check_seen 0
  adb shell settings put global puregram_check "$mode"
  adb logcat -c
  launch
  while IFS= read -r -t 90 line; do
    line="${line%$'\r'}"
    case "$line" in
      DONE*) done=1; break ;;
      SKIP*|NAME*|MASK*|FAIL*) echo "$line" ;;
      ASK*)
        read -r _ number what x y <<< "$line"
        case "$what" in
          SHOT) shot "$(printf '%s-%03d-%s' "$name" "$number" "$(tr -cs 'A-Za-z0-9\n' '-' <<< "$x $y")")" ;;
          TAP) adb shell input tap "$x" "$y" < /dev/null ;;
          HOLD) adb shell input swipe "$x" "$y" "$x" "$y" 900 < /dev/null ;;
          BACK) adb shell input keyevent KEYCODE_BACK < /dev/null ;;
        esac
        adb shell settings put global puregram_check_seen "$number" < /dev/null ;;
    esac
    [ "$what" != SHOT ] || [ -s "$(ls -t "$OUT"/*.png | head -1)" ] || lost "$x $y"
  done < <(timeout 1200 "$ANDROID_HOME/platform-tools/adb" logcat -v raw -s PureCheck:V)
  lost "$name"
  adb logcat -d -v raw -s PureCheck:E > "$OUT/$name-fails.txt"
  adb logcat -d -v raw -s tmessages:E > "$OUT/$name-app.txt"
  adb logcat -d -v raw -s tmessages:D | grep -E "^(load messages in chat|processLoadedMessages|messages load time|process time)" | cut -c1-400 >> "$OUT/$name-app.txt"
  readable "$OUT/$name-app.txt" | grep -v "^$" | head -120
  adb logcat -d -v threadtime -b main,system,crash | grep -vE " tmessages *:" | tail -4000 > "$OUT/$name-log.txt"
  if [ "$done" = 0 ]; then
    echo "::error::The walk '$name' stopped. pid=$(alive)"; FAILED=1; crashes
    adb logcat -d -v brief | grep -E "ANR in|Fatal signal|PureCheck" | tail -20
  fi
  if grep -q "^FAIL" "$OUT/$name-fails.txt"; then
    echo "::error::$(grep -c '^FAIL' "$OUT/$name-fails.txt") failures in the walk '$name'"; FAILED=1
    readable "$OUT/$name-fails.txt" | awk '/^FAIL/{n=0} n++<22' | head -600
  fi
}

timeout 180 "$ANDROID_HOME/platform-tools/adb" install -g "$APK" || exit 1
adb logcat -c
if [ "$PART" = start ]; then
  launch; check start 25
  adb shell input keyevent KEYCODE_HOME; sleep 3
  launch; check return 6
  SIZE="$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)"; W="${SIZE%x*}"; H="${SIZE#*x}"
  for y in 80 84 88 92; do adb shell input tap $((W / 2)) $((H * y / 100)); sleep 2; done
  check login 6
  adb shell cmd uimode night yes; check night 6
  adb shell am force-stop "$APP"; launch; check restart 15
  echo "The app starts and keeps running."
  exit 0
fi

FAILED=0
adb shell settings put global puregram_check_part "${PART##*-}"
adb shell wm size 540x1200; adb shell wm density 210
adb shell settings put global hide_error_dialogs 1
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable; adb shell svc data disable
sleep 5
adb logcat -G 16M
if [ "$PART" = usual-0 ]; then
  SERVER="$(dirname "$OUT")/badges"; mkdir -p "$SERVER"
  openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 2 -subj /CN=check -keyout "$SERVER/key.pem" -out "$SERVER/cert.pem" 2> /dev/null
  python3 "$(dirname "$0")/badge-server.py" "$SERVER" 2f1499fff813e3bf &
  trap "kill $!" EXIT
  adb reverse tcp:28553 tcp:28553
  adb shell settings put global puregram_server "$(printf 'https://127.0.0.1:28553|%s|' "$(openssl x509 -in "$SERVER/cert.pem" -outform der | sha256sum | cut -d' ' -f1)" | xxd -p | tr -d '\n')"
fi
if [[ "$PART" = usual-* ]]; then
  walk 1 "$PART"
else
  walk 2 switches
  walk 3 "$PART"
fi
if [ "$PART" = usual-4 ]; then
  adb root; sleep 4
  adb shell settings put global puregram_check 0
  adb shell am force-stop "$APP"; launch; sleep 12
  adb shell kill -SEGV "$(alive)"; sleep 8
  launch; sleep 16; shot crash-report
  adb shell cat "/data/data/$APP/files/puregram/crash/PureGram-crash.txt" > "$OUT/crash-report.txt"
  head -40 "$OUT/crash-report.txt"
  grep -q "signal: SIGSEGV" "$OUT/crash-report.txt" && grep -q "  #00 " "$OUT/crash-report.txt" || { echo "::error::No report about a crash"; FAILED=1; }
fi
if [ "$PART" = usual-0 ]; then
  cat "$SERVER/badges.txt"
  for line in "here 6d620b35a46ff235" "list 200" "updates" "left 6d620b35a46ff235"; do
    grep -q "^$line" "$SERVER/badges.txt" || { echo "::error::The badge server did not get: $line"; FAILED=1; }
  done
  ! grep "^bad" "$SERVER/badges.txt" || FAILED=1
fi
exit "$FAILED"
