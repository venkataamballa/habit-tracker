package app.heartbeat.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayLineTest {
    @Test fun loggedDaySaysDone() {
        assertEquals("That is it for today. See you tomorrow.", TodayLine.line(5, "After dinner", "one page", null, 20, logged = true))
    }

    @Test fun eveningPlanLooksAheadInTheMorning() {
        assertEquals("Tonight, after dinner", TodayLine.plan("After dinner", 8))
        assertEquals("After dinner", TodayLine.plan("after dinner.", 20))
        assertEquals("After I pour my coffee", TodayLine.plan("After I pour my coffee", 8))
        assertEquals(null, TodayLine.plan("  ", 8))
    }

    @Test fun lineUsesTheirWordsAndTheClock() {
        val l = TodayLine.line(13, "After dinner", "One page", "To feel calmer", 21, logged = false)
        assertTrue(l, l.startsWith("Good evening. After dinner. "))
        val bare = TodayLine.line(3, null, null, null, 9, logged = false)
        assertTrue(bare, bare.startsWith("Good morning. "))
        assertFalse(bare.contains("null"))
    }

    @Test fun stagesFollowTheDay() {
        assertEquals(TodayLine.Stage.STARTING, TodayLine.stage(7))
        assertEquals(TodayLine.Stage.MIDDLE, TodayLine.stage(8))
        assertEquals(TodayLine.Stage.SETTLING, TodayLine.stage(22))
    }

    @Test fun smallBeatIsShorter() {
        val start = LocalDate.of(2026, 11, 1)
        val logs = listOf(BeatLog(start), BeatLog(start.plusDays(1), source = BeatLog.SOURCE_SMALL))
        val days = Heartbeat.days(start, logs, start.plusDays(2))
        assertEquals(2, days[1].streakPosition)
        assertTrue(days[1].height < Heartbeat.beatHeight(2))
    }

    @Test fun weeklyLookCountsAndSuggests() {
        val start = LocalDate.of(2026, 11, 1)
        val logs = (0..6).filter { it != 3 }.map { BeatLog(start.plusDays(it.toLong()), source = if (it == 2) BeatLog.SOURCE_SMALL else BeatLog.SOURCE_TAP) }
        val days = Heartbeat.days(start, logs, start.plusDays(7))
        assertTrue(WeeklyLook.due(8))
        assertFalse(WeeklyLook.due(7))
        assertFalse(WeeklyLook.due(9))
        val w = WeeklyLook.compute(days, logs, mapOf(start to "hard"), hasSmallest = true)
        assertNotNull(w)
        assertEquals(5, w!!.full)
        assertEquals(1, w.small)
        assertEquals(1, w.missed)
        assertEquals("6 of 7 days", w.headline)
    }
}
