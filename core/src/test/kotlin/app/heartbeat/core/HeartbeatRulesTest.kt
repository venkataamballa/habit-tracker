package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Checks Heartbeat against the "Heartbeat rules" in docs/BRIEF.md (and the Orbit prototype),
 * not against the implementation.
 */
class HeartbeatRulesTest {

    private val start: LocalDate = LocalDate.of(2026, 3, 2) // a Monday
    private val eps = 0.001f

    /** Builds logs from a pattern: 'G' = logged, anything else = no log. Index 0 = [from]. */
    private fun logsFromPattern(pattern: String, from: LocalDate = start): List<BeatLog> =
        pattern.mapIndexedNotNull { i, c -> if (c == 'G') BeatLog(from.plusDays(i.toLong())) else null }

    private fun dayN(n: Int): LocalDate = start.plusDays((n - 1).toLong())

    // ---------------------------------------------------------------- beat height

    @Test
    fun beatHeight_position1_is035() {
        assertEquals(0.35f, Heartbeat.beatHeight(1), eps)
    }

    @Test
    fun beatHeight_position8AndBeyond_isFull() {
        for (p in listOf(8, 9, 15, 29, 30, 99, 100, 365, 1000)) {
            assertEquals("position $p", 1.0f, Heartbeat.beatHeight(p), eps)
        }
    }

    @Test
    fun beatHeight_neverExceedsFull() {
        for (p in 1..500) assertTrue("position $p", Heartbeat.beatHeight(p) <= 1.0f)
    }

    @Test
    fun beatHeight_growsStrictlyOverFirstPositions() {
        for (p in 2..8) {
            assertTrue(
                "height($p) must be > height(${p - 1})",
                Heartbeat.beatHeight(p) > Heartbeat.beatHeight(p - 1),
            )
        }
    }

    @Test
    fun beatHeight_isMonotonicNonDecreasing() {
        for (p in 2..400) assertTrue(Heartbeat.beatHeight(p) >= Heartbeat.beatHeight(p - 1))
    }

    @Test
    fun beatHeight_position7_isBelowFullAndAboveHalf() {
        val h = Heartbeat.beatHeight(7)
        assertTrue(h < 1.0f)
        assertTrue(h > 0.5f)
    }

    @Test
    fun beatHeight_matchesPrototypeFormula() {
        // prototype: amp(p) = 0.35 + 0.093 * min(p, 7), p is the 0-based streak index
        for (pos in 1..7) {
            assertEquals("position $pos", 0.35f + 0.093f * (pos - 1), Heartbeat.beatHeight(pos), eps)
        }
    }

    @Test
    fun beatHeight_nonPositive_isZero() {
        assertEquals(0f, Heartbeat.beatHeight(0), 0f)
        assertEquals(0f, Heartbeat.beatHeight(-3), 0f)
    }

    // ---------------------------------------------------------------- tiers & milestones

    @Test
    fun tier_boundaries() {
        assertNull(Heartbeat.tier(0))
        for (p in 1..7) assertEquals("p=$p", Tier.BUILDING, Heartbeat.tier(p))
        for (p in 8..29) assertEquals("p=$p", Tier.FULL, Heartbeat.tier(p))
        for (p in 30..99) assertEquals("p=$p", Tier.GLOW, Heartbeat.tier(p))
        for (p in listOf(100, 101, 199, 200, 365, 1000)) assertEquals("p=$p", Tier.ECHO, Heartbeat.tier(p))
    }

    @Test
    fun milestones_at7_30_andEvery100() {
        assertEquals(7, Heartbeat.milestone(7))
        assertEquals(30, Heartbeat.milestone(30))
        assertEquals(100, Heartbeat.milestone(100))
        assertEquals(200, Heartbeat.milestone(200))
        assertEquals(300, Heartbeat.milestone(300))
    }

    @Test
    fun noMilestoneOtherwise() {
        val milestones = setOf(7, 30, 100, 200, 300, 400)
        for (p in 0..400) {
            if (p !in milestones) assertNull("p=$p", Heartbeat.milestone(p))
        }
        // not every 7th or 30th
        assertNull(Heartbeat.milestone(14))
        assertNull(Heartbeat.milestone(60))
        assertNull(Heartbeat.milestone(150))
    }

    @Test
    fun days_carryTierAndMilestoneFromStreakPosition() {
        val today = dayN(35)
        val days = Heartbeat.days(start, logsFromPattern("G".repeat(35)), today)
        assertEquals(Tier.BUILDING, days[6].tier)
        assertEquals(7, days[6].milestone)
        assertEquals(Tier.FULL, days[7].tier)
        assertEquals(Tier.GLOW, days[29].tier)
        assertEquals(30, days[29].milestone)
        assertNull(days[30].milestone)
    }

