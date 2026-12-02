# The heart (V1.1 concept, from venkat's phone test, 2026-12-02)

venkat: "the app should convey that the habit has a heart and your daily check-in keeps it alive; the missed
line makes it flat, meaning it's going to die, but say optimistically that you make it alive again by
resuming; continuing a 7-day streak gives you the option to earn a life to unfreeze your heart, like CPR.
With minimal info we need to indicate it."

## Rules (computed from logs, never stored as totals)
- **Heart states** (`HeartState`):
  - `BEATING` – today is logged.
  - `WAITING` – today not logged yet and the last past day was a beat (or it is day 1). Calm, inviting.
  - `FLATLINE` – today not logged yet and the last past day was skipped. The line is flat; the copy is
    optimistic: one beat brings it back.
- **CPR (lives)**: every 7th consecutive beat in a streak (7, 14, 21, …) earns 1 CPR. At most 3 banked.
  A CPR can be spent on a skipped past day: that day becomes `DayKind.REVIVED` – it does NOT count as a done
  day (hit rate and total beats stay honest) but it BRIDGES the streak (the streak continues through it, and
  beat heights keep growing as if unbroken). CPR availability is computed by walking the journey in order:
  earn at each 7th beat, spend at each revived day (a revived day is only valid if a CPR was available at
  that point; otherwise it is treated as SKIPPED).
- "Fix a missed day" stays as is (for "I did it but forgot to log"); CPR is for "I really missed it".
- Stored: the set of revived dates (DataStore string set of epoch days – no Room migration).

## Look and words (minimal)
- A small heart glyph in the Orbit header, beating softly when BEATING, steady when WAITING, grey/flat with
  a tiny flat line when FLATLINE. Next to it, up to 3 small dots = banked CPRs (filled accent) – no text.
- Status line under the count:
  - BEATING: "Heart beating · streak N"
  - WAITING: "Today's beat keeps it alive" (day 1: "Your first beat is waiting")
  - FLATLINE: "Flatlined · one beat brings it back"
- Revived days on the ring: a small beat in the CPR colour (highlight) with a tiny "+" shock mark, so it reads
  as revived, not done.
- Tap a skipped beat → sheet with two choices: "I did it – mark done" and "Use CPR to revive (N left)"
  (disabled with "Earn one with a 7-day streak" when none).
- When a CPR is earned (7th beat lands) the check-in adds a brief extra flash on the heart and one dot fills.
