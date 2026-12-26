# T06 — Guided checks, part 2 (storage, thermal, GPS, display, touch, sensors)

Phone: unlocked, on Wi-Fi, Location ON. App › **Checks**.

### 1. Storage, RAM & thermal
- Storage benchmark: tap **Run test** (~10 s). Expected on S24 Ultra: sequential write well above 500 MB/s; status Pass.
- Thermal load test: tap **Run test**, wait 45 s (phone gets warm, that's the point). Expected: temperature rise a few °C,
  status Pass or Check. It stops early by itself at 42 °C. If it says "Let it cool" wait a few minutes.

### 2. Network & GPS
- Wi-Fi: **Run test** (10 s). Expected: signal in dBm, band, standard; status by signal strength.
- GPS: go near a window or outdoors. Tap **Run test** (allow location "While using the app").
  Expected: first fix within 30 s (warm). Optionally repeat with **Cold start** on (slower, up to ~60 s).
  "No fix in 2 min" indoors is not a bug: retry outdoors.

### 3. Display, touch & sensors
- Display: **Show colours**, tap through black/white/red/green/blue/gray, answer the two questions, **Save display result**.
- Touch: **Start touch test**, swipe over every square until it closes by itself (or press back to finish). Try 2–3 fingers at once.
  Expected 100% coverage.
- Sensors: **Run test**, put the phone flat on a table during the countdown, don't touch it for 5 s,
  then cover the top of the screen with a hand and uncover when asked. Expected "All N sensors OK".

### Verify
```bash
adb shell am broadcast -n com.example.phonedoctor/.debug.DebugReceiver -a com.example.phonedoctor.debug.DUMP >/dev/null; sleep 2
adb logcat -d -s PDTEST:* | grep dump_check
```
Expected new lines for STORAGE, THERMAL, WIFI, GPS, DISPLAY, TOUCH, SENSORS.
Then in the app: **History** tab shows these checks; open one and check the trend chart appears (needs 2+ runs).
Home › Health score should now show a number.

Write `testing/results/T06_result.md`.
