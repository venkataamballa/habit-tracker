# Heartbeat habit tracker – V1 build brief

Source: venkat's V1 plan + design canvas board "Relay A: Orbit" (prototype source: `docs/orbit-prototype.html`).

## Concept
The streak is a heartbeat. Every done day is a beat (a spike pointing OUT of a ring); every missed past
day is a skipped beat (a short flat ice-blue arc). Today, not yet logged, is a dotted gap with a slowly
blinking dot. Quality bar: cool, easy on the eyes, rewarding, uncluttered. Dark theme only.

## Scope (V1)
One habit, 365-day journey. Screens: First run (name, start date, reminder time) · Orbit home ·
Stats · Fix a day · Settings (name, reminder time, restart journey) · 2x2 home-screen widget · daily reminder.
Everything stored on the phone (Room for logs/habit, DataStore for small settings is optional).

## Heartbeat rules (implemented in `core/`, `app.heartbeat.core.Heartbeat`)
- Beat height grows over streak positions 1..7 (0.35 → 1.0 of full height), then caps.
- Position 30+: ring glows brighter, 30th beat gets a small marker. Position 100+: each beat gains a second,
  smaller echo spike (see `Tier`, `milestone`).
- After a miss the next streak starts small again. A missed day fixed later becomes a normal beat and
  streaks/heights are recalculated (always computed from logs, never stored). Fixed beats get a small dot
  so the record stays honest.
- The ring shows the most recent 30 days (`Heartbeat.RING_DAYS`): a short arc on day 1, closes on day 30,
  then drops the oldest day. The big count in the middle is the total beats in the whole journey.
- Hit rate counts today only once it is logged.

## Orbit screen (390x844 reference frame from the prototype)
Header: habit name (16sp/600) left, "Day N of 365" (13sp, secondary) right, settings icon.
Ring: centre (195, 404), radius 130, spike amplitude 54 at full height, slots run CLOCKWISE starting at
6 o'clock (bottom). Beat shape keypoints K (fraction of slot, outward fraction of amplitude):
(0.28,0) (0.34,0.14) (0.40,0) (0.45,-0.14) (0.50,1) (0.56,-0.28) (0.61,0) (0.72,0.22) (0.83,0) (1,0).
Echo beat (100+): (0.22,0) (0.28,0.12) (0.33,0) (0.37,-0.12) (0.41,1) (0.46,-0.25) (0.50,0) (0.55,0.6) (0.59,-0.14) (0.63,0) (0.74,0.2) (0.85,0) (1,0).
A dotted "stem" runs from the button (y=730) up to the bottom of the ring.
Centre: count 108–128sp weight 800, "beats logged" 15sp, status line 13sp
("Today is waiting" secondary / "Full circle · streak N" accent).
Button: 58dp tall pill at the bottom, "Log today's beat" (accent bg, onAccent text, gentle lub-dub glow pulse
when idle); after logging "Beat logged · undo" (surface bg, accent text, dim outline). Undo until midnight.

Check-in timeline (~3.8 s total): t=0 button press-in, charge runs up the stem (0.34 s) → charge laps the
ring relighting history from dim to accent (0.34→2.0 s) while the ring "breathes" (scale .968→1.04→1) →
t≈2.0 today's beat draws and lands with a stretch (scaleY 2.3→0.8→1.08→1) + flash of the whole ring +
warm radial glow at today's slot → t≈2.3 two light rings fall into the centre → t≈2.85 count rolls up by
one with a kick and a bloom → settled at 3.8 s: a soft light patrols the ring (7 s loop) and today's peak
pulses lub-dub. Double haptic tap (lub-dub) when today's beat lands. All motion off when the system
"remove animations" setting is on (animator duration scale == 0).

Fix a day: tap a skipped (ice-blue) arc → bottom sheet "Mark <date> as done?" → it becomes a beat with a
small dot; snackbar with Undo.

## Colours
`app/.../ui/theme/Palette.kt`. ALWAYS use `Accent.<role>`; never hard-code a colour. Amber now, neon green
is one line away. Font: system sans (Inter is optional later). Nothing smaller than 12sp. Buttons ≥ 48dp.
At most four groups per screen, generous space, no cards on Orbit.

## Tech (exact versions – see app/build.gradle.kts)
Kotlin 2.0.21, AGP 8.7.3, compileSdk 35, minSdk 26, Compose BOM 2024.12.01 (Compose 1.7.x, Material3 1.3.x),
Room 2.6.1 (KSP), DataStore 1.1.1, WorkManager 2.10.0, Glance appwidget 1.1.1, java.time (minSdk 26).

## Build constraints (important)
This cloud machine cannot reach Google Maven or the Android SDK, so the `app` module CANNOT be compiled
here. Only `./gradlew -Plocal=true :core:test` runs locally. The app is compiled by GitHub Actions after the
manager pushes. So: write conservative, well-known APIs for the exact versions above; double-check imports;
no experimental APIs unless opted in; keep Android-specific code thin. Put any pure logic (geometry,
date maths, formatting) in `core/` with JVM unit tests so it is verified locally.
Do NOT git commit or push – the manager does that.
