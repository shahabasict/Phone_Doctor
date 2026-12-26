#!/usr/bin/env bash
# T04: taps through every screen, saves screenshots, runs the two checks that need no human.
# The phone must be UNLOCKED with the screen on.
source "$(dirname "$0")/lib.sh"
pick_device
command -v python3 >/dev/null 2>&1 || { echo "python3 missing: brew install python"; exit 2; }
trap screen_on_end EXIT
screen_on_begin

step "Open the app"
adb shell am start -n "$PKG/.MainActivity" >/dev/null; sleep 3
if ui wait nav_home 10; then pass "home screen visible"; else fail "home not visible: is the phone unlocked?"; summary; exit 1; fi
screenshot t04_01_home

tap_and_check() { # tap_and_check <tag-to-tap> <text-or-tag-expected> <screenshot-name>
    if ! ui tap "$1" >/dev/null; then fail "could not tap $1"; return; fi
    sleep 1
    if ui wait "$2" 6; then pass "$1 -> '$2'"; else fail "$1 did not show '$2'"; fi
    [ -n "${3:-}" ] && screenshot "$3"
}

step "Tabs"
tap_and_check nav_charging "Sessions are recorded automatically" t04_02_charging
tap_and_check tab_Chargers add_charger t04_03_chargers
tap_and_check tab_Sessions "Sessions are recorded automatically"
tap_and_check nav_checks "Guided hardware tests, saved as history" t04_04_checks
tap_and_check nav_history "Every check run, with trends" t04_05_history
tap_and_check nav_home open_settings
tap_and_check open_settings "Record charging sessions" t04_06_settings
ui tap back >/dev/null

step "Check modules open"
ui tap nav_checks >/dev/null
for m in drain audio input system network screen; do
    tap_and_check "module_$m" back "t04_07_module_$m"
    ui tap back >/dev/null; sleep 1
done

step "Run the storage benchmark (no human needed)"
ui tap module_system >/dev/null; sleep 1
if ui tap run_storage >/dev/null; then
    if ui wait result_storage 60; then pass "storage benchmark saved a result"; else fail "storage benchmark gave no result in 60 s"; fi
    screenshot t04_08_storage_result
else fail "storage Run button not found"; fi
ui tap back >/dev/null

step "Run the Wi-Fi check (connect the phone to Wi-Fi first)"
ui tap module_network >/dev/null; sleep 1
if ui tap run_wifi >/dev/null; then
    if ui wait result_wifi 25; then pass "Wi-Fi check saved a result"; else fail "Wi-Fi check gave no result"; fi
    screenshot t04_09_wifi_result
else fail "Wi-Fi Run button not found"; fi
ui tap back >/dev/null; ui tap nav_home >/dev/null
check_no_crash
summary
