package app.heartbeat.habit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** "Add widget to home screen" from Settings (AppWidgetManager pinning, API 26+ = minSdk). */
object WidgetPinning {
    private fun provider(context: Context) = ComponentName(context, HeartbeatWidgetReceiver::class.java)

    /** True when at least one Heartbeat widget is on a home screen. */
    fun isPlaced(context: Context): Boolean =
        try {
            AppWidgetManager.getInstance(context).getAppWidgetIds(provider(context)).isNotEmpty()
        } catch (e: RuntimeException) {
            false
        }

    /**
     * Asks the launcher to pin the widget (it shows its own confirmation). Returns false when the launcher
     * does not support pinning; the caller then shows the manual steps.
     */
    fun requestPin(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return try {
            manager.requestPinAppWidget(provider(context), null, null)
        } catch (e: IllegalStateException) {
            // Thrown when the caller is not in the foreground; fall back to the manual steps.
            false
        }
    }
}
