package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HeartEngineTest {
    private val today = LocalDate.of(2026, 12, 3)

    /** Pattern oldest first ending yesterday: G beat, R missed, P paused; today pending unless [logged]. */
    private fun facts(
        pattern: String,
        logged: Boolean = false,
        sources: Map<Int, String> = emptyMap(),
        revived: Set<Int> = emptySet(),
        length: Int? = 66,
        heartStartIdx: Int? = null,
    ): HeartFacts {
        val start = today.minusDays(pattern.length.toLong())
        val logs = ArrayList<BeatLog>()
        val paused = HashSet<LocalDate>()
        pattern.forEachIndexed { i, c ->
            val d = start.plusDays(i.toLong())
            if (c == 'G') logs += BeatLog(d, source = sources[i] ?: BeatLog.SOURCE_TAP)
            if (c == 'P') paused += d
        }
        if (logged) logs += BeatLog(today, source = sources[pattern.length] ?: BeatLog.SOURCE_TAP)
        return HeartFacts(
            start = start,
            logs = logs,
            today = today,
            revived = revived.map { start.plusDays(it.toLong()) }.toSet(),
            paused = paused,
            heartStart = heartStartIdx?.let { start.plusDays(it.toLong()) },
            lengthDays = length,
        )
    }

    private fun report(pattern: String, logged: Boolean = false, sources: Map<Int, String> = emptyMap(), revived: Set<Int> = emptySet()) =
        HeartEngine.report(facts(pattern, logged, sources, revived))

    @Test fun firstDayIsSteadyWithNoRitual() {
        val r = report("")
        assertEquals(0, r.gap)
        assertEquals(ComebackTier.NONE, r.tier)
        assertEquals(HeartLabel.STEADY, r.label)
        assertEquals("Day 1 of 66", r.dayLine)
    }

    @Test fun noRitualBeforeTheFirstEverBeat() {
        val r = report("RRRRR")
        assertEquals(0, r.gap)
        assertEquals(ComebackTier.NONE, r.tier)
    }

    @Test fun ladderFollowsTheGap() {
        assertEquals(ComebackTier.NONE, report("GGG").tier)
        assertEquals(ComebackTier.ONE_DAY, report("GGGR").tier)
        assertEquals(HeartLabel.FAINT, report("GGGR").label)
        assertEquals(ComebackTier.SHORT, report("GGGRR").tier)
        assertEquals(ComebackTier.SHORT, report("GGGRRR").tier)
        assertEquals(ComebackTier.MID, report("GGGRRRR").tier)
        assertEquals(HeartLabel.QUIET, report("GGGRRRR").label)
        assertEquals(ComebackTier.MID, report("GGGRRRRR").tier)
        assertEquals(ComebackTier.LONG, report("GGGRRRRRR").tier)
        assertEquals(ComebackTier.LONG, report("GGGRRRRRRR").tier)
        assertEquals(ComebackTier.EMBER, report("GGGRRRRRRRR").tier)
    }

    @Test fun pausedDaysAreNotMisses() {
        val r = report("GGGPPPR")
        assertEquals(1, r.gap)
        val p = report("GGGPPP")
        assertEquals(0, p.gap)
        assertEquals(3, p.streak)
        assertEquals(ComebackTier.NONE, p.tier)
        assertEquals(69, r.effectiveLength) // end date moves back by the 3 paused days
    }

    @Test fun strongAfterSevenInARow() {
        assertEquals(HeartLabel.STEADY, report("GGGGGG").label)
        assertEquals(HeartLabel.STRONG, report("GGGGGGG").label)
    }

    @Test fun cprCoversAWholeGapOnly() {
        // 7 beats earn 1 CPR: a 1-day gap is covered, a 2-day gap is not.
        val one = report("GGGGGGGR")
        assertEquals(1, one.cprHeld)
        assertEquals(listOf(today.minusDays(1)), one.autoSpend)
        assertEquals(ComebackTier.NONE, one.tier)
        val two = report("GGGGGGGRR")
        assertTrue(two.autoSpend.isEmpty())
        assertEquals(ComebackTier.SHORT, two.tier)
        // 14 beats: 2 CPR cover 2 days.
        val r = report("GGGGGGGGGGGGGGRR")
        assertEquals(2, r.autoSpend.size)
    }

    @Test fun savedDaysBridgeTheStreak() {
        val r = report("GGGGGGGR", revived = setOf(7))
        assertEquals(0, r.gap)
        assertEquals(0, r.cprHeld)
        assertEquals(7, r.streak)
        assertEquals(ComebackTier.NONE, r.tier)
    }

    @Test fun neverAutoSpendForEightPlus() {
        val r = report("G".repeat(21) + "RRRRRRRR")
        assertEquals(3, r.cprHeld)
        assertTrue(r.autoSpend.isEmpty())
        assertEquals(ComebackTier.EMBER, r.tier)
    }

    @Test fun recoveringForThreePacemakerDays() {
        // Breathe logged on day index 9 after a 6-day gap.
        val src = mapOf(9 to "breathe")
        val p0 = "GGGRRRRRRG"
        val r0 = report(p0, sources = src)
        assertEquals(HeartLabel.RECOVERING, r0.label)
        assertEquals(3, r0.recoveringLeft)
        assertTrue(r0.pacemakerToday)
        val r1 = report(p0 + "G", sources = src)
        assertEquals(2, r1.recoveringLeft)
        val r2 = report(p0 + "GG", sources = src)
        assertEquals(1, r2.recoveringLeft)
        // Logging the third Pacemaker day settles to Steady.
        val r3 = report(p0 + "GG", logged = true, sources = src)
        assertEquals(HeartLabel.STEADY, r3.label)
        val r4 = report(p0 + "GGG", sources = src)
        assertEquals(0, r4.recoveringLeft)
        assertFalse(r4.pacemakerToday)
    }

    @Test fun ritualDayItselfReadsRecoveringOnceLogged() {
        val r = report("GGGRRRRRR", logged = true, sources = mapOf(9 to "lantern"))
        assertEquals(HeartLabel.RECOVERING, r.label)
    }

    @Test fun aMissDuringRecoveringRestartsTheLadder() {
        val r = report("GGGRRRRRRGRR", sources = mapOf(9 to "breathe"))
        assertEquals(0, r.recoveringLeft)
        assertEquals(ComebackTier.SHORT, r.tier)
    }

    @Test fun emberKeepsTheDayCountAndShowsTheGap() {
        // An older stored heart start is ignored: the count carries on.
        val f = facts("GGGGRRRRRRRRR", logged = true, heartStartIdx = 13, sources = mapOf(13 to "ember"))
        val r = HeartEngine.report(f)
        assertEquals(14, r.dayNumber)
        assertEquals(5, r.totalBeats)
        assertEquals(1, r.streak)
        assertEquals(HeartLabel.STEADY, r.label)
        assertEquals(9, HeartEngine.emberGap(r).size)
        val next = HeartEngine.report(f.copy(today = today.plusDays(1)))
        assertEquals(15, next.dayNumber)
        assertEquals(0, next.gap)
        assertEquals(ComebackTier.NONE, next.tier)
        assertEquals(9, HeartEngine.emberGap(next).size)
    }

    @Test fun endlessHasNoLastDay() {
        val r = HeartEngine.report(facts("G".repeat(400), length = null))
        assertNull(r.effectiveLength)
        assertEquals("Day 401", r.dayLine)
        assertFalse(r.isLastDay)
    }

    @Test fun lastDayAndAnniversary() {
        assertTrue(HeartEngine.report(facts("G".repeat(20), length = 21)).isLastDay)
        assertTrue(HeartEngine.report(facts("G".repeat(365), length = null)).isAnniversary)
    }

    @Test fun lapsFor66Days() {
        assertEquals(LapLayout(0, 1, 30, 0), HabitLength.lap(1, 66))
        assertEquals(LapLayout(0, 1, 30, 29), HabitLength.lap(30, 66))
        assertEquals(LapLayout(1, 31, 30, 0), HabitLength.lap(31, 66))
        assertEquals(LapLayout(2, 61, 6, 5), HabitLength.lap(66, 66))
        // After the last day the rings carry on in 30s.
        assertEquals(LapLayout(3, 67, 30, 0), HabitLength.lap(67, 66))
    }

    @Test fun shortHabitIsOneRing() {
        assertEquals(LapLayout(0, 1, 21, 20), HabitLength.lap(21, 21))
        assertEquals(LapLayout(0, 1, 7, 3), HabitLength.lap(4, 7))
    }

    @Test fun ringDaysAndFinishedLaps() {
        val r = HeartEngine.report(facts("G".repeat(64), length = 66))
        assertEquals(65, r.dayNumber)
        assertEquals(5, HeartEngine.ringDays(r).size)
        val laps = HeartEngine.finishedLaps(r)
        assertEquals(2, laps.size)
        assertEquals(30, laps[0].size)
    }

    @Test fun lengthValidation() {
        assertNull(HabitLength.validate(null, 400))
        assertNotEquals(null, HabitLength.validate(5, 1))
        assertNotEquals(null, HabitLength.validate(21, 30))
        assertNull(HabitLength.validate(66, 30))
    }

    @Test fun lubDubAndFullCircle() {
        assertTrue(HeartEngine.lubDubToday(report("GGGGGG", logged = true)))
        assertFalse(HeartEngine.lubDubToday(report("GGGGG", logged = true)))
        assertTrue(HeartEngine.fullCircleToday(report("G".repeat(29), logged = true)))
        assertFalse(HeartEngine.fullCircleToday(report("G".repeat(14) + "R" + "G".repeat(14), logged = true)))
    }

    @Test fun ritualPickIsStableAndAvoidsTheLastOne() {
        val seed = Seed.day(1L, today)
        val a = RitualPicker.pick(ComebackTier.SHORT, false, seed, null)
        assertEquals(a, RitualPicker.pick(ComebackTier.SHORT, false, seed, null))
        for (s in 0L until 200L) {
            val p = RitualPicker.pick(ComebackTier.SHORT, false, s, Ritual.PLUCK)
            assertNotEquals(Ritual.PLUCK, p)
            assertEquals(ComebackTier.SHORT, p!!.tier)
        }
        assertEquals(Ritual.EMBER, RitualPicker.pick(ComebackTier.EMBER, false, seed, Ritual.EMBER))
        assertNull(RitualPicker.pick(ComebackTier.ONE_DAY, false, seed, null))
        assertEquals(Ritual.PACEMAKER, RitualPicker.pick(ComebackTier.NONE, true, seed, null))
        assertNull(RitualPicker.pick(ComebackTier.NONE, false, seed, null))
    }

    @Test fun cprMomentNeverTwiceInARowUnlessChosen() {
        for (s in 0L until 100L) assertNotEquals(CprMoment.KINTSUGI, RitualPicker.moment(null, s, CprMoment.KINTSUGI))
        assertEquals(CprMoment.KINTSUGI, RitualPicker.moment(CprMoment.KINTSUGI, 3L, CprMoment.KINTSUGI))
    }

    @Test fun automaticity() {
        assertTrue(Automaticity.isCheckDay(21))
        assertTrue(Automaticity.isCheckDay(66))
        assertTrue(Automaticity.isCheckDay(96))
        assertFalse(Automaticity.isCheckDay(67))
        assertEquals(4.5f, Automaticity.score(listOf(3, 4, 5, 6)), 0.001f)
        assertTrue(Automaticity.reminderToday(null, 5))
        assertTrue(Automaticity.reminderToday(6.5f, 9))
        assertFalse(Automaticity.reminderToday(6.5f, 10))
    }

    @Test fun reminderGapSchedule() {
        val on = (0..31).filter { ReminderPlan.remindOnGapDay(it) }
        assertEquals(listOf(0, 1, 2, 3, 7, 14, 30), on)
    }
}
