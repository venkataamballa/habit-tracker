package app.heartbeat.habit.reminder

import app.heartbeat.habit.data.AppClock
import app.heartbeat.core.Automaticity
import app.heartbeat.core.HeartEngine
import app.heartbeat.core.HeartFacts
import app.heartbeat.core.ReminderPlan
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

            ReminderRun.remindIfDue(context, habit)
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

/** What a reminder run does, shared by the on-time alarm and the WorkManager backup. */
internal object ReminderRun {
    /** Runs the reminder for now. Returns the habit's reminder time (null = no habit or reminder off). */
    suspend fun fire(context: Context): LocalTime? {
        val habit = ServiceLocator.repository(context).habit.first() ?: return null
        val time = habit.reminderTime ?: return null
        remindIfDue(context, habit)
        return time
    }

    /**
     * Posts the reminder unless today is logged, paused, already reminded, or a day the rules skip.
     * Copy follows the heart; after 3+ missed days only on gap days 3, 7, 14 and 30; reminders fade as the
     * habit-strength score rises (dev guide "Notifications and widgets").
     */
    suspend fun remindIfDue(context: Context, habit: app.heartbeat.habit.data.Habit, force: Boolean = false): Boolean {
        val repo = ServiceLocator.repository(context)
        val store = ServiceLocator.prefs(context)
        val prefs = store.current() // also loads "Day ends at" before asking what today is
        val today = AppClock.today()
        val key = "reminded:${today.toEpochDay()}"
        if (!force) {
            if (today.isBefore(habit.startDate) || repo.isLogged(today) || key in prefs.shown) return false
        }
        val report = HeartEngine.report(
            HeartFacts(
                start = habit.startDate,
                logs = repo.logs.first(),
                today = today,
                revived = prefs.revived.keys,
                paused = prefs.paused,
                heartStart = habit.heartStart,
                lengthDays = habit.lengthDays,
            ),
        )
        val latest = repo.checks.first().maxByOrNull { it.date }?.score
        val paused = today in prefs.paused
        val due = !paused && ReminderPlan.remindOnGapDay(report.gap) && (report.gap > 0 || Automaticity.reminderToday(latest, report.dayNumber))
        if (!due && !force) return false
        val (title, text) = ReminderPlan.copy(habit.name, report.label, habit.cue, habit.smallest, report.gap)
        ReminderNotifications.show(context, habit.name, title, text)
        if (!force) store.update { it.copy(shown = it.shown + key) }
        return true
    }
}
