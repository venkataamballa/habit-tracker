package app.heartbeat.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Everything the screens (and the widget) need for one moment of the journey,
 * computed from the habit's start date and its logs. Never stored.
 */
data class JourneySnapshot(
    val today: LocalDate,
    /** Every day from start to today, oldest first. */
    val days: List<Day>,
    /** The most recent [Heartbeat.RING_DAYS] days, oldest first. */
    val ring: List<Day>,
    val stats: Stats,
    /** Heart state and CPR bank (see [HeartRules]). */
    val heart: HeartStatus = HeartRules.status(days),
)

object Journey {
    fun snapshot(
        start: LocalDate,
        logs: Collection<BeatLog>,
        today: LocalDate,
        journeyLength: Int = StatsCalculator.JOURNEY_DAYS,
        revived: Set<LocalDate> = emptySet(),
    ): JourneySnapshot {
        val days = Heartbeat.days(start, logs, today, revived)
        return JourneySnapshot(
            today = today,
            days = days,
            ring = Heartbeat.ring(days),
            stats = StatsCalculator.compute(days, journeyLength),
            heart = HeartRules.status(days),
        )
    }

    /**
     * Milliseconds from [now] until the next local midnight in [now]'s zone (DST-safe),
     * plus [slackMillis] so that a timer firing at that moment sees the new date.
     */
    fun millisUntilNextMidnight(now: ZonedDateTime, slackMillis: Long = 1_000L): Long {
        val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return Duration.between(now, next).toMillis().coerceAtLeast(0L) + slackMillis
    }
}

/** Storage encodings shared by the database and anything else that persists dates/times. */
object TimeCodec {
    fun toMinutes(time: LocalTime): Int = time.hour * 60 + time.minute

    /** Inverse of [toMinutes]; out-of-range values wrap into a day. */
    fun fromMinutes(minutes: Int): LocalTime {
        val m = Math.floorMod(minutes, 24 * 60)
        return LocalTime.of(m / 60, m % 60)
    }

    fun toEpochDay(date: LocalDate): Long = date.toEpochDay()

    fun fromEpochDay(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)
}
