package app.heartbeat.habit.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.Stats
import app.heartbeat.core.StatsFormat
import app.heartbeat.core.WeekdayBar
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale

/**
 * Stats: four groups – header, hit rate (hero), streaks + days left, done by weekday.
 * Insets are applied by the root, so no system-bar padding here.
 */
@Composable
fun StatsScreen(stats: Stats, habitName: String, home: HomeState? = null, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        // 1 · Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Text(
                text = habitName,
                color = Accent.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = home?.report?.dayLine ?: "Day ${stats.dayNumber} of ${stats.journeyLength}",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 16.dp),
            )
        }

        Column(Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(40.dp))

            // 2 · Hit rate
            HitRate(stats)

            Spacer(Modifier.height(48.dp))

            // 3 · Streaks and days left
            Row(Modifier.fillMaxWidth()) {
                Figure(
                    value = stats.currentStreak.toString(),
                    label = "current streak",
                    highlight = stats.currentStreak > 0,
                    modifier = Modifier.weight(1f),
                )
                Figure(
                    value = stats.bestStreak.toString(),
                    label = "best streak",
                    highlight = false,
                    modifier = Modifier.weight(1f),
                )
                Figure(
                    value = stats.daysLeft.toString(),
                    label = if (stats.daysLeft == 1) "day left" else "days left",
                    highlight = false,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(48.dp))

            // 4 · Done by weekday
            Text("Done by weekday", color = Accent.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            WeekdayChart(stats)
            Spacer(Modifier.height(40.dp))

            // 5 · Your heart
            if (home != null) HeartGroup(home)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HitRate(stats: Stats) {
    val started = stats.countedDays > 0
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = StatsFormat.hitRate(stats),
            color = if (started) Accent.accent else Accent.textSecondary,
            fontSize = 96.sp,
            lineHeight = 100.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Text("hit rate", color = Accent.text, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        val detail = when {
            !started -> "Counts from your first logged day"
            stats.currentStreak > 0 && stats.currentStreak == stats.bestStreak ->
                "${StatsFormat.beats(stats.totalBeats)} in ${StatsFormat.days(stats.countedDays)} · on your best run"
            else -> "${StatsFormat.beats(stats.totalBeats)} in ${StatsFormat.days(stats.countedDays)}"
        }
        Text(detail, color = Accent.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Figure(value: String, label: String, highlight: Boolean, modifier: Modifier = Modifier, size: Int = 32) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = if (highlight) Accent.accent else Accent.text,
            fontSize = size.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(label, color = Accent.textSecondary, fontSize = 13.sp)
    }
}

/** Seven small bars, Monday first. The best weekday is accent, others dim, no-data days a stub. */
@Composable
private fun WeekdayChart(stats: Stats) {
    val bars: List<WeekdayBar> = StatsFormat.weekdayBars(stats.byWeekday)
    val description = bars.joinToString(", ") { bar ->
        val day = bar.day.getDisplayName(DayTextStyle.FULL, Locale.getDefault())
        val s = stats.byWeekday[bar.day]
        // Same rounding as the hit rate (StatsFormat.percent), so the spoken numbers match the screen.
        if (bar.hasData && s != null) "$day ${StatsFormat.percent(s.done, s.total)}" else "$day no data yet"
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            val n = bars.size
            if (n == 0) return@Canvas
            val slot = size.width / n
            val barWidth = minOf(slot * 0.42f, 18.dp.toPx())
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
            val stub = 3.dp.toPx()
            bars.forEachIndexed { i, bar ->
                val left = slot * i + (slot - barWidth) / 2f
                // Full-height track so heights read against 100%.
                drawRoundRect(
                    color = Accent.surface,
                    topLeft = Offset(left, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius,
                )
                val h = if (bar.hasData) maxOf(stub, size.height * bar.height) else stub
                val color = when {
                    !bar.hasData -> Accent.line
                    bar.best -> Accent.accent
                    else -> Accent.dim2
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, size.height - h),
                    size = Size(barWidth, h),
                    cornerRadius = radius,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            bars.forEach { bar ->
                Text(
                    text = bar.label,
                    color = if (bar.best) Accent.accent else Accent.textSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Heart facts: badge, CPR held, comebacks made, and the habit-strength check trend. */
@Composable
private fun HeartGroup(home: HomeState) {
    val comebacks = home.logs.count { it.source !in setOf("tap", "backfill", "notification", "widget", "pacemaker") }
    Text("Your heart", color = Accent.textSecondary, fontSize = 13.sp)
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth()) {
        Figure(value = home.report.label.label, label = "heart", highlight = true, modifier = Modifier.weight(1.4f), size = 20)
        Figure(value = home.report.cprHeld.toString(), label = "CPR held", highlight = false, modifier = Modifier.weight(1f))
        Figure(value = home.prefs.revived.size.toString(), label = "CPR used", highlight = false, modifier = Modifier.weight(1f))
        Figure(value = comebacks.toString(), label = if (comebacks == 1) "recovery" else "recoveries", highlight = false, modifier = Modifier.weight(1f))
    }
    if (home.checks.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        Text("How automatic it feels", color = Accent.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        home.checks.sortedBy { it.date }.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(c.date.toString(), color = Accent.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("${(c.score * 100).toInt()}%", color = Accent.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
