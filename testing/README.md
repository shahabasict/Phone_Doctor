# Phone Doctor — device test kit (START HERE)

You are the **test agent**. The app is already written, compiled and unit-tested. Your job is to
verify it on the user's **Samsung Galaxy S24 Ultra** from this Mac, fix small problems if needed,
and produce a signed release APK. There is no one to ask afterwards: these files are your instructions.

## Golden rules
1. **Read one test file at a time.** Don't read the app source unless a test fails and you need to fix it.
   Use `testing/CODE_MAP.md` to find the right file.
2. **Run commands from the repository root** (the folder containing `gradlew`).
3. Scripts print `PASS` / `FAIL` / `WARN` lines and end with `RESULT: x passed, y failed, z warnings`.
   Copy that summary into your result file.
4. Some steps need the user (plug a charger, listen, touch the screen). Tell the user exactly what to do,
   in short numbered steps, and wait for them to confirm.
5. After each test, write `testing/results/TNN_result.md` from `testing/RESULT_TEMPLATE.md`.
6. Commit after each test: `git add -A && git commit -m "test: TNN results"`. Do not push unless the user asks.

## Order
| # | File | Needs user? | Time |
|---|------|-------------|------|
| 0 | `00_SETUP.md` — install tools, connect phone | yes (phone settings) | 20 min |
| 1 | `tests/T01_build.md` — build + unit tests | no | 5 min |
| 2 | `tests/T02_install.md` — on-device tests, install | no | 5 min |
| 3 | `tests/T03_power_sim.md` — charging engine (simulated) | no | 3 min |
| 4 | `tests/T04_ui_tour.md` — every screen + screenshots | unlock phone | 5 min |
| 5 | `tests/T05_checks_part1.md` — battery, audio, buttons, ports | yes | 15 min |
| 6 | `tests/T06_checks_part2.md` — storage, thermal, GPS, display, touch, sensors | yes | 15 min |
| 7 | `tests/T07_real_charging.md` — real chargers | yes | 45 min |
| 8 | `tests/T08_reboot.md` — restart after reboot | unlock phone | 5 min |
| 9 | `tests/T09_release.md` — signed release APK | unlock phone | 10 min |
| 10 | `tests/T10_battery_budget.md` — background drain (overnight) | yes (unplug) | 2 h+ |

Finish with `testing/results/SUMMARY.md` (format at the end of T10).

## When something fails
1. Look it up in `testing/KNOWN_ISSUES.md` first. Many failures have a listed fix.
2. Collect evidence: `./testing/scripts/collect_logs.sh`.
3. You MAY fix a real bug if the fix is small and local (a null check, a try/catch, a wrong
   condition, a UI glitch). You must NOT: change the package name, change database entities, remove
   features, add internet access, or add new background timers (see "Battery rules" in CODE_MAP.md).
4. After any code change: `./testing/scripts/t01_build.sh` must pass, then re-run the failing test.
5. If a fix doesn't work after 3 attempts, undo it (`git checkout -- <file>`), mark the issue OPEN in
   the result file with the log path, and continue with the next test.
6. Record every code change in the result file (file, what, why).
