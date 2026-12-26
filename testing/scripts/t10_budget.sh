#!/usr/bin/env bash
# T10: battery budget. Proves the app uses ~nothing in the background while on battery.
#   ./t10_budget.sh start    (phone connected) resets Android's battery statistics
#   ... unplug the phone for 2+ hours (overnight is best), do NOT open Phone Doctor ...
#   ./t10_budget.sh finish   (phone reconnected) reads the statistics and judges them
source "$(dirname "$0")/lib.sh"
pick_device
STATE="$OUT/logs/t10_start.txt"

uid_of_app() { adb shell pm list packages -U "$PKG" | tr -d '\r' | sed -n "s/.*package:$PKG uid:\([0-9]*\).*/\1/p" | head -1; }

case "${1:-}" in
start)
    step "Reset battery statistics"
    adb shell input keyevent 3 # HOME: the app must not be on screen during the window
    adb shell dumpsys batterystats --reset >/dev/null
    date +%s > "$STATE"
    adb shell dumpsys battery | grep -E "level|AC powered|USB powered" > "$OUT/logs/t10_battery_start.txt"
    if service_running; then pass "monitor is running"; else fail "monitor is NOT running: open the app first"; fi
    info "Now: unplug the USB cable. Leave the phone unplugged for at least 2 hours (overnight is best)."
    info "Use the phone normally if you like, but do NOT open Phone Doctor during this time."
    info "Then reconnect and run: ./testing/scripts/t10_budget.sh finish"
    summary
    ;;
finish)
    [ -f "$STATE" ] || { echo "Run '$0 start' first."; exit 2; }
    start=$(cat "$STATE"); now=$(date +%s)
    hours=$(awk -v a="$start" -v b="$now" 'BEGIN { printf "%.2f", (b - a) / 3600 }')
    step "Collect statistics (window: $hours h)"
    adb shell dumpsys batterystats --checkin > "$OUT/logs/t10_checkin.txt"
    adb shell dumpsys batterystats "$PKG" > "$OUT/logs/t10_package.txt"
    adb shell dumpsys alarm | grep -i -A3 "$PKG" > "$OUT/logs/t10_alarms.txt" || true
    adb shell dumpsys jobscheduler | grep -i -B1 -A6 "$PKG" > "$OUT/logs/t10_jobs.txt" || true
    uid=$(uid_of_app)
    info "app uid: $uid; raw files in testing/out/logs/t10_*.txt"
    result=$(python3 - "$OUT/logs/t10_checkin.txt" "$uid" "$hours" <<'PY'
import sys
path, uid, wall_hours = sys.argv[1], sys.argv[2], max(float(sys.argv[3]), 0.01)
wl_ms = {}; cpu_ms = 0; found = False; battery_ms = None
for line in open(path, encoding="utf-8", errors="replace"):
    f = line.strip().split(",")
    # 9,0,l,bt,<startCount>,<batteryRealtimeMs>,...  = time on battery covered by these stats
    if len(f) > 5 and f[1] == "0" and f[2] == "l" and f[3] == "bt":
        try: battery_ms = int(f[5])
        except ValueError: pass
    if len(f) < 5 or f[1] != uid or f[2] != "l":
        continue
    found = True
    if f[3] == "wl":
        name = f[4]
        try:
            p = f.index("p", 5)
            wl_ms[name] = wl_ms.get(name, 0) + int(f[p - 1])
        except (ValueError, IndexError):
            pass
    elif f[3] == "cpu":
        try:
            cpu_ms += int(f[4]) + int(f[5])
        except (ValueError, IndexError):
            pass
total_wl = sum(wl_ms.values())
hours = max(battery_ms / 3.6e6, 0.01) if battery_ms else wall_hours
print("FOUND" if found else "NOTFOUND")
print("HOURS %.2f" % hours)
print("WALL_HOURS %.2f" % wall_hours)
print("WAKELOCK_TOTAL_S %.1f" % (total_wl / 1000))
for k, v in sorted(wl_ms.items(), key=lambda kv: -kv[1]):
    print("WAKELOCK %s %.1f s" % (k, v / 1000))
print("CPU_S %.1f" % (cpu_ms / 1000))
print("WL_PER_H %.2f" % (total_wl / 1000 / hours))
print("CPU_PER_H %.2f" % (cpu_ms / 1000 / hours))
PY
)
    echo "$result" | sed 's/^/  ....  /'
    if ! echo "$result" | grep -q "^FOUND"; then
        warn "could not find this app in the checkin data; read testing/out/logs/t10_package.txt by hand"
    else
        wl=$(echo "$result" | awk '/^WL_PER_H/ {print $2}')
        cpu=$(echo "$result" | awk '/^CPU_PER_H/ {print $2}')
        if awk -v x="$wl" 'BEGIN { exit !(x <= 10) }'; then pass "wake locks: $wl s per hour on battery (budget 10)"; else warn "wake locks: $wl s per hour (budget 10)"; fi
        if awk -v x="$cpu" 'BEGIN { exit !(x <= 20) }'; then pass "CPU: $cpu s per hour on battery (budget 20)"; else warn "CPU: $cpu s per hour (budget 20)"; fi
    fi
    bh=$(echo "$result" | awk '/^HOURS/ {print $2}')
    if awk -v h="$bh" 'BEGIN { exit !(h >= 2) }'; then pass "time on battery: $bh h (want 2+)"; else warn "only $bh h on battery (want 2+)"; fi
    if awk -v a="$bh" -v b="$hours" 'BEGIN { exit !(a > b + 0.25) }'; then warn "stats cover more than the test window (reset may have been ignored); rates are per hour on battery"; fi
    info "Also ask the user: Settings > Battery > (Usage) — what % does Phone Doctor show? Expected: 0–1%."
    summary
    ;;
*)
    echo "usage: $0 start|finish"; exit 2 ;;
esac
