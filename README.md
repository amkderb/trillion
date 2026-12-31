# Trillion Counter

A stopwatch-style counter that counts 1, 2, 3 ... up to 1,000,000,000,000 at one integer per second. Built for Ace (com.ace.trillion), Android 8+, no Play Store, debug APK signed with a fixed key so updates install over the old app.

## What it does

- Start / Pause / Reset. While running it counts one integer per second; pause freezes it; reset goes back to 0.
- The number is computed from the clock (anchor count + elapsed time since the anchor), never by ticking a variable, so it cannot drift over long runs.
- **Works when the phone is off.** The start timestamp and paused state are saved locally (SharedPreferences). When the phone is powered off the counter can't tick, so the moment the app is opened again it catches up from the clock, even after a reboot. A banner shows how much it caught up while away.
- **Clock-change proof.** While the phone is on, progress is measured with `SystemClock.elapsedRealtime()` (monotonic, immune to manual clock changes) alongside the boot count (`Settings.Global.BOOT_COUNT`). After a reboot, where the monotonic clock resets, it measures the off period with wall time (`System.currentTimeMillis()`); a backwards clock change never loses count, and a forward change is capped.
- Screen: big exact integer with commas, compact form (e.g. 12.3B), progress bar to 1 trillion, percent of 1,000,000,000,000, and ETA at 1/s.
- Dark high-contrast Solo Leveling "System" style panel: ink/navy, glowing cyan brackets, gold accents.
- Settings dialog explains the catch-up behaviour and clock handling.

## Build

GitHub Actions (`.github/workflows/build.yml`): JDK 17, Gradle 8.9, AGP 8.7.3, Kotlin 1.9.24, Compose BOM 2024.09.03. Runs `gradle testDebugUnitTest` then `gradle assembleDebug`, signs with `trillion.p12` (created automatically on first run), publishes `trillion-arm64-<sha>.apk`, `trillion-arm32-<sha>.apk`, `trillion-<sha>.apk` and `trillion.apk` to the `latest` release.

## Files

- `app/src/main/java/com/ace/trillion/MainActivity.kt` — UI, store, counter math
- `app/src/test/java/com/ace/trillion/CounterMathTest.kt` — unit tests for catch-up, reboot, clock changes, formatting
