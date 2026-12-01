package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/** Checks StatsCalculator against docs/BRIEF.md and the Orbit prototype, not against the code. */
class StatsCalculatorTest {

    private val start: LocalDate = LocalDate.of(2026, 3, 2) // a Monday
    private val eps = 0.0005f

    private fun dayN(n: Int): LocalDate = start.plusDays((n - 1).toLong())

    private fun logsFromPattern(pattern: String, from: LocalDate = start): List<BeatLog> =
        pattern.mapIndexedNotNull { i, c -> if (c == 'G') BeatLog(from.plusDays(i.toLong())) else null }

    private fun stats(pattern: String, todayN: Int, journey: Int = StatsCalculator.JOURNEY_DAYS): Stats =
        StatsCalculator.compute(Heartbeat.days(start, logsFromPattern(pattern), dayN(todayN)), journey)

    private fun percent(rate: Float): Int = (rate * 100).roundToInt()

    // ---------------------------------------------------------------- prototype example

    // Prototype history: 17 past days, today (day 18) is waiting.
    private val proto = "GRGGGGGGGRGGGGRGR"

    @Test
    fun prototype_beforeLogging_13of17_is76percent() {
        val s = stats(proto, 18)
        assertEquals(13, s.totalBeats)
        assertEquals(17, s.countedDays)
        assertEquals(13f / 17f, s.hitRate, eps)
        assertEquals(76, percent(s.hitRate))
        assertFalse(s.todayLogged)
        assertEquals(0, s.currentStreak) // yesterday (day 17) was skipped
        assertEquals(18, s.dayNumber)
    }

    @Test
    fun prototype_afterLogging_14of18_is78percent() {
        val s = stats(proto + "G", 18)
        assertEquals(14, s.totalBeats)
        assertEquals(18, s.countedDays)
        assertEquals(14f / 18f, s.hitRate, eps)
        assertEquals(78, percent(s.hitRate))
        assertTrue(s.todayLogged)
        assertEquals(1, s.currentStreak) // "Full circle · streak 1"
    }

    @Test
    fun prototype_bestStreakIs7() {
        assertEquals(7, stats(proto, 18).bestStreak)
        assertEquals(7, stats(proto + "G", 18).bestStreak)
    }

    // ---------------------------------------------------------------- hit rate

    @Test
    fun hitRate_pendingTodayExcluded() {
        val s = stats("GGG", 4)
        assertEquals(3, s.countedDays)
        assertEquals(1f, s.hitRate, eps)
    }

    @Test
    fun hitRate_skippedDaysCount() {
        val s = stats("G.G.", 4) // day 4 is today and NOT logged -> pending
        assertEquals(3, s.countedDays)
        assertEquals(2f / 3f, s.hitRate, eps)
    }

    @Test
    fun hitRate_day1Pending_isZeroNotNaN() {
        val s = stats("", 1)
        assertEquals(0, s.countedDays)
        assertEquals(0f, s.hitRate, 0f)
        assertFalse(s.hitRate.isNaN())
    }

    @Test
    fun hitRate_day1Logged_is100() {
        val s = stats("G", 1)
        assertEquals(1, s.countedDays)
        assertEquals(1f, s.hitRate, eps)
    }

    @Test
    fun hitRate_staysWithin0and1() {
        for (p in listOf("", "....", "GGGG", "G.G.G.G", ".G")) {
            for (t in 1..10) {
                val r = stats(p, t).hitRate
                assertTrue(r in 0f..1f)
            }
        }
    }

    // ---------------------------------------------------------------- totals

    @Test
    fun totalBeats_countsWholeJourney_notJustRing() {
        val s = stats("G".repeat(50), 51)
        assertEquals(50, s.totalBeats)
        val ring = Heartbeat.ring(Heartbeat.days(start, logsFromPattern("G".repeat(50)), dayN(51)))
        assertEquals(29, ring.count { it.kind == DayKind.BEAT })
    }

    @Test
    fun totalBeats_ignoresLogsOutsideJourney() {
        val logs = logsFromPattern("GG") + BeatLog(start.minusDays(1)) + BeatLog(dayN(10))
        val s = StatsCalculator.compute(Heartbeat.days(start, logs, dayN(3)))
        assertEquals(2, s.totalBeats)
        assertEquals(2, s.countedDays)
    }

    // ---------------------------------------------------------------- current & best streak

    @Test
    fun currentStreak_pendingTodayDoesNotBreak() {
        val s = stats("GGGGG", 6)
        assertEquals(5, s.currentStreak)
        assertFalse(s.todayLogged)
    }

    @Test
    fun currentStreak_loggedTodayIncrements() {
        assertEquals(6, stats("GGGGGG", 6).currentStreak)
    }

