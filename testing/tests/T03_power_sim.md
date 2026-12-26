# T03 — Charging engine with simulated plug/unplug

**Goal:** prove the core logic on the real phone: sessions open and close, a quick replug is merged,
the heat alert fires, sampling pauses when charging stops, the wake lock is only held while charging,
and a session is repaired after the app is killed.

Requires the **debug** build from T02 (it has test hooks). Phone stays on USB. About 2 minutes.

```bash
./testing/scripts/t03_power_sim.sh
```

The script fakes the battery state with `adb shell dumpsys battery ...` and always runs
`dumpsys battery reset` at the end (also if interrupted). It wipes the simulated data and resets
the learned calibration afterwards, so real tests start clean.

Expected: all PASS. Allowed WARNs:
- "no heat alert": some Samsung builds ignore `dumpsys battery set temp`. Note it; not a bug.
- "tag notification not found": check notifications are allowed for Phone Doctor
  (Settings › Notifications › App notifications), re-run.

The most important lines (battery budget):
- `no wake lock while unplugged` and `no wake lock after unplug` → MUST pass.
- `wake lock released after charging stopped` → MUST pass.

If `debug hooks not working` → you are on a release build or an old build: run T02 again.

If the phone shows the lock screen at the end, that's step 8 (screen off/on). Unlock it.

Attach `testing/out/logs/t03_pdtest.txt` path in the result. Write `testing/results/T03_result.md`.
