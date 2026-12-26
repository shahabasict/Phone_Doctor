#!/usr/bin/env bash
# Shared helpers for the Phone Doctor device test scripts.
# Works with macOS's default bash 3.2 and BSD tools (no GNU-only flags).
set -u

PKG="com.example.phonedoctor"
DBG_RECEIVER="$PKG/.debug.DebugReceiver"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
OUT="$ROOT/testing/out"
mkdir -p "$OUT/screens" "$OUT/logs"
PASS=0; FAIL=0; WARN=0

pass() { PASS=$((PASS + 1)); echo "  PASS  $*"; }
fail() { FAIL=$((FAIL + 1)); echo "  FAIL  $*"; }
warn() { WARN=$((WARN + 1)); echo "  WARN  $*"; }
info() { echo "  ....  $*"; }
step() { echo; echo "== $*"; }
summary() {
    echo
    echo "RESULT: $PASS passed, $FAIL failed, $WARN warnings"
    [ "$FAIL" = "0" ]
}

# Picks the phone. With several devices (e.g. USB + wireless) set ANDROID_SERIAL first.
pick_device() {
    command -v adb >/dev/null 2>&1 || { echo "adb not found. Follow testing/00_SETUP.md"; exit 2; }
    if [ -n "${ANDROID_SERIAL:-}" ]; then return 0; fi
    local n
    n=$(adb devices | awk 'NR > 1 && $2 == "device"' | wc -l | tr -d ' ')
    if [ "$n" = "0" ]; then
        echo "No device found. Plug in the phone, unlock it, and accept the 'Allow USB debugging' prompt."
        adb devices; exit 2
    fi
    if [ "$n" != "1" ]; then
        echo "More than one device connected. Pick one:  export ANDROID_SERIAL=<id>"
        adb devices; exit 2
    fi
}

gradlew() { (cd "$ROOT" && ./gradlew "$@"); }

# ---- app log (logcat tag PDTEST) ----
clear_logs() { adb logcat -c >/dev/null 2>&1 || true; }
pd_logs() { adb logcat -d -s 'PDTEST:*' 2>/dev/null | sed 's/^.*PDTEST *: //'; }

# wait_for_log <extended-regex> <seconds>
wait_for_log() {
    local i=0
    while [ "$i" -lt "$2" ]; do
        if pd_logs | grep -Eq "$1"; then return 0; fi
        sleep 1; i=$((i + 1))
    done
    return 1
}

# ---- debug-only receiver (debug builds) ----
debug_broadcast() { adb shell "am broadcast -n $DBG_RECEIVER -a $PKG.debug.$1 ${2:-}" >/dev/null; }
add_profile() { adb shell "am broadcast -n $DBG_RECEIVER -a $PKG.debug.ADD_PROFILE --es name '$1'" >/dev/null; }
dump_state() { debug_broadcast DUMP; sleep 2; }
# dump_value <dump_line_name> <key>  -> value from the most recent dump, e.g. dump_value dump_state sessions
dump_value() { pd_logs | grep "^$1 " | tail -1 | tr ' ' '\n' | grep "^$2=" | head -1 | cut -d= -f2-; }

# ---- device state ----
battery() { adb shell dumpsys battery "$@" >/dev/null; }
wakelock_held() { adb shell dumpsys power | grep -Eq "PARTIAL_WAKE_LOCK.*PhoneDoctor:charging"; }
app_running() { [ -n "$(adb shell pidof $PKG 2>/dev/null | tr -d '\r')" ]; }
service_running() { adb shell dumpsys activity services "$PKG" | grep -q "ChargingMonitorService"; }
screenshot() { adb exec-out screencap -p > "$OUT/screens/$1.png"; info "screenshot saved: testing/out/screens/$1.png"; }
ui() { python3 "$SCRIPT_DIR/pd_ui.py" "$@"; }

check_no_crash() {
    if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
        adb logcat -d -b crash > "$OUT/logs/crash.txt" 2>&1
        fail "app crashed: stack trace saved to testing/out/logs/crash.txt"
    else
        pass "no crash in the crash log"
    fi
}

# Keeps the screen on during scripted tests (simulated unplug defeats 'Stay awake').
SAVED_TIMEOUT=""
screen_on_begin() {
    SAVED_TIMEOUT=$(adb shell settings get system screen_off_timeout | tr -d '\r')
    adb shell settings put system screen_off_timeout 1800000
    adb shell input keyevent 224 # wake up
}
screen_on_end() {
    if [ -n "$SAVED_TIMEOUT" ] && [ "$SAVED_TIMEOUT" != "null" ]; then
        adb shell settings put system screen_off_timeout "$SAVED_TIMEOUT"
    fi
}