    // ---------------------------------------------------------------- days(): kinds & streak positions

    @Test
    fun days_kindsForBeatSkippedPending() {
        val today = dayN(4)
        val days = Heartbeat.days(start, logsFromPattern("G.G"), today)
        assertEquals(listOf(DayKind.BEAT, DayKind.SKIPPED, DayKind.BEAT, DayKind.PENDING), days.map { it.kind })
        assertEquals(listOf(dayN(1), dayN(2), dayN(3), dayN(4)), days.map { it.date })
    }

    @Test
    fun days_skippedAndPendingHaveNoHeightOrPosition() {
        val days = Heartbeat.days(start, logsFromPattern("G."), dayN(3))
        for (d in days.drop(1)) {
            assertEquals(0, d.streakPosition)
            assertEquals(0f, d.height, 0f)
            assertNull(d.tier)
            assertNull(d.milestone)
            assertFalse(d.fixedLater)
        }
    }

    @Test
    fun days_missResetsNextStreakToSmall() {
        val days = Heartbeat.days(start, logsFromPattern("GGGGGGGGG.GG"), dayN(12))
        assertEquals((1..9).toList(), days.take(9).map { it.streakPosition })
        assertEquals(1.0f, days[8].height, eps)
        assertEquals(DayKind.SKIPPED, days[9].kind)
        assertEquals(1, days[10].streakPosition)
        assertEquals(0.35f, days[10].height, eps)
        assertEquals(2, days[11].streakPosition)
        assertEquals(Tier.BUILDING, days[10].tier)
    }

    @Test
    fun days_prototypePattern_positionsAndHeights() {
        // Prototype: S = 'GRGGGGGGGRGGGGRGRG' (18 days), day 18 is today.
        val s = "GRGGGGGGGRGGGGRGRG"
        val days = Heartbeat.days(start, logsFromPattern(s), dayN(18))
        val expected = listOf(1, 0, 1, 2, 3, 4, 5, 6, 7, 0, 1, 2, 3, 4, 0, 1, 0, 1)
        assertEquals(expected, days.map { it.streakPosition })
        for (d in days) {
            if (d.kind == DayKind.BEAT) assertEquals(Heartbeat.beatHeight(d.streakPosition), d.height, 0f)
        }
    }

    @Test
    fun days_pendingTodayIsPending_notSkipped() {
        val days = Heartbeat.days(start, logsFromPattern("GGG"), dayN(4))
        assertEquals(DayKind.PENDING, days.last().kind)
        assertEquals(1, days.count { it.kind == DayKind.PENDING })
        assertEquals(0, days.count { it.kind == DayKind.SKIPPED })
    }

    @Test
    fun days_pendingTodayDoesNotBreakStreak_loggingTodayContinuesIt() {
        val before = Heartbeat.days(start, logsFromPattern("GGG"), dayN(4))
        assertEquals(3, before[2].streakPosition)
        val after = Heartbeat.days(start, logsFromPattern("GGGG"), dayN(4))
        assertEquals(4, after.last().streakPosition)
        assertEquals(DayKind.BEAT, after.last().kind)
    }

    @Test
    fun days_skippedYesterdayBreaksStreak_todayStartsAtOne() {
        val days = Heartbeat.days(start, logsFromPattern("GGGG.G"), dayN(6))
        assertEquals(DayKind.SKIPPED, days[4].kind)
        assertEquals(1, days.last().streakPosition)
        assertEquals(0.35f, days.last().height, eps)
    }

    @Test
    fun days_fixingMissedDayJoinsStreaksAndRecalculates() {
        val original = logsFromPattern("GGGG.GGGG")
        val before = Heartbeat.days(start, original, dayN(9))
        assertEquals(4, before.last().streakPosition)
        assertEquals(0.35f, before[5].height, eps)

        val fixed = original + BeatLog(dayN(5), fixedLater = true)
        val after = Heartbeat.days(start, fixed, dayN(9))
        assertEquals((1..9).toList(), after.map { it.streakPosition })
        assertTrue(after.all { it.kind == DayKind.BEAT })
        assertTrue(after[4].fixedLater)
        assertEquals(1, after.count { it.fixedLater })
        assertEquals(Heartbeat.beatHeight(6), after[5].height, 0f)
        assertEquals(1.0f, after[8].height, eps)
        assertEquals(7, after[6].milestone)
    }

    @Test
    fun days_fixedLaterFlagPreserved_onlyOnThatDay() {
        val logs = listOf(BeatLog(dayN(1)), BeatLog(dayN(2), fixedLater = true), BeatLog(dayN(3)))
        val days = Heartbeat.days(start, logs, dayN(3))
        assertEquals(listOf(false, true, false), days.map { it.fixedLater })
    }

