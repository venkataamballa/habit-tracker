package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.ReminderMath
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import java.time.LocalTime

/**
 * Settings, four groups: header · habit (name + reminder) · restart · Save.
 * Insets are applied by the root.
 */
@Composable
fun SettingsScreen(habit: Habit, onSave: (Habit) -> Unit, onRestart: () -> Unit, onBack: () -> Unit) {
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

            Spacer(Modifier.height(48.dp))

            // 3 · Restart
            Text("Start over", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Caption("Clears every beat and begins a new 365-day journey from today.")
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { confirmRestart = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Restart the journey", color = Accent.skipped, fontSize = 15.sp)
            }
            Spacer(Modifier.height(24.dp))
        }

        // 4 · Save
        AccentButton(
            text = "Save",
            enabled = changed && name.isNotBlank(),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            onClick = { gate.request(reminder) },
        )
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
