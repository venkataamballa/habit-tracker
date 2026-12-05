package app.heartbeat.habit.data

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * The app's clock. Always the real clock in the user's app; developer mode (debug builds only) can shift it
 * by whole days, pin the time of day, or run it fast so a whole day passes in a few minutes.
 */
object AppClock {
    @Volatile var offsetDays: Long = 0L

    @Volatile var fixedTime: LocalTime? = null

    /**
     * The hour a new day starts (0 = midnight, up to 4). A beat logged before it still counts for the evening
     * before. Set from Settings, "Day ends at" (default 3 AM).
     */
    @Volatile var dayEndsHour: Int = DEFAULT_DAY_ENDS_HOUR
    const val DEFAULT_DAY_ENDS_HOUR = 3

    /** Fast clock: one app day lasts this many real seconds. Null = normal speed. */
    @Volatile var daySeconds: Int? = null

    /** Fast clock anchor: the real time (epoch ms) and app time it started from. */
    @Volatile var fastRealStart: Long = 0L
    @Volatile var fastAppStart: LocalDateTime? = null

    fun now(): LocalDateTime {
        val real = base()
        val t = fixedTime ?: return real
        return real.toLocalDate().atTime(t)
    }

    private fun base(): LocalDateTime {
        val m = daySeconds
        val start = fastAppStart
        if (m == null || start == null) return LocalDateTime.now().plusDays(offsetDays)
        val realMs = System.currentTimeMillis() - fastRealStart
        return start.plus((realMs.toDouble() * speed(m)).toLong(), ChronoUnit.MILLIS)
    }

    private fun speed(seconds: Int): Double = 24.0 * 3600.0 / seconds

    fun today(): LocalDate = now().minusHours(dayEndsHour.toLong()).toLocalDate()

    fun zonedNow(): ZonedDateTime = now().atZone(ZoneId.systemDefault())

    /** Real milliseconds until the app's next midnight (short when the clock runs fast). */
    fun realMillisUntilNextMidnight(slackMillis: Long = 300L): Long {
        val now = base().minusHours(dayEndsHour.toLong())
        val appMs = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(0L)
        val m = daySeconds ?: return appMs + 1_000L
        return (appMs / speed(m)).toLong() + slackMillis
    }

    /** Moves the app's date by [days], whichever speed the clock runs at. */
    fun shiftDays(days: Long) {
        val start = fastAppStart
        if (daySeconds != null && start != null) fastAppStart = start.plusDays(days) else offsetDays += days
    }

    /** Runs the clock fast from the current app time: a day lasts [seconds] real seconds. */
    fun startFast(seconds: Int) {
        val from = base()
        fixedTime = null
        fastRealStart = System.currentTimeMillis()
        fastAppStart = from
        daySeconds = seconds
    }

    /** Back to normal speed, keeping the app's current date. */
    fun stopFast() {
        val day = base().toLocalDate()
        daySeconds = null
        fastAppStart = null
        offsetDays = ChronoUnit.DAYS.between(LocalDate.now(), day)
    }

    fun reset() {
        offsetDays = 0L
        fixedTime = null
        daySeconds = null
        fastAppStart = null
    }
}
