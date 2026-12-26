# Phone Doctor — architecture notes

A study-friendly tour of how the app is put together and why.

## Layers

```
 UI (Jetpack Compose)                 ui/…            stateless *Content(state, callbacks) + *Screen(viewModel)
   │  collects StateFlow<UiState>
 ViewModels (Hilt)                    ui/…/*ViewModel  combine repository Flows into one UI state
   │  calls suspend functions
 Domain (pure Kotlin, unit-tested)    domain/…         CurrentNormalizer, SessionStats, DrainCalculator,
   │                                                   CapacityTrend, ChargerComparison, HealthScore
 Data                                 data/…           Room (single source of truth), SharedPreferences
   │                                                   settings, JSON/CSV export
 Platform / hardware                  diagnostics/…    BatteryManager, foreground service, AudioTrack/
                                      receivers/, workers/  AudioRecord, sensors, GPS, Wi-Fi, StatFs, CPU load
```

- **Unidirectional data flow.** Screens never query the database. A ViewModel exposes one
  `StateFlow<UiState>` built with `combine(...)` over Room `Flow`s; Room re-emits when a row changes,
  so the charging service writing a sample updates an open screen automatically.
- **Stateless screen content.** Each screen has `XContent(state, onAction…)` (pure UI, rendered in
  Robolectric tests with fake state) and a thin `XScreen(vm)` that wires the ViewModel.
- **Pure domain logic.** Everything with numbers in it (unit/sign detection, power statistics,
  throttling, drain, capacity, health score) takes plain data and returns plain data: easy to test
  on the JVM (41 tests).
- **Pragmatic data model.** Room entities double as read models in the UI (no mapping layer) to keep
  the code small; the domain layer uses its own small types (`SamplePoint`, `PowerEvent`, `SessionFacts`).
- **DI with Hilt.** Hardware readers are injected; `RawBatteryReader` is an interface so tests can fake it.

## The charging monitor (the core)

`ChargingMonitorService` (foreground service, type `specialUse`) + `SessionEngine` (state machine).

```
POWER_CONNECTED ──▶ engine.onPowerConnected ──▶ open session (or reopen if unplugged < 15 s ago)
       │                                         + "Which charger?" notification
       └▶ sampling loop: read → engine.onSample → directive
              Continue(5 s first 10 min, then 30 s)   while CHARGING
              Pause                                   FULL / NOT_CHARGING (e.g. Samsung 85 % cap)
              Stop                                    unplugged
POWER_DISCONNECTED ─▶ engine.onPowerDisconnected ─▶ compute stats from samples, close session
service (re)start  ─▶ engine.reconcile             ─▶ repair sessions left open by a kill/reboot
```

**Why a foreground service instead of manifest receivers (README change):** since Android 8,
`ACTION_POWER_CONNECTED/DISCONNECTED` and screen on/off are no longer delivered to manifest-registered
receivers. Only a running component can receive them. The service is idle almost all the time; its
silent notification is the price of reliability. `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` restart it.

**Reconciliation ("last known snapshot").** Every sample stores a small snapshot in prefs. When the
service starts and finds an open session it decides: now unplugged → close it at the last known
time/level, flagged *approximate*; level dropped during a long gap → it was unplugged and replugged:
close and start a new *partial* session; otherwise continue.

## Battery budget (design rule)

| State | What runs | Cost |
|-------|-----------|------|
| On battery | Nothing scheduled. Screen on/off and plug-in broadcasts write one row each under a ≤ 5 s wake lock | ≈ 0 |
| Charging | Partial wake lock + sample every 5 s / 30 s | paid by the charger |
| Charging finished (full / cap) | Sampling and wake lock stop; waits for unplug | ≈ 0 |
| Daily | One WorkManager job, **only while charging** (storage/thermal snapshot) | paid by the charger |
| Heavy checks | Only after a tap, time-limited, abort at 42 °C | user-initiated |

The README's 15-minute background sweep was replaced: it would wake the phone ~96 times a day.
Screen-on vs screen-off drain is computed from the event log (charge counter at each transition), so
no polling is needed. The app has **no INTERNET permission** at all.

## Hardware quirks handled

- `BATTERY_PROPERTY_CURRENT_NOW` is µA on most phones but mA or sign-inverted on some:
  `CurrentNormalizer` learns both from readings whose direction is known (charging below 90 % /
  discharging), stops learning once settled, and Settings can override.
- Voltage in volts instead of mV, charge counter in mAh instead of µAh: rescaled.
- Unsupported values are stored as `null` and shown as "—", never invented.
- Power is measured **at the battery** (V × I), not at the wall; the UI says so.
- Chargers can't be identified by Android (only AC/USB/wireless), so the user names them and tags
  sessions; comparisons use the 20–60 % band so different start levels compare fairly.

## Testing strategy

| Level | Where | What |
|-------|-------|------|
| JVM unit | `app/src/test/…/domain` | normaliser, stats, drain, health, comparison |
| Robolectric | `app/src/test/…/engine, data, ui` | SessionEngine on in-memory Room, DAO queries, screen rendering |
| Instrumented | `app/src/androidTest` | tabs open on a device, battery APIs return sane values |
| Device scripts | `testing/scripts` | simulated plug/unplug via `dumpsys battery`, wake-lock checks via `dumpsys power`, reboot recovery, battery budget via `batterystats` |
