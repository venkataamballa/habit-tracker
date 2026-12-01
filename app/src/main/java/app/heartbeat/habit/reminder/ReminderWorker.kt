package app.heartbeat.habit.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.widget.refreshWidgets
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime

/**
 * Fires at the reminder time: if today has no beat yet, posts "Today's beat is waiting".
 * Then re-arms itself for the next day using the habit's CURRENT reminder time (the repository is the
 * source of truth, so a changed or removed reminder is picked up here too).
 */
class ReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repo = ServiceLocator.repository(context)
        val habit = repo.habit.first() ?: return Result.success() // no habit: nothing to remind, chain ends
        val time: LocalTime = habit.reminderTime ?: return Result.success() // reminder turned off: chain ends

        val today = LocalDate.now()
        if (!repo.isLogged(today)) {
            ReminderNotifications.show(context, habit.name)
        }
        // Good moment to bring the widget's "today" up to date as well.
        runCatching { refreshWidgets(context) }

        ReminderScheduler.scheduleNextDay(context, time)
        return Result.success()
    }
}
