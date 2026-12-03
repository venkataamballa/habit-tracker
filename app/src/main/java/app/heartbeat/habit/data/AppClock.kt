package app.heartbeat.habit.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * The app's clock. Always the real clock in the user's app; developer mode (debug builds only) can shift it
 * by whole days and pin the time of day to test day boundaries, gaps and moments.
 */
object AppClock {
    @Volatile var offsetDays: Long = 0L

    @Volatile var fixedTime: LocalTime? = null

    fun now(): LocalDateTime {
        val real = LocalDateTime.now().plusDays(offsetDays)
        val t = fixedTime ?: return real
        return real.toLocalDate().atTime(t)
    }

    fun today(): LocalDate = now().toLocalDate()

    fun zonedNow(): ZonedDateTime = ZonedDateTime.now().plusDays(offsetDays)

    fun reset() {
        offsetDays = 0L
        fixedTime = null
    }
}
