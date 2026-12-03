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

    /** Fast clock: one app day lasts this many real minutes. Null = normal speed. */
    @Volatile var dayMinutes: Int? = null

    /** Fast clock anchor: the real time (epoch ms) and app time it started from. */
    @Volatile var fastRealStart: Long = 0L
    @Volatile var fastAppStart: LocalDateTime? = null

    fun now(): LocalDateTime {
        val real = base()
        val t = fixedTime ?: return real
        return real.toLocalDate().atTime(t)
    }

    private fun base(): LocalDateTime {
        val m = dayMinutes
        val start = fastAppStart
        if (m == null || start == null) return LocalDateTime.now().plusDays(offsetDays)
        val realMs = System.currentTimeMillis() - fastRealStart
        return start.plus((realMs.toDouble() * speed(m)).toLong(), ChronoUnit.MILLIS)
    }

    private fun speed(minutes: Int): Double = 24.0 * 60.0 / minutes

    fun today(): LocalDate = now().toLocalDate()

    fun zonedNow(): ZonedDateTime = now().atZone(ZoneId.systemDefault())

    /** Real milliseconds until the app's next midnight (short when the clock runs fast). */
    fun realMillisUntilNextMidnight(slackMillis: Long = 300L): Long {
        val now = base()
        val appMs = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(0L)
        val m = dayMinutes ?: return appMs + 1_000L
        return (appMs / speed(m)).toLong() + slackMillis
    }

    /** Moves the app's date by [days], whichever speed the clock runs at. */
    fun shiftDays(days: Long) {
        val start = fastAppStart
        if (dayMinutes != null && start != null) fastAppStart = start.plusDays(days) else offsetDays += days
    }

    /** Runs the clock fast from the current app time: a day lasts [minutes] real minutes. */
    fun startFast(minutes: Int) {
        val from = base()
        fixedTime = null
        fastRealStart = System.currentTimeMillis()
        fastAppStart = from
        dayMinutes = minutes
    }

    /** Back to normal speed, keeping the app's current date. */
    fun stopFast() {
        val day = base().toLocalDate()
        dayMinutes = null
        fastAppStart = null
        offsetDays = ChronoUnit.DAYS.between(LocalDate.now(), day)
    }

    fun reset() {
        offsetDays = 0L
        fixedTime = null
        dayMinutes = null
        fastAppStart = null
    }
}
