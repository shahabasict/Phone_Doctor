# T09 — Signed release APK

**Goal:** a signed, shrunk (R8) release build that installs and runs, with no internet permission.

Phone: USB, unlocked.

```bash
./testing/scripts/t09_release.sh
```

What it does: creates a signing key in `~/.phonedoctor/` (first time only), builds `assembleRelease`,
verifies the signature, confirms there is **no** INTERNET permission, **uninstalls the debug build**
(its data is lost — expected), installs the release build, taps "Enable monitor" and checks it runs.

Expected: all PASS. Tell the user:
- The APK is at `app/build/outputs/apk/release/app-release.apk`.
- **Back up `~/.phonedoctor/`** (keystore + passwords). Future updates must be signed with the same key.

If the release app crashes at start but debug did not, R8 shrinking removed something:
1. `./testing/scripts/collect_logs.sh` and note the crash line.
2. Allowed fix: in `app/build.gradle.kts`, under `release {`, set `isMinifyEnabled = false` and `isShrinkResources = false`.
3. Re-run this script. Record the change.

The uninstall also removed the battery setting. **Do `00_SETUP.md` section E again now**, before the
manual run below and before T10. Record its verify output in the result.

Then do a quick manual run on the release build: plug in a charger for 2 minutes, unplug, and check the
session appears in the Charging tab.

Write `testing/results/T09_result.md`.
