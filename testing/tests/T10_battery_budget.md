# T10 — Battery budget (the app must not drain the battery in the background)

**Goal:** prove that on battery the app holds no wake locks and uses almost no CPU.
Run it on the **release** build from T09, ideally overnight.

Design being tested: on battery the app has no timers or alarms. It only writes one row when the
screen turns on/off or a charger is plugged in. Heavy sampling only happens while charging.

Before starting, check `00_SETUP.md` section E was redone after T09:
`adb shell dumpsys deviceidle whitelist | grep phonedoctor` must print a line.

### Start (phone connected)
```bash
./testing/scripts/t10_budget.sh start
```
Then tell the user:
1. Unplug the phone (USB and charger) and leave it unplugged for **at least 2 hours** — overnight is best.
2. Use the phone normally if they like, but **do not open Phone Doctor** during this time.

### Finish (phone reconnected by USB)
```bash
./testing/scripts/t10_budget.sh finish
```
Expected: `wake locks: ≤ 10 s per hour`, `CPU: ≤ 20 s per hour`, time on battery ≥ 2 h.
Also ask the user to open Settings › Battery › View details (app usage since last charge) and read the
percentage for Phone Doctor. Expected **0–1%**.

WARN instead of PASS? Check `testing/out/logs/t10_package.txt` and `t10_checkin.txt`:
- `PhoneDoctor:charging` should be ~0 s (it is only held while charging).
- `PhoneDoctor:event` should be small (a few ms per screen on/off).
- If the user opened the app during the window, repeat the test.
Record the numbers; do not change code for this test unless the charging wake lock is held on battery
(that would be a real bug: see `ChargingMonitorService.kt`).

Write `testing/results/T10_result.md`.

## Final: testing/results/SUMMARY.md
```
# Phone Doctor — test summary
Phone: Samsung Galaxy S24 Ultra, Android <ver>      Commit: <git rev-parse --short HEAD>
| Test | Status | Notes |
|------|--------|-------|
| T00 setup | | |
| T01 build | | |
| ... | | |
| T10 battery budget | | |
Open issues: <list with links to result files>
Code changes made during testing: <list>
Release APK: app/build/outputs/apk/release/app-release.apk (sha256 ...)
Calibration on this phone: <units/sign from T07>
```
Then restore animation scales to 1 (00_SETUP D) and commit: `git add -A && git commit -m "test: final summary"`.
