#!/usr/bin/env bash
# T01: clean build + all JVM unit tests (no phone needed).
source "$(dirname "$0")/lib.sh"

step "Build debug APK and run unit tests"
if gradlew clean testDebugUnitTest assembleDebug > "$OUT/logs/t01_gradle.txt" 2>&1; then
    pass "gradle build + unit tests succeeded"
else
    fail "gradle failed: read the end of testing/out/logs/t01_gradle.txt"
    tail -40 "$OUT/logs/t01_gradle.txt"
fi

step "Unit test counts"
R="$ROOT/app/build/test-results/testDebugUnitTest"
if ls "$R"/*.xml >/dev/null 2>&1; then
    tests=$(grep -ho 'tests="[0-9]*"' "$R"/*.xml | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}')
    failures=$(grep -ho 'failures="[0-9]*"' "$R"/*.xml | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}')
    errors=$(grep -ho 'errors="[0-9]*"' "$R"/*.xml | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}')
    info "tests=$tests failures=$failures errors=$errors (expected: 41 tests, 0 failures)"
    if [ "$failures" = "0" ] && [ "$errors" = "0" ] && [ "$tests" -ge 41 ]; then pass "all unit tests passed"; else fail "unit test failures"; fi
else
    fail "no unit test results found"
fi

step "APK"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [ -f "$APK" ]; then pass "debug APK built: app/build/outputs/apk/debug/app-debug.apk"; else fail "debug APK missing"; fi
summary
