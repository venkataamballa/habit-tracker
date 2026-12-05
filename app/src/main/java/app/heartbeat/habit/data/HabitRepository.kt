package app.heartbeat.habit.data

import app.heartbeat.core.BeatLog
import app.heartbeat.core.HabitLength
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

/** The one habit. Null until first run is completed. */
data class Habit(
    val name: String,
    val startDate: LocalDate,
    val reminderTime: LocalTime?,
    /** "After I…" */
    val cue: String? = null,
    /** "On a hard day, the least that counts is…" */
    val smallest: String? = null,
    /** "Why this matters" */
    val why: String? = null,
    /** Length in days, null = no end date. */
    val lengthDays: Int? = HabitLength.DEFAULT,
    /** Ember: the current heart's first day; null = [startDate]. */
    val heartStart: LocalDate? = null,
)

/** One automaticity check. */
data class AutomaticityCheck(val date: LocalDate, val answers: List<Int>) {
    val score: Float get() = app.heartbeat.core.Automaticity.score(answers)
}

/**
 * Single source of truth for the app, the widget and the reminder.
 * Implemented by [RoomHabitRepository]; obtained with [ServiceLocator.repository].
 */
interface HabitRepository {
    val habit: Flow<Habit?>
    val logs: Flow<List<BeatLog>>
    val checks: Flow<List<AutomaticityCheck>>

    suspend fun saveHabit(habit: Habit)

    /** Log [date] (normally today). No-op if already logged. */
    suspend fun log(date: LocalDate, fixedLater: Boolean = false, source: String = BeatLog.SOURCE_TAP)

    /** Remove the log for [date] (undo). */
    suspend fun unlog(date: LocalDate)

    /** Restart the journey: deletes all logs and sets a new start date. */
    suspend fun restart(newStart: LocalDate)

    /** Delete the habit, its beats and checks: back to First run. */
    suspend fun deleteAll()

    suspend fun setHeartStart(date: LocalDate?)

    suspend fun addCheck(check: AutomaticityCheck)

    suspend fun isLogged(date: LocalDate): Boolean

    /** Dev tools: replace every log at once. */
    suspend fun replaceLogs(logs: List<BeatLog>)
}
