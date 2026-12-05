package app.heartbeat.habit.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import app.heartbeat.habit.data.DataChangeListener
import app.heartbeat.habit.data.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Redraw every placed Heartbeat widget. */
suspend fun refreshWidgets(context: Context) {
    HeartbeatWidget().updateAll(context.applicationContext)
    HeartbeatBigWidget().updateAll(context.applicationContext)
    HeartbeatThreadWidget().updateAll(context.applicationContext)
}

/** Hooks widget refresh onto [ServiceLocator]'s data-change listeners. Call once from Application.onCreate. */
object WidgetUpdates {
    private const val TAG = "WidgetUpdates"
    private val installed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        ServiceLocator.listeners += DataChangeListener { context ->
            // Listeners must be quick: Glance updateAll is suspend work, so launch it.
            scope.launch {
                try {
                    refreshWidgets(context)
                } catch (e: Exception) {
                    Log.w(TAG, "Widget refresh failed", e)
                }
            }
        }
    }
}

/** Fire-and-forget widget refresh (dev panel, settings). */
fun refreshWidgetsAsync(context: Context) {
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            refreshWidgets(context)
        } catch (e: Exception) {
            Log.w("WidgetUpdates", "Widget refresh failed", e)
        }
    }
}
