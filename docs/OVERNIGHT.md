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
2. [ ] Data + theme + Orbit home (new header, badge, thread, trimmed Relay A, daily pulse).
3. [ ] Developer mode (debug source set only).
4. [ ] Ritual host + rituals + CPR moments.
5. [ ] Moments, Settings screens, History, Stats.
6. [ ] Widgets.

## Open (not guessed)
- Panel item 9: Shock paddles look and the name "CPR": built as specced, name kept.
- Day signatures on home: not drawn (designer recommended removing; awaiting venkat).
- Final sounds: picker not finalized; app ships silent (Sound switch hidden).
- Day boundary 3 am vs midnight: midnight kept.
