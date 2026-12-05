package app.heartbeat.habit.widget

import app.heartbeat.core.BeatLog
import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import app.heartbeat.habit.reminder.QuickLog

/** Widget tap while today is pending: log today (idempotent), clear the reminder, refresh widgets. */
class LogTodayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        QuickLog.logToday(context, BeatLog.SOURCE_WIDGET)
    }
}
