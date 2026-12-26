# T05 — Guided checks, part 1 (battery, audio, buttons, biometrics, port)

**Goal:** each check runs on the real hardware and saves a result. The user performs them; you guide.
Phone: unlocked. Open the app › **Checks** tab. Before starting, clear the app log: `adb logcat -c`.

Give the user these steps one block at a time and wait for "done" after each.

### 1. Battery & drain › Load test
- Unplug the USB cable first (the test refuses to run while charging). If you need adb meanwhile, use wireless debugging (00_SETUP C).
- Tap **Run test** under "Voltage sag & internal resistance", keep the screen on, wait ~55 s.
- Read out the result card: load current (mA), sag (mV) or "voltage not live", resistance (mΩ).
- Plug the USB cable back in afterwards.
"voltage not live on this phone" is acceptable (Samsung often updates voltage slowly) → status Info.

### 2. Audio, mic & haptics
- Speakers: volume up to ~70%. Play Left, Right, Sweep; answer Yes/No for each; tap **Save speaker result**.
  Expected: left tone only from one end, right tone from the other (S24 Ultra has stereo speakers).
- Microphone: tap **Run test**, allow microphone, stay quiet 5 s, then say "testing one two three". Expected status Pass (Check is fine in a noisy room).
- Haptics: Play each of the 4 patterns, answer Felt?, **Save haptics result**.

### 3. Buttons, biometrics & ports
- Buttons: tap **Start**, press Volume up 2×, Volume down 2×, press the side key (screen off), press it again (screen on, unlock). Tap **Save button result**. Expected 3 of 3.
  If volume presses are not counted, tap an empty area of the screen once and retry; record it.
- Biometrics: tap **Test the sensor**, use fingerprint. Then **Save biometrics result**. Expected Pass.
- Charging port: unplug the cable, tap **Run test**, plug in when asked, then gently wiggle the cable at the port for 15 s. Expected "Stable while wiggling" (0 drops).

### Verify the saves
```bash
adb shell am broadcast -n com.example.phonedoctor/.debug.DebugReceiver -a com.example.phonedoctor.debug.DUMP >/dev/null; sleep 2
adb logcat -d -s PDTEST:* | grep dump_check
```
Expected `dump_check` lines for DRAIN_LOAD, SPEAKERS, MICROPHONE, HAPTICS, BUTTONS, BIOMETRICS, PORTS.
Also run `./testing/scripts/collect_logs.sh` if anything crashed.

Write `testing/results/T05_result.md` with each check's status and key numbers.