    @Test
    fun days_logsBeforeStartAreIgnored() {
        val logs = logsFromPattern("GG") + BeatLog(start.minusDays(1)) + BeatLog(start.minusDays(30))
        val days = Heartbeat.days(start, logs, dayN(2))
        assertEquals(2, days.size)
        assertEquals(start, days.first().date)
        assertEquals(1, days.first().streakPosition) // pre-start log does not extend the streak
    }

    @Test
    fun days_logsAfterTodayAreIgnored() {
        val logs = logsFromPattern("GG") + BeatLog(dayN(4)) + BeatLog(dayN(10))
        val days = Heartbeat.days(start, logs, dayN(3))
        assertEquals(3, days.size)
        assertEquals(DayKind.PENDING, days.last().kind)
        assertEquals(2, days.count { it.kind == DayKind.BEAT })
    }

    @Test
    fun days_duplicateLogsCountOnce() {
        val logs = logsFromPattern("GG") + logsFromPattern("GG")
        val days = Heartbeat.days(start, logs, dayN(2))
        assertEquals(2, days.size)
        assertEquals(listOf(1, 2), days.map { it.streakPosition })
    }

    @Test
    fun days_unorderedLogsGiveSameResult() {
        val logs = logsFromPattern("GG.GGG")
        val a = Heartbeat.days(start, logs, dayN(6))
        val b = Heartbeat.days(start, logs.reversed().toSet(), dayN(6))
        assertEquals(a, b)
    }

    @Test
    fun days_coverWholeJourneyInclusive_oldestFirst() {
        val days = Heartbeat.days(start, emptyList(), dayN(40))
        assertEquals(40, days.size)
        assertEquals(start, days.first().date)
        assertEquals(dayN(40), days.last().date)
        for (i in 1 until days.size) assertEquals(days[i - 1].date.plusDays(1), days[i].date)
    }

    // ---------------------------------------------------------------- edge cases

    @Test
    fun edge_emptyLogs() {
        val days = Heartbeat.days(start, emptyList(), dayN(5))
        assertEquals(4, days.count { it.kind == DayKind.SKIPPED })
        assertEquals(DayKind.PENDING, days.last().kind)
    }

    @Test
    fun edge_todayEqualsStart_notLogged() {
        val days = Heartbeat.days(start, emptyList(), start)
        assertEquals(1, days.size)
        assertEquals(DayKind.PENDING, days[0].kind)
    }

    @Test
    fun edge_todayEqualsStart_logged() {
        val days = Heartbeat.days(start, listOf(BeatLog(start)), start)
        assertEquals(1, days.size)
        assertEquals(DayKind.BEAT, days[0].kind)
        assertEquals(1, days[0].streakPosition)
        assertEquals(0.35f, days[0].height, eps)
    }

    @Test
    fun edge_todayBeforeStart_isEmpty() {
        assertTrue(Heartbeat.days(start, logsFromPattern("GGG"), start.minusDays(1)).isEmpty())
        assertTrue(Heartbeat.ring(Heartbeat.days(start, emptyList(), start.minusDays(5))).isEmpty())
    }

    @Test
    fun edge_leapDayIsADay() {
        val s = LocalDate.of(2028, 2, 27)
        val leap = LocalDate.of(2028, 2, 29)
        val today = LocalDate.of(2028, 3, 1)
        val logs = listOf(BeatLog(s), BeatLog(s.plusDays(1)), BeatLog(leap), BeatLog(today))
        val days = Heartbeat.days(s, logs, today)
        assertEquals(4, days.size)
        assertEquals(leap, days[2].date)
        assertEquals(listOf(1, 2, 3, 4), days.map { it.streakPosition })
    }

    @Test
    fun edge_leapDayMissedBreaksStreak() {
        val s = LocalDate.of(2028, 2, 27)
        val today = LocalDate.of(2028, 3, 1)
        val logs = listOf(BeatLog(s), BeatLog(s.plusDays(1)), BeatLog(today))
        val days = Heartbeat.days(s, logs, today)
        assertEquals(DayKind.SKIPPED, days[2].kind)
        assertEquals(LocalDate.of(2028, 2, 29), days[2].date)
        assertEquals(1, days[3].streakPosition)
    }

    @Test
    fun edge_long400DayJourney_echoTierAndCenturyMilestones() {
        val today = dayN(400)
        val days = Heartbeat.days(start, logsFromPattern("G".repeat(400)), today)
        assertEquals(400, days.size)
        assertEquals(400, days.last().streakPosition)
        assertEquals(Tier.GLOW, days[98].tier)
        assertEquals(Tier.ECHO, days[99].tier)
        assertTrue(days.drop(99).all { it.tier == Tier.ECHO })
        assertEquals(
            listOf(7, 30, 100, 200, 300, 400),
            days.mapNotNull { it.milestone },
        )
        assertTrue(days.drop(7).all { kotlin.math.abs(it.height - 1f) < eps })
    }

