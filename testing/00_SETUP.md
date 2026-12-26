# 00 — Setup (Mac + Samsung S24 Ultra)

## A. Mac tools (Homebrew)
Run each line; skip any that is already installed.
```bash
brew install --cask temurin@17
brew install --cask android-commandlinetools
command -v python3 || brew install python
```
Add to `~/.zshrc`, then open a new terminal (or `source ~/.zshrc`):
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
```
Install the Android SDK parts and accept licences:
```bash
yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0" "build-tools;34.0.0"
```
Do NOT also `brew install android-platform-tools`: two different `adb` versions fight each other.

In the repository root:
```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
chmod +x gradlew testing/scripts/*.sh
java -version          # must say 17
adb version
./gradlew --version    # first run downloads Gradle 8.11.1
```

## B. Phone (Samsung Galaxy S24 Ultra) — ask the user to do this
1. **Developer options**: Settings › About phone › Software information › tap **Build number** 7 times.
2. Settings › Developer options › **USB debugging** ON.
3. Settings › Developer options › **Stay awake** ON (screen stays on while charging; helps UI tests).
4. **Auto Blocker OFF**: Settings › Security and privacy › Auto Blocker › off. (It blocks USB commands.)
5. Connect the phone to the Mac with a **data** USB-C cable. On the phone, tap **Allow** on
   "Allow USB debugging?" and tick "Always allow from this computer".
6. Check: `adb devices` shows one device with the word `device` (not `unauthorized`).

## C. Wireless debugging (needed for T07 real charging and T10)
Real charger tests need the USB cable unplugged while you keep control:
1. Phone and Mac on the same Wi-Fi. Developer options › **Wireless debugging** ON › tap it.
2. Tap **Pair device with pairing code**. On the Mac: `adb pair <ip>:<pair-port>` and type the code.
3. On the Mac: `adb connect <ip>:<port>` (the IP:port shown at the top of the Wireless debugging screen).
4. `adb devices` now lists two entries when USB is also plugged. Pick one for the scripts:
   `export ANDROID_SERIAL=<ip>:<port>` (wireless) — or the USB serial.

## D. Optional: faster, steadier UI automation
```bash
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
```
Restore them to `1` at the very end.

Write `testing/results/T00_result.md`: tool versions, phone model + Android version (from `adb shell getprop ro.build.version.release`), any problems.
