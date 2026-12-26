# Code map (read only when you need to fix something)

All app code is in `app/src/main/java/com/example/phonedoctor/`. Kotlin, Jetpack Compose, Room, Hilt.
Pattern: Compose screen → ViewModel (StateFlow) → Repository → Room. Hardware access sits in `diagnostics/`.

| Area | File(s) | What it does |
|------|---------|--------------|
| App start | `PhoneDoctorApp.kt`, `MainActivity.kt` | Hilt app, notification channels, daily worker; single activity (FragmentActivity for biometrics) |
| Charging monitor | `diagnostics/battery/ChargingMonitorService.kt` | Foreground service: receivers, sampling loop, wake locks, notifications |
| Session logic | `diagnostics/battery/SessionEngine.kt` | Open/close/merge/pause/reconcile sessions (unit-tested) |
| Battery reading | `diagnostics/battery/BatteryReader.kt` | Reads BatteryManager; `BatterySampler` applies calibration |
| Current calibration | `domain/battery/CurrentNormalizer.kt` | Learns µA vs mA and sign; Settings can override |
| Session numbers | `domain/battery/SessionStats.kt` | Typical/peak watts, throttling, capacity estimate |
| Drain stats | `domain/battery/DrainCalculator.kt` | Screen-on/off drain from events |
| Health score | `domain/health/HealthScore.kt` | Weights and thresholds |
| Check metadata | `domain/checks/Checks.kt` | Check types, metric labels/units |
| Notifications | `diagnostics/battery/MonitorNotifications.kt` | Monitor, "Which charger?", heat alert |
| Receivers | `receivers/BootReceiver.kt`, `receivers/ChargerTagReceiver.kt` | Restart after boot/update; notification tag buttons |
| Daily worker | `workers/DailySnapshotWorker.kt` | Once a day, only while charging |
| Database | `data/local/Entities.kt`, `Daos.kt`, `PhoneDoctorDatabase.kt` | Room tables (do not change entities) |
| Repositories | `data/repository/*.kt`, `data/settings/*.kt` | Data access; SharedPreferences settings |
| Export | `data/export/ExportManager.kt` | JSON / CSV zip via the system file picker |
| Theme & widgets | `ui/theme/Theme.kt`, `ui/components/*.kt` | Colours, typography, cards, charts |
| Screens | `ui/home`, `ui/charging`, `ui/checks/<module>`, `ui/history`, `ui/settings` | One ViewModel per screen |
| Navigation | `ui/navigation/PhoneDoctorRoot.kt`, `Routes.kt` | Bottom bar + routes |
| Hardware tests | `diagnostics/audio`, `diagnostics/system`, `diagnostics/network`, `diagnostics/sensors` | Tone/mic/haptics, CPU load + storage benchmark, Wi-Fi + GPS, sensors |
| Debug hooks | `app/src/debug/.../debug/DebugReceiver.kt` | DUMP / ADD_PROFILE / RESET_CALIBRATION / CLEAR_DATA (debug builds only) |
| Unit tests | `app/src/test/...` | Run with `./gradlew testDebugUnitTest` |

## Battery rules (never break these)
- No `AlarmManager`, no periodic `WorkManager` shorter than a day, no `Handler`/coroutine timers
  that run while unplugged.
- The `PhoneDoctor:charging` wake lock is only acquired inside the charging sampling loop and is
  released on unplug and when charging stops.
- Heavy tests (CPU load, storage, GPS, mic) only start from a button tap.
- No `android.permission.INTERNET`.

## Log lines (logcat tag `PDTEST`)
`monitor_start`, `session_open`, `session_close reason=UNPLUGGED|RECONCILED`, `session_reopen`, `sampling_start`,
`sampling_pause`, `wakelock held=true|false`, `heat_alert`, `check_saved type=...`, `boot_receiver`, `dump_*` (debug).
