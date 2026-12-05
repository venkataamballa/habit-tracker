package app.heartbeat.habit.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** "Arc", small. */
class HeartbeatWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeartbeatWidget()
}

/** "Bars", wide (the old Big number receiver). */
class HeartbeatBigWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeartbeatBigWidget()
}

/** "Thread", wide. */
class HeartbeatThreadWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeartbeatThreadWidget()
}
