# Known issues and fixes

| Symptom | Cause | What to do |
|---------|-------|-----------|
| `adb devices` empty or `unauthorized` | USB debugging not accepted, charge-only cable, Auto Blocker | Unlock phone, accept the prompt, use a data cable, turn Auto Blocker off (00_SETUP B) |
| `more than one device` | USB + wireless both connected | `export ANDROID_SERIAL=<id>` |
| `SDK location not found` | missing local.properties | `echo "sdk.dir=$ANDROID_HOME" > local.properties` |
| `sdkmanager: command not found` | PATH | `export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"` (or use `$(brew --prefix)/bin/sdkmanager`) |
| Gradle: "requires Java 17" / class file version errors | wrong JDK | `export JAVA_HOME=$(/usr/libexec/java_home -v 17)` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | debug and release are signed differently | `adb uninstall com.example.phonedoctor`, install again |
| Instrumented tests: "No compose hierarchies" / timeouts | screen locked or off | Unlock, Developer options › Stay awake ON, re-run |
| `uiautomator dump` errors ("could not get idle state") | animations | Turn animations off (00_SETUP D), re-run |
| T03 "debug hooks not working" | release or old debug build installed | Run T02 (installs the current debug build) |
| T03 heat alert WARN | phone ignores `dumpsys battery set temp` | Note it; not a bug |
| Power/current negative while charging | kernel reports inverted sign and auto-detect hasn't settled | Wait 1 min; else Settings › Measurement calibration › Current sign: Inverted. Record it |
| Current 1000× off | kernel reports mA instead of µA | Settings › Current units: mA (or µA). Record it |
| Sessions marked "≈" (approximate) often | Samsung put the app to sleep | Settings › Apps › Phone Doctor › Battery › Unrestricted; remove from Sleeping apps |
| Session shows "Charging stopped at 80%/85%" | Samsung Battery protection | Expected behaviour, not a bug |
| Load test: "voltage not live on this phone" | voltage only updates every ~minute on many phones | Expected; status Info |
| GPS: "No fix in 2 min" | indoors | Retry near a window/outdoors |
| Mic status "Check" | noisy room | Retry somewhere quiet |
| Volume presses not counted (Buttons) | focus lost after tapping | Tap empty screen area, retry; record it |
| Release app crashes at launch but debug works | R8 shrinking | `release { isMinifyEnabled = false; isShrinkResources = false }` in `app/build.gradle.kts`, rebuild, record |
| T10 WARN | the app was opened during the window, or very short window | Repeat with the app closed for 2 h+ |
| WorkManager alarm listed in `t10_alarms.txt` | WorkManager's own far-future housekeeping alarm | Expected, harmless |
