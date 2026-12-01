package app.heartbeat.habit

import android.app.Application
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.reminder.ReminderNotifications
import app.heartbeat.habit.widget.WidgetUpdates

/**
 * Application entry point. Register app-wide hooks here (e.g. widget refresh via
 * `ServiceLocator.listeners += ...`, notification channels).
 */
class HeartbeatApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Warm up the single repository instance (the database opens lazily on first query).
        ServiceLocator.repository(this)
        // Developer C: widget refresh + reminder-notification cleanup on every data change.
        WidgetUpdates.install()
        ReminderNotifications.install(this)
    }
}
