package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Pattern per day from start, last char is today:
 * G = logged, . = missed, R = missed + revive requested, - = today pending (last char only).
 */
class HeartRulesTest {
    private val start = LocalDate.of(2026, 11, 2) // a Monday

    private fun walk(pattern: String): List<Day> {
        val logs = ArrayList<BeatLog>()
        val revived = HashSet<LocalDate>()
        pattern.forEachIndexed { i, c ->
            val d = start.plusDays(i.toLong())
            when (c) {
                'G' -> logs += BeatLog(d)
                'R' -> revived += d
            }
        }
        return Heartbeat.days(start, logs, start.plusDays((pattern.length - 1).toLong()), revived)
    }

    private fun kinds(days: List<Day>) = days.joinToString("") {
        when (it.kind) {
            DayKind.BEAT -> "G"; DayKind.SKIPPED -> "."; DayKind.PENDING -> "-"; DayKind.REVIVED -> "R"; DayKind.PAUSED -> "P"
        }
    }

    // ---- no revived days: nothing changes ----

    @Test fun withoutRevivedDaysTheWalkIsUnchanged() {
        val logs = listOf(0, 1, 2, 4, 5, 6, 7, 8, 9, 10).map { BeatLog(start.plusDays(it.toLong())) }
        val today = start.plusDays(11)
        assertEquals(Heartbeat.days(start, logs, today), Heartbeat.days(start, logs, today, emptySet()))
        assertEquals("GGG.GGGGGGG-", kinds(Heartbeat.days(start, logs, today)))
    }

    // ---- REVIVED validity ----

    @Test fun reviveWithoutBankedCprStaysSkipped() {
        assertEquals("GGG.GG-", kinds(walk("GGGRGG-")))
    }

    @Test fun reviveAfterSevenBeatsBridgesTheStreak() {
        val days = walk("GGGGGGGRG")
        assertEquals("GGGGGGGRG", kinds(days))
        val revived = days[7]
        assertEquals(0, revived.streakPosition)
        assertEquals(Heartbeat.REVIVED_HEIGHT, revived.height, 0f)
        assertEquals(null, revived.tier)
        // Next beat continues the streak: position 8, full-height growth as if unbroken.
        assertEquals(8, days[8].streakPosition)
        assertEquals(Heartbeat.beatHeight(8), days[8].height, 0f)
    }

    @Test fun secondReviveWithOnlyOneCprStaysSkippedAndBreaksTheStreak() {
        val days = walk("GGGGGGGRRG")
        assertEquals("GGGGGGGR.G", kinds(days))
        assertEquals(1, days[9].streakPosition)
    }

    @Test fun loggedDateWinsOverReviveAndSpendsNothing() {
        // Day 7 is both logged and (stale) revived: it is a beat; the CPR is still banked for day 8.
        val logs = (0..7).map { BeatLog(start.plusDays(it.toLong())) }
        val days = Heartbeat.days(start, logs, start.plusDays(9), setOf(start.plusDays(7), start.plusDays(8)))
        assertEquals("GGGGGGGGR-", kinds(days))
    }

    @Test fun todayIsNeverRevived() {
        val days = Heartbeat.days(start, (0..6).map { BeatLog(start.plusDays(it.toLong())) }, start.plusDays(7), setOf(start.plusDays(7)))
        assertEquals(DayKind.PENDING, days.last().kind)
        assertEquals(1, HeartRules.status(days).cprAvailable)
    }

    @Test fun cprsCountThroughBridges() {
        // 7 beats (CPR 1), revive (0), 6 beats -> positions 8..13, the 14th position earns again.
        val days = walk("GGGGGGGR" + "GGGGGGG")
        assertEquals(14, days.last().streakPosition)
        val st = HeartRules.status(days)
        assertEquals(1, st.cprAvailable)
        assertTrue(st.cprJustEarnedToday)
    }

    // ---- stats stay honest ----

    @Test fun revivedDayIsCountedButNotDoneAndDoesNotAddToTheStreak() {
        val s = StatsCalculator.compute(walk("GGGGGGGRG"))
        assertEquals(8, s.totalBeats)
        assertEquals(9, s.countedDays)
        assertEquals(8f / 9f, s.hitRate, 1e-6f)
        assertEquals(8, s.currentStreak)
        assertEquals(8, s.bestStreak)
        assertTrue(s.todayLogged)
        // Weekday of the revived day (start + 7 = Monday) counts it in the total, not as done.
        assertEquals(WeekdayStat(1, 2), s.byWeekday.getValue(DayOfWeek.MONDAY))
    }

    @Test fun revivedYesterdayKeepsCurrentStreakWhileTodayPending() {
        val s = StatsCalculator.compute(walk("GGGGGGGR-"))
        assertEquals(7, s.currentStreak)
        assertEquals(7, s.totalBeats)
        assertEquals(8, s.countedDays)
    }

    // ---- bank ----

