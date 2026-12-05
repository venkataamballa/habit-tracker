package app.heartbeat.habit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** "Add widget to home screen" from Settings (AppWidgetManager pinning, API 26+ = minSdk). */
object WidgetPinning {
    private fun provider(context: Context, style: WidgetStyle) = ComponentName(
        context,
        when (style) {
            WidgetStyle.ARC -> HeartbeatWidgetReceiver::class.java
            WidgetStyle.BARS -> HeartbeatBigWidgetReceiver::class.java
            WidgetStyle.THREAD -> HeartbeatThreadWidgetReceiver::class.java
        },
    )

    /** True when at least one Heartbeat widget, of any style, is on a home screen. */
    fun isPlaced(context: Context): Boolean =
        try {
            val manager = AppWidgetManager.getInstance(context)
            WidgetStyle.entries.any { manager.getAppWidgetIds(provider(context, it)).isNotEmpty() }
        } catch (e: RuntimeException) {
            false
        }

    /** True when the home tip may offer a widget: the launcher can add one in a tap and none is placed yet. */
    fun canOffer(context: Context): Boolean =
        try {
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported && !isPlaced(context)
        } catch (e: RuntimeException) {
            false
        }

    /**
     * Asks the launcher to pin the chosen widget (it shows its own confirmation). Returns false when the
     * launcher does not support pinning; the caller then shows the manual steps.
     */
    fun requestPin(context: Context, style: WidgetStyle): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return try {
            manager.requestPinAppWidget(provider(context, style), null, null)
        } catch (e: IllegalStateException) {
            // Thrown when the caller is not in the foreground; fall back to the manual steps.
            false
        }
    }
}
