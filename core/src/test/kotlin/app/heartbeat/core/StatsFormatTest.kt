package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class StatsFormatTest {
    @Test fun percentIsIntegerExact() {
        assertEquals("29%", StatsFormat.percent(29, 100))
        assertEquals("–", StatsFormat.percent(0, 0))
        assertEquals("0%", StatsFormat.percent(0, 5))
        assertEquals("100%", StatsFormat.percent(7, 7))
        assertEquals("99%", StatsFormat.percent(364, 365)) // never rounds up to a fake perfect score
        assertEquals("1%", StatsFormat.percent(1, 365))
        assertEquals("66%", StatsFormat.percent(2, 3))
    }

    @Test fun plurals() {
        assertEquals("1 day", StatsFormat.days(1))
        assertEquals("0 days", StatsFormat.days(0))
        assertEquals("347 days", StatsFormat.days(347))
        assertEquals("1 beat", StatsFormat.beats(1))
        assertEquals("2 beats", StatsFormat.beats(2))
    }

    @Test fun weekdayBarsMondayFirstWithFloorAndBest() {
        val map = mapOf(
            DayOfWeek.MONDAY to WeekdayStat(2, 2),
            DayOfWeek.TUESDAY to WeekdayStat(1, 2),
            DayOfWeek.WEDNESDAY to WeekdayStat(0, 2),
        )
        val bars = StatsFormat.weekdayBars(map)
        assertEquals(7, bars.size)
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), bars.map { it.label })
        assertEquals(DayOfWeek.MONDAY, bars.first().day)
        assertEquals(1f, bars[0].height, 1e-6f)
        assertEquals(0.5f, bars[1].height, 1e-6f)
        assertEquals(StatsFormat.MIN_BAR, bars[2].height, 1e-6f)
        assertTrue(bars[2].hasData)
        assertFalse(bars[3].hasData)
        assertEquals(0f, bars[3].height, 0f)
        assertTrue(bars[0].best)
        assertFalse(bars[1].best)
    }

    @Test fun noBestWhenAllZero() {
        val bars = StatsFormat.weekdayBars(mapOf(DayOfWeek.FRIDAY to WeekdayStat(0, 3)))
        assertTrue(bars.none { it.best })
    }

    @Test fun hitRateFromStats() {
        val start = LocalDate.of(2026, 11, 1)
        val logs = (0 until 10).map { BeatLog(start.plusDays(it.toLong())) }
        val stats = StatsCalculator.compute(Heartbeat.days(start, logs, start.plusDays(10)))
        // 10 beats, today pending -> 10 counted.
        assertEquals("100%", StatsFormat.hitRate(stats))
    }
}
