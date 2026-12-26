#!/usr/bin/env bash
# T09: signed, R8-shrunk release build -> verify -> install on the phone.
# The signing key lives OUTSIDE the repo in ~/.phonedoctor (back it up: app updates need the same key).
source "$(dirname "$0")/lib.sh"
pick_device
KDIR="$HOME/.phonedoctor"; KS="$KDIR/release.jks"
mkdir -p "$KDIR"

step "Signing key"
if [ ! -f "$KS" ]; then
    PW=$(openssl rand -hex 16)
    keytool -genkeypair -keystore "$KS" -storepass "$PW" -keypass "$PW" -alias phonedoctor \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Phone Doctor" >/dev/null 2>&1
    printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=phonedoctor\nkeyPassword=%s\n' "$KS" "$PW" "$PW" > "$KDIR/keystore.properties"
    info "created $KS (tell the user to back up ~/.phonedoctor)"
fi
cp "$KDIR/keystore.properties" "$ROOT/keystore.properties" # git-ignored
pass "signing config ready"

step "Build release"
if gradlew assembleRelease > "$OUT/logs/t09_release.txt" 2>&1; then pass "release build succeeded"; else fail "release build failed: see testing/out/logs/t09_release.txt"; tail -30 "$OUT/logs/t09_release.txt"; summary; exit 1; fi
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
BT=$(ls -d "${ANDROID_HOME:?set ANDROID_HOME}"/build-tools/* | sort | tail -1)
if "$BT/apksigner" verify "$APK" >/dev/null 2>&1; then pass "APK signature verifies"; else fail "APK not signed correctly"; fi
if "$BT/aapt2" dump permissions "$APK" | grep -q "android.permission.INTERNET"; then fail "INTERNET permission present (must not be)"; else pass "no INTERNET permission (offline by design)"; fi
info "size: $(du -h "$APK" | cut -f1)  sha256: $(shasum -a 256 "$APK" | cut -d' ' -f1)"

step "Install (removes the debug build and its data: signatures differ)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
if adb install "$APK" | grep -q Success; then pass "release installed"; else fail "install failed"; fi
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

step "Smoke test (phone must be unlocked)"
clear_logs
adb shell am start -n "$PKG/.MainActivity" >/dev/null; sleep 3
if command -v python3 >/dev/null 2>&1 && ui tap enable_monitor >/dev/null; then
    if wait_for_log "^monitor_start " 15 || service_running; then pass "monitor enabled and running"; else fail "monitor did not start"; fi
else
    warn "could not tap 'Enable monitor': ask the user to tap it on the Home screen"
fi
sleep 2
if app_running; then pass "release app running"; else fail "release app not running"; fi
check_no_crash
info "Release APK: app/build/outputs/apk/release/app-release.apk"
summary
