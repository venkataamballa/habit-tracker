package app.heartbeat.habit.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.heartbeat.core.ReminderMath
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Daily reminder via WorkManager: one unique one-time work, delayed to the next occurrence of the
 * reminder time. [ReminderWorker] re-arms itself for the following day. `null` cancels.
 */
object ReminderScheduler {
    const val WORK_NAME = "heartbeat-daily-reminder"

    /** Schedule (or replace) the reminder for the next [time]; null cancels it. */
    fun schedule(context: Context, time: LocalTime?) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (time == null) {
            wm.cancelUniqueWork(WORK_NAME)
            ReminderNotifications.cancel(context.applicationContext) // also clear one that is showing
            ReminderAlarm.cancel(context)
            return
        }
        ReminderAlarm.set(context, time)
        enqueue(wm, ReminderMath.delayMillis(ZonedDateTime.now(), time), ExistingWorkPolicy.REPLACE)
    }

    /**
     * Safety net from Application.onCreate: arm the reminder unless a run is already pending/running (KEEP).
     * Covers a backup restore (the habit comes back, the WorkManager database does not) and a chain that
     * ended because a run failed.
     */
    fun ensureScheduled(context: Context, time: LocalTime) {
        val wm = WorkManager.getInstance(context.applicationContext)
        enqueue(wm, ReminderMath.delayMillis(ZonedDateTime.now(), time), ExistingWorkPolicy.KEEP)
        ReminderAlarm.set(context, time)
    }

    /**
     * Called by the running worker. APPEND_OR_REPLACE chains the next run after the current one instead of
     * cancelling the worker that is calling us (REPLACE would).
     */
    internal fun scheduleNextDay(context: Context, time: LocalTime) {
        val wm = WorkManager.getInstance(context.applicationContext)
        enqueue(wm, ReminderMath.delayAfterFiring(ZonedDateTime.now(), time), ExistingWorkPolicy.APPEND_OR_REPLACE)
        ReminderAlarm.set(context, time, afterFiring = true)
    }

    private fun enqueue(wm: WorkManager, delayMillis: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .addTag(WORK_NAME)
            .build()
        wm.enqueueUniqueWork(WORK_NAME, policy, request)
    }
}
