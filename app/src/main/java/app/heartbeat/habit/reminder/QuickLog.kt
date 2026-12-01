package app.heartbeat.habit.reminder

import android.content.Context
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.widget.refreshWidgets
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Log today from outside the app (notification action, widget tap). Idempotent. */
object QuickLog {
    suspend fun logToday(context: Context) {
        val app = context.applicationContext
        val repo = ServiceLocator.repository(app)
        val today = LocalDate.now()
        val habit = repo.habit.first()
        // Same rule as MainViewModel.logToday: nothing to log before the journey starts.
        if (habit != null && !today.isBefore(habit.startDate)) {
            repo.log(today, fixedLater = false)
        }
        ReminderNotifications.cancel(app)
        refreshWidgets(app)
    }
}