    @Test fun bankIsCappedAtThree() {
        val st = HeartRules.status(walk("G".repeat(28)))
        assertEquals(3, st.cprAvailable)
        assertFalse("28th beat earns nothing with a full bank", st.cprJustEarnedToday)
        assertEquals(7, st.nextCprIn)
    }

    @Test fun bankAfterSpendingOne() {
        assertEquals(1, HeartRules.status(walk("G".repeat(14) + "R" + "G")).cprAvailable)
    }

    @Test fun nextCprIn() {
        assertEquals(7, HeartRules.status(walk("-")).nextCprIn)
        assertEquals(4, HeartRules.status(walk("GGG-")).nextCprIn)
        assertEquals(1, HeartRules.status(walk("GGGGGG-")).nextCprIn)
        assertEquals(7, HeartRules.status(walk("GGGGGGG")).nextCprIn)
        assertEquals(6, HeartRules.status(walk("GGGGGGGRG-")).nextCprIn) // position 8 through the bridge
        assertEquals(7, HeartRules.status(walk("GGGG.-")).nextCprIn) // a skip resets
    }

    @Test fun cprJustEarnedToday() {
        assertTrue(HeartRules.status(walk("GGGGGGG")).cprJustEarnedToday)
        assertFalse(HeartRules.status(walk("GGGGGG-")).cprJustEarnedToday)
        assertFalse(HeartRules.status(walk("GGGGGGG-")).cprJustEarnedToday) // earned yesterday
        assertFalse(HeartRules.status(walk("GGGGGG")).cprJustEarnedToday)
    }

    // ---- states ----

    @Test fun heartStates() {
        assertEquals(HeartState.WAITING, HeartRules.status(emptyList()).state)
        assertEquals(HeartState.WAITING, HeartRules.status(walk("-")).state) // day 1
        assertEquals(HeartState.BEATING, HeartRules.status(walk("G")).state)
        assertEquals(HeartState.WAITING, HeartRules.status(walk("GG-")).state)
        assertEquals(HeartState.FLATLINE, HeartRules.status(walk("GG.-")).state)
        assertEquals(HeartState.BEATING, HeartRules.status(walk("GG.G")).state) // one beat brings it back
        assertEquals(HeartState.WAITING, HeartRules.status(walk("GGGGGGGR-")).state) // revived yesterday
        assertEquals(HeartState.FLATLINE, HeartRules.status(walk("GGGR-")).state) // invalid revive = skipped
    }

    // ---- canRevive ----

    @Test fun canReviveNeedsABankedCprAtThatPoint() {
        assertTrue(HeartRules.canRevive(start.plusDays(7), walk("GGGGGGG.G-")))
        // The CPR is earned only AFTER the skip: not available back then.
        assertFalse(HeartRules.canRevive(start.plusDays(2), walk("GG.GGGGGGG-")))
        assertFalse(HeartRules.canRevive(start.plusDays(6), walk("GGGGGG.G-")))
    }

    @Test fun canReviveOnlySkippedDays() {
        val days = walk("GGGGGGG.G-")
        assertFalse(HeartRules.canRevive(start.plusDays(1), days)) // a beat
        assertFalse(HeartRules.canRevive(start.plusDays(9), days)) // today
        assertFalse(HeartRules.canRevive(start.plusDays(30), days)) // not in the journey
        assertFalse(HeartRules.canRevive(start.minusDays(1), days))
        assertFalse(HeartRules.canRevive(start.plusDays(7), walk("GGGGGGGRG-"))) // already revived
    }

    @Test fun canReviveMustNotStarveALaterRevivedDay() {
        // Day 7 skipped, days 8-10 beats, day 11 already revived with the only CPR.
        val days = walk("GGGGGGG.GGGRG-")
        assertEquals(DayKind.REVIVED, days[11].kind)
        assertFalse(HeartRules.canRevive(start.plusDays(7), days))
    }

    @Test fun canReviveASecondDayWithTwoCprs() {
        val days = walk("G".repeat(14) + ".R" + "-")
        assertEquals(DayKind.REVIVED, days[15].kind)
        assertTrue(HeartRules.canRevive(start.plusDays(14), days))
    }

    // ---- snapshot + mini ring ----

    @Test fun snapshotCarriesRevivedAndHeart() {
        val logs = (0..6).map { BeatLog(start.plusDays(it.toLong())) }
        val snap = Journey.snapshot(start, logs, start.plusDays(8), revived = setOf(start.plusDays(7)))
        assertEquals(DayKind.REVIVED, snap.days[7].kind)
        assertEquals(HeartState.WAITING, snap.heart.state)
        assertEquals(0, snap.heart.cprAvailable)
        assertEquals(HeartRules.status(snap.days), snap.heart)
    }

    @Test fun miniRingDrawsRevivedAsSmallBeat() {
        val g = MiniRing.build(walk("GGGGGGGRG"), size = 200f, radius = 60f, amplitude = 30f)
        assertEquals(MiniRing.Kind.REVIVED, g.strokes[7].kind)
        assertEquals(MiniRing.Kind.BEAT, g.strokes[8].kind)
    }
}
