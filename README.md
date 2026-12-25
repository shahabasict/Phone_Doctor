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

## Included Diagnostic Modules (All 6)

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

---

## Architecture & Automation Notes (Android Only)

- **Event-driven + reconciled logging:** `BroadcastReceiver` hooks (`ACTION_POWER_CONNECTED`, `ACTION_POWER_DISCONNECTED`, `ACTION_BOOT_COMPLETED`) open/close sessions in Room, while a **Last Known Snapshot** reconciles gaps after aggressive OEM background kills.
- **Scheduled health sweeps:** `WorkManager` handles periodic background snapshots (thermals, storage, standby deltas) within Android background execution limits.
- **Historical diffing:** Every manual hardware test (display, touch, audio, sensors) and automated battery/charging record links to timestamped history so you can spot trends (e.g., rising charge heat or worsening standby drain).

---

## Tech Stack

- **Platform:** Android (Kotlin, Jetpack Compose, Material 3)
- **Persistence:** Room (local-first SQLite locker; no backend or cloud fees)
- **Background & Hardware APIs:** `WorkManager`, `BatteryManager`, `SensorManager`, `AudioTrack` / `MediaRecorder`, `Vibrator` / `VibratorManager`, `BiometricManager`, `StatFs`, `LocationManager` / Fused location APIs
- **Export:** Local JSON/CSV snapshot export via Storage Access Framework (SAF)

---

## Planned Repository Structure

```text
app/src/main/java/com/example/phonedoctor/
├── data/
│   ├── local/          # Room database, entities, DAOs, type converters
│   └── export/         # JSON/CSV locker export helpers
├── receivers/          # Power & boot broadcast receivers
├── workers/            # WorkManager periodic snapshot & reconciliation workers
├── diagnostics/
│   ├── battery/        # Charging session & wattage/cable benchmark trackers
│   ├── audio/          # Speaker sweep, mic noise floor, haptic checks
│   ├── sensors/        # Calibration & resting noise/variance runners
│   └── system/         # Storage, thermal, biometric, network/GPS checks
└── ui/
    ├── dashboard/      # Health score, diffs, and latest charger benchmarks
    ├── charging/       # Automated session timeline & cable comparisons
    └── checks/         # Interactive screen
