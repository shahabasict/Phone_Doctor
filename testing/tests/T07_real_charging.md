# T07 — Real charging sessions (the app's main feature)

**Goal:** with real chargers, sessions are recorded automatically with believable numbers,
the auto-calibration gets the current right, tagging works, and chargers can be compared.
Needs the user and about 45 minutes. Use **wireless debugging** (00_SETUP C) so the USB cable can be unplugged.

Before starting: `export ANDROID_SERIAL=<ip>:<port>` (wireless), `adb logcat -c`.
Best start level: below 70% (charging is fastest and most informative at low levels).

### Session A — the user's main wall charger (e.g. Samsung 25 W/45 W)
1. User: unplug USB from the Mac. Plug the phone into the wall charger. Keep the screen ON for the first 2 minutes.
2. Expect within seconds: silent notification "Which charger is this?". User taps **Add charger** (or "Other…"),
   names it (e.g. "Samsung 45W + Samsung cable") → saved and tagged.
3. After ~2 min, read the Home screen "Battery now" card. Record: Power (W), Current (mA), Voltage (V), Temperature.
   Plausible for S24 Ultra on a fast charger at <70%: 15–45 W, 3000–9000 mA, 3.8–4.4 V, 25–40 °C.
   - Power/current **negative** while charging → calibration wrong. Wait 1 minute (it learns), check again.
     Still negative → Settings › Measurement calibration › Current sign: **Inverted**. Record this in the result.
   - Current 1000× too big/small → Current units: µA or mA. Record it.
4. Let it charge 15–20 minutes (screen may turn off). Then unplug.
5. Charging tab → open the session. Check: duration, gained %, typical power, peak power, peak temp, the power and temperature charts.
   Take a screenshot: `adb exec-out screencap -p > testing/out/screens/t07_session_a.png`

### Session B — a different, slower source (Mac USB-C port or a small brick)
6. Plug into the slower source for ~10 minutes, tag it as a new charger via the notification, unplug.
7. Charging tab › **Chargers**: both chargers appear with bars; the fast one shows higher typical power.
   Screenshot `t07_chargers.png`.

### Battery protection (optional, if the user uses it)
8. If Settings › Battery › Battery protection (80/85%) is on and the phone reaches the limit while plugged,
   the session detail shows "Charging stopped at 80%" (or 85%), and the notification says "charging paused".

### Verify from logs
```bash
adb logcat -d -s PDTEST:* | grep -E "session_open|session_close|session_tagged|sampling_pause"
adb shell am broadcast -n com.example.phonedoctor/.debug.DebugReceiver -a com.example.phonedoctor.debug.DUMP >/dev/null; sleep 2
adb logcat -d -s PDTEST:* | grep -E "dump_last|dump_calibration"
```
Expected: two `session_open`/`session_close` pairs with `reason=UNPLUGGED`; calibration "units: µA, sign: normal"
(or whatever you had to set — record it; it tells me how Samsung reports current).

Record in the result: the Home card values, session A/B summary numbers, calibration line, and whether
anything looked implausible. Write `testing/results/T07_result.md`.
