# Phone Doctor (Android Phone Health Locker)

An **Android-only**, offline-first hardware diagnostics and telemetry locker built with **Kotlin**, **Jetpack Compose**, and **Room**. It centers on **automated charger and cable speed benchmarking**—recording plug-in/unplug sessions, power draw, thermal behavior, and hardware health snapshots automatically without requiring manual charging logs—while storing historical trends locally so you can compare degradation over time.

---

## Core Focus: Automated Charger & Cable Speed Benchmarking

Instead of manually typing when you plugged in or how fast a brick charged, the app automatically captures charging sessions in the background and associates them with known power profiles when possible:

- **Automatic session capture:** Listens for power connect/disconnect and boot/reboot boundaries to record start/end timestamps, duration, start/end battery percentage, and charge-counter deltas (`BATTERY_PROPERTY_CHARGE_COUNTER`).
- **Live & peak wattage estimation:** Samples `BatteryManager` voltage and current (`BATTERY_PROPERTY_CURRENT_NOW` / `BATTERY_PROPERTY_CURRENT_AVERAGE`) to track wattage curves, slow cables, and thermal throttling.
- **Charger & cable comparison:** Groups sessions by power source/behavior (e.g., wall adapter, USB port, wireless pad, or user-confirmed cable labels) to compare average `%/hr`, peak watts, and peak temperature over time.
- **Graceful telemetry handling:** Stores OEM-dependent metrics as nullable values (`—` when unsupported or sign-inverted by the kernel) rather than fabricating estimates.

---

## Included Diagnostic Modules (All 7)

1. **Deep Discharge & Standby Drain Tracker**
   - Compares screen-on vs. overnight/idle drain (`%/hr`), voltage sag under load, and predicted vs. actual charge completion time.
2. **Charger & Cable Speed Benchmark (Primary Focus)**
   - Automated session logging, wattage/current tracking, thermal throttling markers, and side-by-side cable/brick performance history.
3. **Audio, Mic & Haptics Health Check**
   - Guided stereo channel/sweep playback, quiet-room microphone noise-floor capture (dBFS), and haptic motor pulse verification.
4. **Buttons, Biometrics & Ports Log**
   - Tracks physical button press registration, `BiometricManager` hardware/enrollment state, and plug/unplug port stability (`AC`, `USB`, `WIRELESS`).
5. **Storage, RAM & Thermal Snapshot**
   - Records free/used storage (`StatFs`), memory pressure, cache read/write micro-benchmarks, and temperature spikes across workloads.
6. **Network & GPS Fix Check**
   - Measures GPS time-to-first-fix (TTFF) and horizontal accuracy alongside Wi-Fi signal strength (`dBm`), link speed, and band info.
7. **Display, Touch & Sensors**
   - Full-screen colour cycle for dead/stuck pixels and gray uniformity, a touch grid for dead zones and multi-touch, and resting-noise / cover tests for the accelerometer, gyroscope, magnetometer, proximity and light sensors.

---

## Architecture & Automation Notes (Android Only)

- **Event-driven + reconciled logging:** a silent foreground service (`ChargingMonitorService`) registers `ACTION_POWER_CONNECTED/DISCONNECTED` and screen on/off at runtime (Android 8+ no longer delivers these to manifest receivers). `ACTION_BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` restart it, and a **Last Known Snapshot** reconciles sessions after aggressive OEM kills.
- **Battery budget:** nothing is scheduled on battery. Sampling (5 s, then 30 s) only runs while charging, powered by the charger, and stops when charging finishes (100 % or a protection cap). One `WorkManager` job per day runs **only while charging**. No internet permission.
- **Historical diffing:** every hardware check and charging session is stored with a timestamp; result cards show the change since the previous run and History shows trends.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for layers, data flow and design decisions.

---

## Tech Stack

- **Platform:** Android (Kotlin, Jetpack Compose, Material 3)
- **Persistence:** Room (local-first SQLite locker; no backend or cloud fees)
- **Background & Hardware APIs:** `WorkManager`, `BatteryManager`, `SensorManager`, `AudioTrack` / `MediaRecorder`, `Vibrator` / `VibratorManager`, `BiometricManager`, `StatFs`, `LocationManager` / Fused location APIs
- **Export:** Local JSON/CSV snapshot export via Storage Access Framework (SAF)

---

## Repository Structure

```text
app/src/main/java/com/example/phonedoctor/
├── core/               # Clock, formatting, logging, JSON config
├── data/
│   ├── local/          # Room database, entities, DAOs
│   ├── repository/     # Charging, events, check results
│   ├── settings/       # User settings + engine state (SharedPreferences)
│   └── export/         # JSON / CSV (zip) export via the system file picker
├── domain/             # Pure logic: current normaliser, session stats, drain, capacity, health score
├── diagnostics/
│   ├── battery/        # Monitor service, session engine, battery reader, notifications
│   ├── audio/          # Tone/sweep player, mic noise meter, haptics
│   ├── sensors/        # Resting noise and cover tests
│   ├── network/        # Wi-Fi link, GPS time-to-first-fix
│   └── system/         # Storage/RAM/thermal readers, storage benchmark, CPU load
├── receivers/          # Boot/update restart, notification tag buttons
├── workers/            # Daily snapshot (only while charging)
└── ui/                 # Compose: home, charging, checks/<module>, history, settings, theme, components
testing/                # Device test kit: scripts + step-by-step test instructions
docs/ARCHITECTURE.md    # Design notes
```

## Build & Test

Requirements: JDK 17, Android SDK (platform 35). Then:

```bash
./gradlew testDebugUnitTest      # 41 JVM/Robolectric tests
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew connectedDebugAndroidTest   # on a connected device (uninstalls the app afterwards)
```

On-device verification (Samsung S24 Ultra, from a Mac) is described step by step in [testing/README.md](testing/README.md).
