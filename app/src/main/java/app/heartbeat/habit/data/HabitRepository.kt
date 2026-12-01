package app.heartbeat.habit.data

import app.heartbeat.core.BeatLog
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

/** The one habit. Null until first run is completed. */
data class Habit(
    val name: String,
    val startDate: LocalDate,
    val reminderTime: LocalTime?,
)

/**
 * Single source of truth for the app, the widget and the reminder.
 * Implemented by [RoomHabitRepository]; obtained with [ServiceLocator.repository].
 */
interface HabitRepository {
    val habit: Flow<Habit?>
    val logs: Flow<List<BeatLog>>

    suspend fun saveHabit(habit: Habit)

    /** Log [date] (normally today). [fixedLater] = true when marking a missed past day. No-op if already logged. */
    suspend fun log(date: LocalDate, fixedLater: Boolean = false)

    /** Remove the log for [date] (undo). */
    suspend fun unlog(date: LocalDate)

    /** Restart the journey: deletes all logs and sets a new start date. */
    suspend fun restart(newStart: LocalDate)

    suspend fun isLogged(date: LocalDate): Boolean
}
