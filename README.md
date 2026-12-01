# Heartbeat habit tracker (proof of concept)

One habit, tracked as a heartbeat: every done day is a beat, every missed day is a skipped beat.
Android, Kotlin + Jetpack Compose. Design reference: `docs/orbit-prototype.html` (Relay A: Orbit).

## Modules
- `core` – plain Kotlin: heartbeat rules, streaks, stats, ring geometry. Unit tested on the JVM.
- `app` – Android app (Compose UI, Room, DataStore, WorkManager reminder, Glance widget).

## Build
- Full build (needs Android SDK): `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug`
- Core only (no Android SDK): `./gradlew -Plocal=true :core:test`
- CI (`.github/workflows/android.yml`) builds every push and publishes the debug APK as a pre-release named `poc-<branch>`.
