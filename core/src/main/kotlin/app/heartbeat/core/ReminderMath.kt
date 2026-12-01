package app.heartbeat.core

import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/** Date maths for the daily reminder (pure, DST-safe). */
object ReminderMath {
    /** Default reminder time offered on first run. */
    val DEFAULT_TIME: LocalTime = LocalTime.of(20, 0)

    /**
     * The next moment, strictly after [now], whose local time is [time] in [now]'s zone.
     * If [time] does not exist that day (DST gap) the zone rules shift it forward.
     */
    fun nextOccurrence(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val t = time.withSecond(0).withNano(0)
        val today = now.toLocalDate().atTime(t).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(t).atZone(now.zone)
    }

    /** Milliseconds from [now] until [nextOccurrence]; always > 0. */
    fun delayMillis(now: ZonedDateTime, time: LocalTime): Long =
        Duration.between(now, nextOccurrence(now, time)).toMillis().coerceAtLeast(1L)

    /**
     * Guard used by the reminder worker when it re-arms itself: workers may run a little early or late,
     * so the next reminder is the first occurrence of [time] at least [guardMinutes] after [now].
     * This never schedules a second reminder for the same day.
     */
    fun delayAfterFiring(now: ZonedDateTime, time: LocalTime, guardMinutes: Long = 30): Long =
        Duration.between(now, nextOccurrence(now.plusMinutes(guardMinutes), time)).toMillis().coerceAtLeast(1L)

    /** "20:00", "07:05". */
    fun formatTime(time: LocalTime?): String =
        if (time == null) "No reminder" else "%02d:%02d".format(time.hour, time.minute)

    /** Adds [minutes] (may be negative) and wraps around the day; used by the hour/minute stepper. */
    fun step(time: LocalTime, minutes: Int): LocalTime =
        TimeCodec.fromMinutes(TimeCodec.toMinutes(time) + minutes)
}
