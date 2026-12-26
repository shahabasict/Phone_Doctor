#!/usr/bin/env bash
# T03: charging monitor end-to-end with SIMULATED plug/unplug (dumpsys battery). Needs the debug build.
# The phone stays connected over USB the whole time. Takes about 2 minutes.
source "$(dirname "$0")/lib.sh"
pick_device
cleanup() { battery reset; screen_on_end; }
trap cleanup EXIT

step "Prepare"
screen_on_begin
clear_logs
adb shell am start -n "$PKG/.MainActivity" --ez debug_enable_monitor true >/dev/null
sleep 2
debug_broadcast CLEAR_DATA; sleep 1
dump_state
if [ "$(dump_value dump_state sessions)" = "0" ]; then pass "debug hooks working (data cleared)"; else
    fail "debug hooks not working: install the CURRENT debug build first (run t02_install.sh)"; summary; exit 1; fi
if wait_for_log "^monitor_start " 15 || service_running; then pass "monitor running"; else fail "monitor not running"; fi
add_profile "Sim Wall 25W"; add_profile "Sim Laptop USB-C"

step "1. Simulated unplug at 40%"
battery unplug; battery set level 40; battery set status 3; sleep 5
if wakelock_held; then fail "charging wake lock held while unplugged"; else pass "no wake lock while unplugged"; fi

step "2. Simulated plug-in (AC)"
clear_logs
battery set status 2; battery set ac 1
if wait_for_log "^session_open .*plug=AC" 10; then pass "session opened on plug-in"; else fail "no session_open after plug-in"; fi
sleep 12
if wakelock_held; then pass "wake lock held while charging (expected, charger-powered)"; else fail "no wake lock while charging"; fi
dump_state
n=$(dump_value dump_open samples)
if [ -n "$n" ] && [ "$n" != "null" ] && [ "$n" -ge 2 ]; then pass "samples recorded ($n)"; else fail "too few samples: '$n'"; fi
if adb shell dumpsys notification --noredact | grep -q "Which charger is this"; then pass "charger tag notification shown"; else warn "tag notification not found (notifications blocked?)"; fi

step "3. Quick unplug/replug (loose cable simulation)"
battery set ac 0; sleep 3; battery set ac 1
if wait_for_log "^session_reopen " 10; then pass "quick replug merged into the same session"; else fail "replug was not merged"; fi

step "4. Heat alert (battery 45 °C)"
battery set temp 450; sleep 8
if wait_for_log "^heat_alert " 5; then pass "heat alert posted"; else warn "no heat alert (this phone may ignore 'dumpsys battery set temp')"; fi
battery set temp 300

step "5. Charging stops at 85% (protection cap)"
battery set level 85; battery set status 4
if wait_for_log "^sampling_pause " 20; then pass "sampling paused when charging stopped"; else fail "sampling did not pause"; fi
sleep 2
if wakelock_held; then fail "wake lock still held after charging stopped"; else pass "wake lock released after charging stopped"; fi

step "6. Unplug"
battery set ac 0; battery set status 3
if wait_for_log "^session_close .*reason=UNPLUGGED" 10; then pass "session closed on unplug"; else fail "session not closed"; fi
sleep 2
if wakelock_held; then fail "wake lock held after unplug"; else pass "no wake lock after unplug"; fi
dump_state
if [ "$(dump_value dump_last end)" = "85" ]; then pass "end level recorded (85%)"; else fail "end level: $(dump_value dump_last end)"; fi

step "7. Recovery when the app is killed mid-charge"
clear_logs
battery set status 2; battery set level 50; battery set ac 1; sleep 8
adb shell am force-stop "$PKG"; sleep 2
if wakelock_held; then fail "wake lock survived the kill"; else pass "no wake lock after kill"; fi
battery set ac 0; battery set status 3; battery set level 48; sleep 2
adb shell am start -n "$PKG/.MainActivity" >/dev/null
if wait_for_log "^session_close .*reason=RECONCILED" 20; then pass "session repaired as approximate after restart"; else fail "session not reconciled"; fi

step "8. Screen off/on events (the lock screen may appear afterwards: that is fine)"
clear_logs
adb shell input keyevent 223; sleep 3; adb shell input keyevent 224; sleep 3
dump_state
off=$(pd_logs | grep "^dump_events" | tail -1 | tr ' ' '\n' | grep '^SCREEN_OFF=' | cut -d= -f2)
on=$(pd_logs | grep "^dump_events" | tail -1 | tr ' ' '\n' | grep '^SCREEN_ON=' | cut -d= -f2)
if [ "${off:-0}" -ge 1 ] && [ "${on:-0}" -ge 1 ]; then pass "screen events recorded (off=$off on=$on)"; else fail "screen events missing (off=$off on=$on)"; fi
check_no_crash

step "Cleanup: wipe simulated data and calibration, restore real battery state"
pd_logs > "$OUT/logs/t03_pdtest.txt"
debug_broadcast CLEAR_DATA; debug_broadcast RESET_CALIBRATION; sleep 1
battery reset
info "full app log saved: testing/out/logs/t03_pdtest.txt"
summary
