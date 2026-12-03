package app.heartbeat.habit.reminder

import android.content.Context
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.widget.refreshWidgets
import kotlinx.coroutines.flow.first

/** Log today from outside the app (notification action, widget tap). Idempotent. */
object QuickLog {
    suspend fun logToday(context: Context, source: String = app.heartbeat.core.BeatLog.SOURCE_NOTIFICATION) {
        val app = context.applicationContext
        val repo = ServiceLocator.repository(app)
        val today = app.heartbeat.habit.data.AppClock.today()
        val habit = repo.habit.first()
        // Same rule as MainViewModel.logToday: nothing to log before the journey starts.
        if (habit != null && !today.isBefore(habit.startDate)) {
            if (!repo.isLogged(today)) repo.log(today, fixedLater = false, source = source)
        }
        ReminderNotifications.cancel(app)
        refreshWidgets(app)
    }
}
