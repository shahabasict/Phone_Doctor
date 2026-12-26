# T08 — Monitor restarts after a reboot

**Goal:** after the phone restarts, the charging monitor comes back without opening the app.

Phone on USB (or wireless; wireless reconnects may need `adb connect` again after reboot — USB is easier).

```bash
./testing/scripts/t08_reboot.sh
```

When the script prints "ASK THE USER TO UNLOCK THE PHONE NOW", ask the user to unlock it
(Android only tells apps the phone booted after the first unlock).

Expected: `monitor restarted after reboot`. The silent Phone Doctor notification reappears.

If it fails on Samsung: Settings › Apps › Phone Doctor › Battery › **Unrestricted**, and make sure
the app is not in Settings › Battery › Background usage limits › Sleeping/Deep sleeping apps. Re-run and
record whether that fixed it (that's a device policy, not a code bug).

Write `testing/results/T08_result.md`.
