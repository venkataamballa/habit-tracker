package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.heartbeat.core.BeatScale
import app.heartbeat.core.ReminderMath
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.widget.WidgetPinning
import java.time.LocalTime

/**
 * Settings, four groups: header · habit (name, reminder, Save) · look (beat strength, home-screen widget) ·
 * restart. Insets are applied by the root.
 *
 * Beat strength is applied live and persisted when the slider is released (no Save needed);
 * name and reminder are saved with the Save button.
 */
@Composable
fun SettingsScreen(
    habit: Habit,
    onSave: (Habit) -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    beatScale: Float = BeatScale.DEFAULT,
    onBeatScaleChange: (Float) -> Unit = {},
) {
    var name by rememberSaveable { mutableStateOf(habit.name) }
    var reminder by rememberSaveable { mutableStateOf(habit.reminderTime) }
    var lastReminder by rememberSaveable { mutableStateOf(habit.reminderTime ?: ReminderMath.DEFAULT_TIME) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    var confirmRestart by rememberSaveable { mutableStateOf(false) }
    // The Save action is derived from saved state, so it survives rotation during the permission dialog.
    val gate = rememberNotificationGate(hintBeforeAsking = true) {
        onSave(habit.copy(name = name.trim(), reminderTime = reminder))
    }

    val changed = name.trim() != habit.name || reminder != habit.reminderTime

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        // 1 · Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Text("Settings", color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(24.dp))

            // 2 · Habit
            HabitNameField(value = name, onValueChange = { name = it })
            Spacer(Modifier.height(12.dp))
            ReminderRow(
                time = reminder,
                lastTime = lastReminder,
                onPick = { showTime = true },
                onChange = { reminder = it },
                notificationsOff = gate.blocked(reminder),
            )
            Spacer(Modifier.height(16.dp))
            AccentButton(
                text = "Save",
                enabled = changed && name.isNotBlank(),
                onClick = { gate.request(reminder) },
            )

            Spacer(Modifier.height(40.dp))

            // 3 · Look: beat strength + home-screen widget
            BeatStrength(initial = beatScale, onChange = onBeatScaleChange)
            Spacer(Modifier.height(8.dp))
            AddWidgetRow()

            Spacer(Modifier.height(40.dp))

            // 4 · Restart
            Text("Start over", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Caption("Clears every beat and begins a new 365-day journey from today.")
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { confirmRestart = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Restart the journey", color = Accent.skipped, fontSize = 15.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showTime) {
        ReminderTimeDialog(
            initial = reminder ?: lastReminder,
            onDismiss = { showTime = false },
            onPick = { picked: LocalTime? ->
                reminder = picked
                if (picked != null) lastReminder = picked
                showTime = false
            },
        )
    }

    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            containerColor = Accent.surface,
            title = { Text("Restart the journey?", color = Accent.text) },
            text = {
                Text(
                    "Every beat so far is cleared and day 1 starts today. This can't be undone.",
                    color = Accent.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestart = false
                    onRestart()
                }) { Text("Restart", color = Accent.accent) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) {
                    Text("Keep going", color = Accent.textSecondary)
                }
            },
        )
    }
}

/** "Beat strength" slider with a live preview of one beat at that strength. */
@Composable
private fun BeatStrength(initial: Float, onChange: (Float) -> Unit) {
    var value by rememberSaveable { mutableFloatStateOf(BeatScale.clamp(initial)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Beat strength", color = Accent.textSecondary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(BeatScale.label(value), color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = value,
            onValueChange = { value = BeatScale.clamp(it) },
            onValueChangeFinished = { onChange(value) },
            valueRange = BeatScale.MIN..BeatScale.MAX,
            steps = 14, // 5% steps
            colors = SliderDefaults.colors(
                thumbColor = Accent.accent,
                activeTrackColor = Accent.accent,
                inactiveTrackColor = Accent.line,
                activeTickColor = Accent.accent,
                inactiveTickColor = Accent.line,
            ),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "Beat strength" },
        )
        Spacer(Modifier.width(16.dp))
        Canvas(Modifier.size(width = 72.dp, height = 40.dp)) {
            val pts = BeatScale.previewPoints(size.width, size.height, value)
            val path = Path().apply {
                moveTo(pts[0], pts[1])
                var i = 2
                while (i + 1 < pts.size) {
                    lineTo(pts[i], pts[i + 1])
                    i += 2
                }
            }
            drawPath(
                path = path,
                color = Accent.accent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** "Add widget to home screen": launcher pin request, or the manual steps when pinning isn't supported. */
@Composable
private fun AddWidgetRow() {
    val context = LocalContext.current
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    val placed = remember(resumes) { WidgetPinning.isPlaced(context) }
    var showManual by rememberSaveable { mutableStateOf(false) }

    SettingRow(
        label = "Add widget to home screen",
        value = if (placed) "Added" else "",
        onClick = { if (!WidgetPinning.requestPin(context)) showManual = true },
    )
    if (showManual) {
        Caption("Long-press your home screen → Widgets → Heartbeat", Modifier.padding(horizontal = 4.dp))
    }
}
