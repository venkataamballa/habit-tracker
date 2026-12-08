package app.heartbeat.habit

import app.heartbeat.habit.dev.Dev
import app.heartbeat.habit.dev.DevToolsFactory
import android.app.Application
import android.util.Log
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.reminder.ReminderNotifications
import app.heartbeat.habit.reminder.ReminderScheduler
import app.heartbeat.habit.widget.WidgetUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Application entry point. Register app-wide hooks here (e.g. widget refresh via
 * `ServiceLocator.listeners += ...`, notification channels).
 */
class HeartbeatApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Developer mode (debug builds only; release gets the no-op). Must come before any data access.
        Dev.tools = DevToolsFactory.create()
        Dev.tools.install(this)
        // Warm up the single repository instance (the database opens lazily on first query).
        ServiceLocator.repository(this)
        // Developer C: widget refresh + reminder-notification cleanup on every data change.
        WidgetUpdates.install()
        ReminderNotifications.install(this)
        app.heartbeat.habit.wallpaper.HabitWallpaper.install(this)
        // Re-arm the daily reminder if WorkManager lost it (backup restore, failed run). KEEP = no-op otherwise.
        appScope.launch {
            try {
                val time = ServiceLocator.repository(this@HeartbeatApp).habit.first()?.reminderTime
                if (time != null) ReminderScheduler.ensureScheduled(this@HeartbeatApp, time)
            } catch (e: Exception) {
                Log.w("HeartbeatApp", "Could not check the reminder", e)
            }
        }
    }
}
