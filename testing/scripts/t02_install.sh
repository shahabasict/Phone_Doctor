#!/usr/bin/env bash
# T02: on-device instrumented tests, then install the debug build and launch it.
source "$(dirname "$0")/lib.sh"
pick_device

step "Device"
info "model: $(adb shell getprop ro.product.model | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r') (SDK $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"

step "Instrumented tests on the phone (this installs AND uninstalls the app)"
if gradlew connectedDebugAndroidTest > "$OUT/logs/t02_connected.txt" 2>&1; then
    pass "connectedDebugAndroidTest passed"
else
    fail "instrumented tests failed: see testing/out/logs/t02_connected.txt and app/build/reports/androidTests/connected/index.html"
    grep -E "FAILED|Exception|expected" "$OUT/logs/t02_connected.txt" | head -20
fi

step "Install debug build"
if adb install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk" | grep -q Success; then pass "installed"; else fail "install failed"; fi
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

step "Launch and enable the monitor"
clear_logs
adb shell am start -n "$PKG/.MainActivity" --ez debug_enable_monitor true >/dev/null
if wait_for_log "^monitor_start " 15; then pass "monitor service started"; else fail "monitor service did not start"; fi
sleep 2
if app_running; then pass "app process alive"; else fail "app process not running"; fi
if service_running; then pass "ChargingMonitorService is running"; else fail "ChargingMonitorService not running"; fi
check_no_crash

step "What this phone's battery APIs report (for the record)"
dump_state
pd_logs | grep -E "^dump_battery|^dump_calibration" | tail -2
screenshot t02_home
summary
