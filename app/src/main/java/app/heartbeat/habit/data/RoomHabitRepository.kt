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

    override val checks: Flow<List<AutomaticityCheck>> = dao.checks()
        .map { rows -> rows.map { AutomaticityCheck(TimeCodec.fromEpochDay(it.date), listOf(it.a1, it.a2, it.a3, it.a4)) } }
        .distinctUntilChanged()

    override suspend fun saveHabit(habit: Habit) {
        dao.upsertHabit(habit.toEntity())
        changed()
    }

    override suspend fun log(date: LocalDate, fixedLater: Boolean, source: String) {
        val row = dao.insertLog(BeatLogEntity(TimeCodec.toEpochDay(date), fixedLater, source))
        if (row != -1L) changed()
    }

    override suspend fun unlog(date: LocalDate) {
        if (dao.deleteLog(TimeCodec.toEpochDay(date)) > 0) changed()
    }

    override suspend fun restart(newStart: LocalDate) {
        dao.restart(TimeCodec.toEpochDay(newStart))
        changed()
    }

    override suspend fun deleteAll() {
        dao.deleteEverything()
        changed()
    }

    override suspend fun setHeartStart(date: LocalDate?) {
        dao.setHeartStart(date?.let(TimeCodec::toEpochDay))
        changed()
    }

    override suspend fun addCheck(check: AutomaticityCheck) {
        val a = check.answers
        dao.upsertCheck(AutomaticityEntity(TimeCodec.toEpochDay(check.date), a[0], a[1], a[2], a[3]))
    }

    override suspend fun isLogged(date: LocalDate): Boolean = dao.isLogged(TimeCodec.toEpochDay(date))

    override suspend fun replaceLogs(logs: List<BeatLog>) {
        dao.deleteAllLogs()
        for (l in logs) dao.insertLog(BeatLogEntity(TimeCodec.toEpochDay(l.date), l.fixedLater, l.source))
        changed()
    }

    private fun changed() = ServiceLocator.onDataChanged(appContext)
}

internal fun HabitEntity.toHabit() = Habit(
    name = name,
    startDate = TimeCodec.fromEpochDay(startDate),
    reminderTime = reminderMinutes?.let(TimeCodec::fromMinutes),
    cue = cue,
    smallest = smallest,
    why = why,
    lengthDays = lengthDays,
    heartStart = heartStart?.let(TimeCodec::fromEpochDay),
)

internal fun Habit.toEntity() = HabitEntity(
    id = HabitEntity.SINGLE_ID,
    name = name,
    startDate = TimeCodec.toEpochDay(startDate),
    reminderMinutes = reminderTime?.let(TimeCodec::toMinutes),
    cue = cue?.trim()?.takeIf { it.isNotEmpty() },
    smallest = smallest?.trim()?.takeIf { it.isNotEmpty() },
    why = why?.trim()?.takeIf { it.isNotEmpty() },
    lengthDays = lengthDays,
    heartStart = heartStart?.let(TimeCodec::toEpochDay),
)

internal fun BeatLogEntity.toBeatLog() = BeatLog(TimeCodec.fromEpochDay(date), fixedLater, source ?: BeatLog.SOURCE_TAP)
