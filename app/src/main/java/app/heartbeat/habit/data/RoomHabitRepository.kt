package app.heartbeat.habit.data

import android.content.Context
import app.heartbeat.core.BeatLog
import app.heartbeat.core.TimeCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Room-backed [HabitRepository]. Every write ends with [ServiceLocator.onDataChanged]
 * so the widget (and anything else registered) can refresh, wherever the write came from.
 */
class RoomHabitRepository(
    context: Context,
    private val dao: HabitDao,
) : HabitRepository {
    private val appContext: Context = context.applicationContext

    override val habit: Flow<Habit?> = dao.habit()
        .map { it?.toHabit() }
        .distinctUntilChanged()

    override val logs: Flow<List<BeatLog>> = dao.logs()
        .map { rows -> rows.map { it.toBeatLog() } }
        .distinctUntilChanged()

    override suspend fun saveHabit(habit: Habit) {
        dao.upsertHabit(habit.toEntity())
        changed()
    }

    override suspend fun log(date: LocalDate, fixedLater: Boolean) {
        val row = dao.insertLog(BeatLogEntity(TimeCodec.toEpochDay(date), fixedLater))
        if (row != -1L) changed()
    }

    override suspend fun unlog(date: LocalDate) {
        if (dao.deleteLog(TimeCodec.toEpochDay(date)) > 0) changed()
    }

    override suspend fun restart(newStart: LocalDate) {
        dao.restart(TimeCodec.toEpochDay(newStart))
        changed()
    }

    override suspend fun isLogged(date: LocalDate): Boolean = dao.isLogged(TimeCodec.toEpochDay(date))

    private fun changed() = ServiceLocator.onDataChanged(appContext)
}

internal fun HabitEntity.toHabit() = Habit(
    name = name,
    startDate = TimeCodec.fromEpochDay(startDate),
    reminderTime = reminderMinutes?.let(TimeCodec::fromMinutes),
)

internal fun Habit.toEntity() = HabitEntity(
    id = HabitEntity.SINGLE_ID,
    name = name,
    startDate = TimeCodec.toEpochDay(startDate),
    reminderMinutes = reminderTime?.let(TimeCodec::toMinutes),
)

internal fun BeatLogEntity.toBeatLog() = BeatLog(TimeCodec.fromEpochDay(date), fixedLater)
