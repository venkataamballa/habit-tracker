package app.heartbeat.habit.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** "Log it" on the reminder notification: logs today, cancels the notification, refreshes the widget. */
class LogTodayReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_LOG_TODAY) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // goAsync gives us ~10 s; stay well inside it.
                withTimeoutOrNull(8_000L) { QuickLog.logToday(app) }
            } catch (e: Exception) {
                Log.w(TAG, "Logging today from the notification failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_LOG_TODAY = "app.heartbeat.habit.action.LOG_TODAY"
        private const val TAG = "LogTodayReceiver"
    }
}
