package app.heartbeat.habit.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.Day
import app.heartbeat.core.DayKind
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import java.time.format.DateTimeFormatter

private val RANGE = DateTimeFormatter.ofPattern("d MMM")

/**
 * History, the "Pulse range": every lap of the habit as one heartbeat strip, newest first. Opened by tapping
 * the inner tree rings on Orbit. View only; logging stays on Orbit.
 */
@Composable
fun HistoryScreen(home: HomeState, onBack: () -> Unit) {
    val laps = remember(home.ring, home.finishedLaps) {
        (home.finishedLaps + listOf(home.ring)).filter { it.isNotEmpty() }.reversed()
    }
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Text("Pulse range", color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "${home.report.totalBeats} beats",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 16.dp),
            )
        }
        Legend(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            items(laps.size) { i ->
                val lap = laps[i]
                LapStrip(
                    title = if (i == 0) "This lap" else "Lap ${laps.size - i}",
                    days = lap,
                )
            }
        }
    }
}

@Composable
private fun LapStrip(title: String, days: List<Day>) {
    val beats = days.count { it.kind == DayKind.BEAT }
    val range = "${days.first().date.format(RANGE)} to ${days.last().date.format(RANGE)}"
    val accent = Accent.accent
    val skipped = Accent.skipped
    val gold = Accent.gold
    val dim = Accent.dim2
    val line = Accent.line
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$title, $range, $beats beats" },
    ) {
        Row {
            Text(title, color = Accent.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("$beats of ${days.size}", color = Accent.textSecondary, fontSize = 13.sp)
        }
        Text(range, color = Accent.textSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val n = maxOf(days.size, 30)
            val step = size.width / n
            val base = size.height * 0.75f
            drawLine(line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            days.forEachIndexed { i, d ->
                val x = step * (i + 0.5f)
                when (d.kind) {
                    DayKind.BEAT -> {
                        val h = size.height * 0.7f * d.height.coerceIn(0.25f, 1f)
                        drawLine(accent, Offset(x, base), Offset(x, base - h), maxOf(2f, step * 0.35f), StrokeCap.Round)
                    }
                    DayKind.REVIVED -> drawLine(gold, Offset(x, base), Offset(x, base - size.height * 0.25f), maxOf(2f, step * 0.35f), StrokeCap.Round)
                    DayKind.SKIPPED -> drawLine(skipped, Offset(x - step * 0.4f, base), Offset(x + step * 0.4f, base), 3f, StrokeCap.Round)
                    DayKind.PAUSED -> drawCircle(dim, 2.dp.toPx(), Offset(x, base))
                    DayKind.PENDING -> drawCircle(accent.copy(alpha = 0.5f), 3.dp.toPx(), Offset(x, base))
                }
            }
        }
    }
}

@Composable
private fun Legend(modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Key(Accent.accent, "beat")
        Key(Accent.gold, "saved by CPR")
        Key(Accent.skipped, "missed")
        Key(Accent.dim2, "paused")
    }
}

@Composable
private fun Key(color: Color, label: String) {
    Canvas(Modifier.size(8.dp)) { drawCircle(color) }
    Text(label, color = Accent.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, end = 12.dp))
}
