package app.heartbeat.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JourneyTest {
    private val start = LocalDate.of(2026, 1, 1)

    @Test
    fun snapshotCombinesDaysRingAndStats() {
        val today = start.plusDays(39) // day 40
        val logs = (0L..39L).filter { it != 20L }.map { BeatLog(start.plusDays(it)) }
        val s = Journey.snapshot(start, logs, today)
        assertEquals(40, s.days.size)
        assertEquals(Heartbeat.RING_DAYS, s.ring.size)
        assertEquals(today, s.ring.last().date)
        assertEquals(39, s.stats.totalBeats)
        assertEquals(19, s.stats.currentStreak)
        assertEquals(40, s.stats.dayNumber)
        assertTrue(s.stats.todayLogged)
    }

    @Test
    fun snapshotOnFirstDayIsShortArcWithPendingToday() {
        val s = Journey.snapshot(start, emptyList(), start)
        assertEquals(1, s.ring.size)
        assertEquals(DayKind.PENDING, s.ring.single().kind)
        assertEquals(0, s.stats.totalBeats)
        assertFalse(s.stats.todayLogged)
    }

    @Test
    fun snapshotBeforeStartIsEmpty() {
        val s = Journey.snapshot(start, emptyList(), start.minusDays(1))
        assertTrue(s.days.isEmpty())
        assertTrue(s.ring.isEmpty())
        assertEquals(0, s.stats.dayNumber)
    }

    @Test
    fun fixedDayRejoinsStreak() {
        val today = start.plusDays(4)
        val logs = listOf(BeatLog(start), BeatLog(start.plusDays(1)), BeatLog(start.plusDays(2), fixedLater = true), BeatLog(start.plusDays(3)))
        val s = Journey.snapshot(start, logs, today)
        assertEquals(4, s.stats.currentStreak)
        assertTrue(s.days[2].fixedLater)
    }

    @Test
    fun millisUntilMidnightPlainDay() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 3, 1, 23, 59, 0), zone)
        assertEquals(60_000L, Journey.millisUntilNextMidnight(now, slackMillis = 0))
        assertEquals(61_000L, Journey.millisUntilNextMidnight(now))
    }

    @Test
    fun millisUntilMidnightAcrossDstChange() {
        // Europe/Berlin springs forward on 2026-03-29 at 02:00 → that day has 23 hours.
        val zone = ZoneId.of("Europe/Berlin")
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 3, 29, 0, 0), zone)
        assertEquals(23L * 3_600_000L, Journey.millisUntilNextMidnight(now, slackMillis = 0))
    }

    @Test
    fun timeCodecRoundTrips() {
        assertEquals(0, TimeCodec.toMinutes(LocalTime.MIDNIGHT))
        assertEquals(20 * 60 + 30, TimeCodec.toMinutes(LocalTime.of(20, 30)))
        for (m in listOf(0, 1, 59, 60, 721, 1439)) assertEquals(m, TimeCodec.toMinutes(TimeCodec.fromMinutes(m)))
        assertEquals(LocalTime.of(0, 5), TimeCodec.fromMinutes(1445))
        assertEquals(LocalTime.of(23, 59), TimeCodec.fromMinutes(-1))
        assertEquals(start, TimeCodec.fromEpochDay(TimeCodec.toEpochDay(start)))
    }
}
