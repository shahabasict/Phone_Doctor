# T01 — Build and unit tests (no phone needed)

**Goal:** the project builds on this Mac and all 41 JVM tests pass.

```bash
./testing/scripts/t01_build.sh
```

Expected: `RESULT: 3 passed, 0 failed`, "tests=41 failures=0 errors=0" (or more tests).

The first run downloads Gradle and dependencies (several minutes). Robolectric also downloads an
Android runtime jar (~100 MB) the first time the tests run.

If it fails:
- `SDK location not found` → `echo "sdk.dir=$ANDROID_HOME" > local.properties`
- `Unsupported class file major version` / Java errors → `java -version` must be 17; fix `JAVA_HOME`.
- `permission denied: ./gradlew` → `chmod +x gradlew`
- A unit test fails → this is a real bug report. Open `app/build/reports/tests/testDebugUnitTest/index.html`,
  record the test name and message in the result file. Do not edit tests to make them pass.

Write `testing/results/T01_result.md`.
