package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderMathTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = utc) =
        ZonedDateTime.of(LocalDateTime.of(y, m, d, h, min), zone)

    @Test fun laterTodayFiresToday() {
        val now = at(2026, 12, 1, 9, 30)
        assertEquals(at(2026, 12, 1, 20, 0), ReminderMath.nextOccurrence(now, LocalTime.of(20, 0)))
        assertEquals(10L * 3_600_000 + 30 * 60_000, ReminderMath.delayMillis(now, LocalTime.of(20, 0)))
    }

    @Test fun pastOrExactTimeFiresTomorrow() {
        assertEquals(at(2026, 12, 2, 20, 0), ReminderMath.nextOccurrence(at(2026, 12, 1, 21, 0), LocalTime.of(20, 0)))
        assertEquals(at(2026, 12, 2, 20, 0), ReminderMath.nextOccurrence(at(2026, 12, 1, 20, 0), LocalTime.of(20, 0)))
    }

    @Test fun crossesMonthAndYear() {
        assertEquals(at(2027, 1, 1, 7, 0), ReminderMath.nextOccurrence(at(2026, 12, 31, 23, 59), LocalTime.of(7, 0)))
    }

    @Test fun dstSpringForwardIsOneHourShorter() {
        // Berlin 2026-03-29: clocks jump 02:00 -> 03:00.
        val now = at(2026, 3, 28, 20, 0, berlin)
        assertEquals(23L * 3_600_000, ReminderMath.delayMillis(now, LocalTime.of(20, 0)))
    }

    @Test fun dstAutumnIsOneHourLonger() {
        val now = at(2026, 10, 24, 20, 0, berlin)
        assertEquals(25L * 3_600_000, ReminderMath.delayMillis(now, LocalTime.of(20, 0)))
    }

    @Test fun delayIsAlwaysPositive() {
        val now = at(2026, 12, 1, 20, 0).plusNanos(1)
        assertTrue(ReminderMath.delayMillis(now, LocalTime.of(20, 0)) > 0)
    }

    @Test fun formatAndStep() {
        assertEquals("20:00", ReminderMath.formatTime(LocalTime.of(20, 0)))
        assertEquals("07:05", ReminderMath.formatTime(LocalTime.of(7, 5)))
        assertEquals("No reminder", ReminderMath.formatTime(null))
        assertEquals(LocalTime.of(0, 10), ReminderMath.step(LocalTime.of(23, 55), 15))
        assertEquals(LocalTime.of(23, 0), ReminderMath.step(LocalTime.of(0, 0), -60))
    }
}

class ReminderRearmTest {
    private val utc = java.time.ZoneId.of("UTC")
    private fun at(d: Int, h: Int, min: Int) =
        ZonedDateTime.of(LocalDateTime.of(2026, 12, d, h, min), utc)

    @Test fun onTimeFiringRearmsForTomorrow() {
        val now = at(1, 20, 0)
        assertEquals(24L * 3_600_000, ReminderMath.delayAfterFiring(now, LocalTime.of(20, 0)))
    }

    @Test fun slightlyEarlyFiringDoesNotRepeatToday() {
        val now = at(1, 19, 58)
        assertEquals(at(2, 20, 0), now.plusNanos(ReminderMath.delayAfterFiring(now, LocalTime.of(20, 0)) * 1_000_000))
    }

    @Test fun lateFiringStillTargetsNextDay() {
        val now = at(1, 23, 10)
        assertEquals(at(2, 20, 0), now.plusNanos(ReminderMath.delayAfterFiring(now, LocalTime.of(20, 0)) * 1_000_000))
    }
}
