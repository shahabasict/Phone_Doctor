#!/usr/bin/env bash
# Saves everything useful for a bug report into testing/out/logs/<timestamp>/
source "$(dirname "$0")/lib.sh"
pick_device
D="$OUT/logs/$(date +%Y%m%d-%H%M%S)"; mkdir -p "$D"
pd_logs > "$D/pdtest.txt"
adb logcat -d -b crash > "$D/crash.txt" 2>&1
adb logcat -d -t 3000 > "$D/logcat_tail.txt" 2>&1
adb shell dumpsys battery > "$D/battery.txt"
adb shell dumpsys power | grep -i -E "wake lock|PhoneDoctor" > "$D/power.txt"
adb shell dumpsys activity services "$PKG" > "$D/services.txt"
adb shell dumpsys notification --noredact | grep -A3 "$PKG" > "$D/notifications.txt"
adb shell dumpsys jobscheduler | grep -A6 "$PKG" > "$D/jobs.txt"
debug_broadcast DUMP 2>/dev/null; sleep 2; pd_logs | grep "^dump_" > "$D/dump.txt"
echo "Saved to ${D#$ROOT/}"
