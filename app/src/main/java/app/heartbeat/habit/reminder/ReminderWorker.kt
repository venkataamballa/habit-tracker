package app.heartbeat.habit.reminder

import app.heartbeat.habit.data.AppClock
import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.widget.refreshWidgets
import kotlinx.coroutines.CancellationException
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
        var time: LocalTime? = null
        var cancelled = false
        return try {
            val repo = ServiceLocator.repository(context)
            val habit = repo.habit.first() ?: return Result.success() // no habit: nothing to remind, chain ends
            time = habit.reminderTime ?: return Result.success() // reminder turned off: chain ends

            val today = AppClock.today()
            if (!today.isBefore(habit.startDate) && !repo.isLogged(today)) {
                ReminderNotifications.show(context, habit.name)
            }
            // Good moment to bring the widget's "today" up to date as well.
            try {
                refreshWidgets(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Widget refresh failed", e)
            }
            Result.success()
        } catch (e: CancellationException) {
            // Cancelled by ReminderScheduler.schedule (new time / reminder off) or stopped by the system,
            // which reschedules stopped work itself: re-arming here would resurrect a reminder turned off.
            cancelled = true
            throw e
        } catch (e: Exception) {
            // Reported as success on purpose: the next day's run is chained after this one (APPEND_OR_REPLACE)
            // and WorkManager fails the dependents of a failed run. No retry: a late reminder is worse than none.
            Log.w(TAG, "Reminder run failed", e)
            Result.success()
        } finally {
            // Re-arm for the next day whenever the reminder time is known, whatever happened above.
            if (!cancelled) time?.let { ReminderScheduler.scheduleNextDay(context, it) }
        }
    }

    private companion object {
        const val TAG = "ReminderWorker"
    }
}