    @Test
    fun edge_streakAcrossYearBoundary() {
        val s = LocalDate.of(2026, 12, 28)
        val today = LocalDate.of(2027, 1, 3)
        val logs = (0L..6L).map { BeatLog(s.plusDays(it)) }
        val days = Heartbeat.days(s, logs, today)
        assertEquals(7, days.size)
        assertEquals(7, days.last().streakPosition)
        assertEquals(7, days.last().milestone)
    }

    // ---------------------------------------------------------------- ring

    @Test
    fun ring_size_constantIs30() {
        assertEquals(30, Heartbeat.RING_DAYS)
    }

    @Test
    fun ring_day1_isShortArcOfOne() {
        val ring = Heartbeat.ring(Heartbeat.days(start, emptyList(), start))
        assertEquals(1, ring.size)
        assertEquals(start, ring[0].date)
    }

    @Test
    fun ring_growsUntilDay30() {
        for (n in listOf(2, 18, 29)) {
            assertEquals(n, Heartbeat.ring(Heartbeat.days(start, emptyList(), dayN(n))).size)
        }
    }

    @Test
    fun ring_day30_closesWithAllDays() {
        val days = Heartbeat.days(start, logsFromPattern("G".repeat(30)), dayN(30))
        val ring = Heartbeat.ring(days)
        assertEquals(30, ring.size)
        assertEquals(start, ring.first().date)
        assertEquals(dayN(30), ring.last().date)
    }

    @Test
    fun ring_afterDay30_dropsOldest_endsAtToday() {
        val days = Heartbeat.days(start, logsFromPattern("G".repeat(45)), dayN(45))
        val ring = Heartbeat.ring(days)
        assertEquals(30, ring.size)
        assertEquals(dayN(16), ring.first().date)
        assertEquals(dayN(45), ring.last().date)
        // ring keeps the streak positions computed over the whole journey
        assertEquals(16, ring.first().streakPosition)
        assertEquals(45, ring.last().streakPosition)
    }

    @Test
    fun ring_day31_dropsExactlyDay1() {
        val ring = Heartbeat.ring(Heartbeat.days(start, emptyList(), dayN(31)))
        assertEquals(30, ring.size)
        assertEquals(dayN(2), ring.first().date)
    }

    @Test
    fun ring_includesPendingTodayAsLastSlot() {
        val ring = Heartbeat.ring(Heartbeat.days(start, logsFromPattern("G".repeat(40)), dayN(41)))
        assertEquals(DayKind.PENDING, ring.last().kind)
        assertEquals(dayN(41), ring.last().date)
    }

    // ---------------------------------------------------------------- canFix

    private val today = dayN(10)
    private val logged = setOf(dayN(1), dayN(2), dayN(4))

    @Test
    fun canFix_missedPastDay_true() {
        assertTrue(Heartbeat.canFix(dayN(3), start, today, logged))
        assertTrue(Heartbeat.canFix(dayN(9), start, today, logged)) // yesterday
    }

    @Test
    fun canFix_startDayMissed_true() {
        assertTrue(Heartbeat.canFix(start, start, today, emptySet()))
    }

    @Test
    fun canFix_today_false() {
        assertFalse(Heartbeat.canFix(today, start, today, logged))
    }

    @Test
    fun canFix_future_false() {
        assertFalse(Heartbeat.canFix(today.plusDays(1), start, today, logged))
        assertFalse(Heartbeat.canFix(today.plusDays(100), start, today, logged))
    }

    @Test
    fun canFix_beforeStart_false() {
        assertFalse(Heartbeat.canFix(start.minusDays(1), start, today, logged))
    }

    @Test
    fun canFix_alreadyLogged_false() {
        assertFalse(Heartbeat.canFix(dayN(4), start, today, logged))
        assertFalse(Heartbeat.canFix(start, start, today, logged))
    }

    @Test
    fun canFix_onDay1_nothingFixable() {
        assertFalse(Heartbeat.canFix(start, start, start, emptySet()))
    }

    @Test
    fun canFix_agreesWithSkippedDays() {
        val logs = logsFromPattern("G.GG..G.")
        val days = Heartbeat.days(start, logs, dayN(9))
        val loggedSet = logs.map { it.date }.toSet()
        for (d in days) {
            assertEquals(
                "day ${d.date}",
                d.kind == DayKind.SKIPPED,
                Heartbeat.canFix(d.date, start, dayN(9), loggedSet),
            )
        }
    }
}
