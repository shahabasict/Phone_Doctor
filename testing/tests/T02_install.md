# T02 — On-device tests and install

**Goal:** the instrumented tests pass on the S24 Ultra, then the debug build is installed and running.

Phone: connected by USB, unlocked, screen on.

```bash
./testing/scripts/t02_install.sh
```

What it does:
1. `connectedDebugAndroidTest`: opens every tab and module on the phone and reads the battery APIs.
   This Gradle task **installs and then uninstalls** the app (data is lost). That's expected.
2. Installs the debug build, grants notification permission, starts the app with the monitor enabled.
3. Checks the app process and `ChargingMonitorService` are running and nothing crashed.
4. Prints what the phone's battery APIs report (`dump_battery ...`): copy that line into the result.

Expected: 0 failures. A silent notification "Phone Doctor · Idle…" or "Charging…" appears on the phone.

Sanity check of `dump_battery` while on the USB cable: `level` 0–100, `mv` about 3500–4500,
`t` about 20–40, `plug=USB`. `ma` may be any sign/size at this stage (calibration is learned later).

If the instrumented tests fail because the screen is locked: unlock, turn on Stay awake, re-run.

**Then do `00_SETUP.md` section E** (Unrestricted battery, not in Sleeping apps) before going on to T03.
Record its verify output in the result.

Write `testing/results/T02_result.md`.
