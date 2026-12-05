# Overnight build log (3 Dec 2026)

Branch `claude/project-thread-2c18h5`, stacked on PR #4 (the heart). Not merged anywhere; one draft PR to main.
Source of truth: the Heartbeat development guide (Claude Doc) and the screen tree.

## Rules for whoever continues
- Core logic in `:core` with unit tests first (`./gradlew -Plocal=true :core:test` works in the cloud).
- The Android app only compiles on GitHub Actions; read errors from check-run annotations.
- Commit and push after every green step.
- Don't guess open design calls (see "Open" below); use the default and list it.

## Steps
1. [x] Core: HeartEngine (gap, ladder tier, badge, CPR auto-spend, Recovering, Ember heart start, paused days,
   habit length and laps), RitualPicker, Seed, PulseEngine (6 characters x 5 landings, sliding values),
   Automaticity (SRBAI), ReminderPlan. Tests: HeartEngineTest, PulseEngineTest.
2. [x] Data (Room v2 + migration test, prefs, AppClock) + theme (Amber/Neon, dark/light/system) + Orbit home
   (header, cue, heart badge with CPR dots, hairline thread, trimmed Relay A, daily pulse, tree rings).
3. [x] Developer mode: `src/debug` only (release gets NoDevTools). Settings > tap version 7 times. Separate test DB
   and prefs; clock shift; fill-history patterns; pulse/ritual/moment overrides; look; comments with screenshot +
   markup + note; Export report zip (share sheet).
4. [x] Ritual host (story card, ?, Just log today, tap-instead-of-hold, replay) + 9 rituals; CPR moments layer.
5. [x] Moments (lub-dub, full circle, habit check, Full heart), Settings, Appearance, Comeback, History, Stats,
   first-run with cue / smallest / why / How long.
6. [x] Widgets: Dots (30 days clockwise from 6, today glowing) and Big number (count + 7-day heartbeat line); follow palette + light/dark.

## Open (not guessed)
- Panel item 9: Shock paddles look and the name "CPR": built as specced, name kept.
- Day signatures on home: not drawn (designer recommended removing; awaiting venkat).
- Final sounds: picker not finalized; app ships silent (Sound switch hidden).
- Day boundary 3 am vs midnight: midnight kept.

## Verification pass (3 Dec, 3 to 4 AM ET)
7. [x] Robolectric end-to-end flow tests (`app/src/test/.../flow/FlowTest.kt`), dev report export test, migration test.
8. [x] CI `emulator` job: Android 14 emulator walk of the APK (`.github/scripts/emulator_walk.py`), screenshots in the release's `emulator.zip`.
9. [x] Self-review against the guide; fixes: reminders follow the heart and gap days, widget opens the ritual on a ritual day, intro before ritual card, early-release hint, Stats CPR used, wrapping fixes.
Report: https://claude.ai/artifact/TRDxbUAT3ma7nUB2q2g9Lt
