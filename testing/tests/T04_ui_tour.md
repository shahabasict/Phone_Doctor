# T04 — UI tour and screenshots

**Goal:** every screen opens without crashing, and the design looks clean (dark, aligned, readable).

Phone: unlocked, screen on, connected to Wi-Fi.

```bash
./testing/scripts/t04_ui_tour.sh
```

It taps through all tabs and the six check modules, runs the storage benchmark and the Wi-Fi check
(neither needs a human), and saves screenshots in `testing/out/screens/t04_*.png`.

Expected: all PASS.

Then **review the screenshots** (if you can view images; otherwise ask the user to look at the phone):
- Dark background everywhere, no white flashes, no text cut off or overlapping.
- Bottom bar shows Home, Charging, Checks, History.
- Home: health card, "Battery now" card with Power/Current/Voltage/Temperature.
- No raw placeholders such as `null` or `NaN` anywhere (a dash "—" for unknown values is correct).

Note anything odd with the screenshot file name. Small text or alignment fixes are allowed (see README).

Write `testing/results/T04_result.md`.