    @Test
    fun currentStreak_skippedYesterdayBreaks() {
        assertEquals(0, stats("GGGGG.", 7).currentStreak)
        assertEquals(1, stats("GGGGG.G", 7).currentStreak)
    }

    @Test
    fun currentStreak_fixingYesterdayRestoresIt() {
        val logs = logsFromPattern("GGGGG") + BeatLog(dayN(6), fixedLater = true)
        val s = StatsCalculator.compute(Heartbeat.days(start, logs, dayN(7)))
        assertEquals(6, s.currentStreak)
    }

    @Test
    fun bestStreak_vsCurrent() {
        val s = stats("GGGGGGGGGG.GGG", 15) // best 10, current 3, today pending
        assertEquals(10, s.bestStreak)
        assertEquals(3, s.currentStreak)
    }

    @Test
    fun bestStreak_equalsCurrentWhenCurrentIsLongest() {
        val s = stats("GG.GGGGG", 8)
        assertEquals(5, s.bestStreak)
        assertEquals(5, s.currentStreak)
    }

    @Test
    fun bestStreak_atLeastCurrent() {
        for (p in listOf("", "G", ".G", "G.GG", "GGG.G", "GGGGGG.GGGGGGGGG")) {
            val s = stats(p, p.length + 1)
            assertTrue("pattern $p", s.bestStreak >= s.currentStreak)
        }
    }

    @Test
    fun bestStreak_joinsAfterFix() {
        val logs = logsFromPattern("GGGG.GGGG")
        assertEquals(4, StatsCalculator.compute(Heartbeat.days(start, logs, dayN(10))).bestStreak)
        val fixed = logs + BeatLog(dayN(5), fixedLater = true)
        val s = StatsCalculator.compute(Heartbeat.days(start, fixed, dayN(10)))
        assertEquals(9, s.bestStreak)
        assertEquals(9, s.currentStreak)
    }

    @Test
    fun currentStreak_matchesLastStreakPosition() {
        val days = Heartbeat.days(start, logsFromPattern("G.GGG.GGGGGGG"), dayN(14))
        val s = StatsCalculator.compute(days)
        val lastBeat = days.last { it.kind != DayKind.PENDING }
        assertEquals(lastBeat.streakPosition, s.currentStreak)
    }

    // ---------------------------------------------------------------- weekday stats

    @Test
    fun weekday_allSevenPresent() {
        val s = stats("", 1)
        assertEquals(DayOfWeek.values().toSet(), s.byWeekday.keys)
    }

    @Test
    fun weekday_countsDoneAndTotal_excludesPendingToday() {
        assertEquals(DayOfWeek.MONDAY, start.dayOfWeek)
        // Two full weeks; Mondays logged once, Tuesdays twice, nothing on Sundays.
        //            M T W T F S S M T W T F S S
        val pattern = "GGG.GG..GGGG.."
        val s = stats(pattern, 15) // day 15 is Monday, today, pending
        assertEquals(WeekdayStat(1, 2), s.byWeekday[DayOfWeek.MONDAY])
        assertEquals(WeekdayStat(2, 2), s.byWeekday[DayOfWeek.TUESDAY])
        assertEquals(WeekdayStat(2, 2), s.byWeekday[DayOfWeek.WEDNESDAY])
        assertEquals(WeekdayStat(1, 2), s.byWeekday[DayOfWeek.THURSDAY])
        assertEquals(WeekdayStat(2, 2), s.byWeekday[DayOfWeek.FRIDAY])
        assertEquals(WeekdayStat(1, 2), s.byWeekday[DayOfWeek.SATURDAY])
        assertEquals(WeekdayStat(0, 2), s.byWeekday[DayOfWeek.SUNDAY])
        assertEquals(0.5f, s.byWeekday.getValue(DayOfWeek.MONDAY).rate, eps)
    }

    @Test
    fun weekday_loggedTodayCounts() {
        // Mondays: day 1 logged, day 8 skipped, day 15 (today) logged => 2 of 3
        val s = stats("G".repeat(7) + "......." + "G", 15)
        assertEquals(WeekdayStat(2, 3), s.byWeekday[DayOfWeek.MONDAY])
    }

    @Test
    fun weekday_totalsSumToCountedDays() {
        val s = stats("G.GG..GGG.GGGGG.G.G", 22)
        assertEquals(s.countedDays, s.byWeekday.values.sumOf { it.total })
        assertEquals(s.totalBeats, s.byWeekday.values.sumOf { it.done })
    }

    @Test
    fun weekdayStat_rateZeroWhenNoDays() {
        assertEquals(0f, WeekdayStat(0, 0).rate, 0f)
        assertEquals(0.25f, WeekdayStat(1, 4).rate, eps)
    }

