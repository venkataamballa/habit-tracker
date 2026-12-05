package app.heartbeat.habit.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.heartbeat.core.ReminderMath
import app.heartbeat.habit.data.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * The on-time half of the daily reminder (2026-12-05): an alarm that is allowed to fire while the phone is
 * idle, so the reminder does not wait for the phone to wake up. WorkManager stays as the backup that also
 * survives a reboot; whichever runs first reminds, the other finds the day already reminded.
 */
object ReminderAlarm {
    private const val REQUEST = 20
    const val ACTION_FIRE = "app.heartbeat.habit.action.REMINDER_ALARM"

    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST,
        Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Arm (or move) the alarm to the next [time]; [afterFiring] skips the occurrence that just fired. */
    fun set(context: Context, time: LocalTime, afterFiring: Boolean = false) {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val now = ZonedDateTime.now()
        val delay = if (afterFiring) ReminderMath.delayAfterFiring(now, time) else ReminderMath.delayMillis(now, time)
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delay, intent(app))
        } catch (e: Exception) {
            Log.w("ReminderAlarm", "Could not set the reminder alarm", e)
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        app.getSystemService(AlarmManager::class.java)?.cancel(intent(app))
    }
}

/** Fires at the reminder time, and after a reboot or an app update puts the alarm back. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val fire = intent.action == ReminderAlarm.ACTION_FIRE
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) {
                    if (fire) {
                        val time = ReminderRun.fire(app)
                        if (time != null) ReminderAlarm.set(app, time, afterFiring = true)
                    } else {
                        // Boot or app update: alarms are gone, put the next one back.
                        val time = ServiceLocator.repository(app).habit.first()?.reminderTime
                        if (time != null) {
                            ReminderAlarm.set(app, time)
                            ReminderScheduler.ensureScheduled(app, time)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("ReminderAlarm", "Reminder alarm failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}
