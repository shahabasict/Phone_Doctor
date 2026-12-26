#!/usr/bin/env bash
# T08: the monitor must come back by itself after a reboot.
source "$(dirname "$0")/lib.sh"
pick_device

step "Reboot the phone"
adb reboot
adb wait-for-device
i=0; while [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != "1" ] && [ $i -lt 180 ]; do sleep 2; i=$((i + 2)); done
info "Booted. ASK THE USER TO UNLOCK THE PHONE NOW (Android waits for the first unlock before telling apps it booted)."
step "Wait up to 3 minutes for the monitor to restart"
i=0; while ! service_running && [ $i -lt 180 ]; do sleep 3; i=$((i + 3)); done
if service_running; then pass "monitor restarted after reboot (${i}s)"; else fail "monitor did not restart after reboot"; fi
if pd_logs | grep -q "^boot_receiver "; then pass "boot receiver ran"; else warn "no boot_receiver log line (log may have rotated)"; fi
pd_logs > "$OUT/logs/t08_pdtest.txt"
check_no_crash
summary