    // ---------------------------------------------------------------- day number / days left

    @Test
    fun dayNumber_day1() {
        val s = stats("", 1)
        assertEquals(1, s.dayNumber)
        assertEquals(365, s.journeyLength)
        assertEquals(364, s.daysLeft)
    }

    @Test
    fun dayNumber_day18of365() {
        val s = stats(proto, 18)
        assertEquals(18, s.dayNumber)
        assertEquals(347, s.daysLeft)
    }

    @Test
    fun dayNumber_lastDay() {
        val s = stats("", 365)
        assertEquals(365, s.dayNumber)
        assertEquals(0, s.daysLeft)
    }

    @Test
    fun dayNumber_matchesDaysBetweenPlusOne() {
        for (n in listOf(1, 2, 31, 60, 200)) {
            val s = stats("", n)
            assertEquals(StatsCalculator.daysBetween(start, dayN(n)) + 1, s.dayNumber.toLong())
        }
    }

    @Test
    fun dayNumber_acrossLeapDay() {
        val s0 = LocalDate.of(2028, 2, 1)
        val today = LocalDate.of(2028, 3, 1)
        val s = StatsCalculator.compute(Heartbeat.days(s0, emptyList(), today))
        assertEquals(30, s.dayNumber) // Feb 2028 has 29 days
        assertEquals(335, s.daysLeft)
    }

    @Test
    fun daysBetween_basic() {
        assertEquals(0L, StatsCalculator.daysBetween(start, start))
        assertEquals(1L, StatsCalculator.daysBetween(LocalDate.of(2028, 2, 28), LocalDate.of(2028, 2, 29)))
        assertEquals(366L, StatsCalculator.daysBetween(LocalDate.of(2028, 1, 1), LocalDate.of(2029, 1, 1)))
    }

    @Test
    fun customJourneyLength() {
        val s = stats("", 10, journey = 30)
        assertEquals(30, s.journeyLength)
        assertEquals(20, s.daysLeft)
    }

    // ---------------------------------------------------------------- edge cases

    @Test
    fun edge_emptyDays_todayBeforeStart() {
        val s = StatsCalculator.compute(Heartbeat.days(start, logsFromPattern("GG"), start.minusDays(3)))
        assertEquals(0, s.totalBeats)
        assertEquals(0, s.currentStreak)
        assertEquals(0, s.bestStreak)
        assertEquals(0f, s.hitRate, 0f)
        assertEquals(0, s.countedDays)
        assertEquals(0, s.dayNumber)
        assertEquals(365, s.daysLeft)
        assertFalse(s.todayLogged)
        assertTrue(s.byWeekday.values.all { it.total == 0 })
    }

    @Test
    fun edge_emptyLogs_manyDays() {
        val s = stats("", 20)
        assertEquals(0, s.totalBeats)
        assertEquals(0, s.currentStreak)
        assertEquals(0, s.bestStreak)
        assertEquals(19, s.countedDays)
        assertEquals(0f, s.hitRate, 0f)
    }

    @Test
    fun edge_todayEqualsStart() {
        val pending = stats("", 1)
        assertEquals(0, pending.totalBeats)
        assertEquals(0, pending.currentStreak)
        assertFalse(pending.todayLogged)
        val logged = stats("G", 1)
        assertEquals(1, logged.totalBeats)
        assertEquals(1, logged.currentStreak)
        assertEquals(1, logged.bestStreak)
        assertTrue(logged.todayLogged)
    }

    @Test
    fun edge_long400DayJourney() {
        val s = stats("G".repeat(400), 400)
        assertEquals(400, s.totalBeats)
        assertEquals(400, s.currentStreak)
        assertEquals(400, s.bestStreak)
        assertEquals(1f, s.hitRate, eps)
        assertEquals(365, s.dayNumber) // capped at journeyLength
        assertEquals(0, s.daysLeft) // never negative
    }

    @Test
    fun edge_long400DayJourney_withGapsAndPendingToday() {
        // 150 beats, a miss, 248 beats, today (day 400) pending
        val pattern = "G".repeat(150) + "." + "G".repeat(248)
        val s = stats(pattern, 400)
        assertEquals(398, s.totalBeats)
        assertEquals(399, s.countedDays)
        assertEquals(248, s.currentStreak)
        assertEquals(248, s.bestStreak)
        val days = Heartbeat.days(start, logsFromPattern(pattern), dayN(400))
        assertEquals(Tier.ECHO, days[398].tier)
        assertEquals(200, days[350].milestone) // day 351 is position 200 of the second streak
    }
}
