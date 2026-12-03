package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.HabitLength
import app.heartbeat.core.ReminderMath
import app.heartbeat.core.SetupDates
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.ui.theme.Accent
import java.time.LocalDate
import java.time.LocalTime

/**
 * First run, four groups: welcome · habit name · start date + reminder · Start.
 * Insets are applied by the root.
 */
@Composable
fun FirstRunScreen(onDone: (Habit) -> Unit) {
    val today = remember { app.heartbeat.habit.data.AppClock.today() }
    var name by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(today) }
    var reminder by rememberSaveable { mutableStateOf<LocalTime?>(ReminderMath.DEFAULT_TIME) }
    var lastReminder by rememberSaveable { mutableStateOf(ReminderMath.DEFAULT_TIME) }
    var showDate by rememberSaveable { mutableStateOf(false) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    var cue by rememberSaveable { mutableStateOf("") }
    var smallest by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var length by rememberSaveable { mutableStateOf<Int?>(HabitLength.DEFAULT) }
    var showLength by rememberSaveable { mutableStateOf(false) }
    // The Start action is derived from saved state, so it survives rotation during the permission dialog.
    val gate = rememberNotificationGate(hintBeforeAsking = false) {
        onDone(
            Habit(
                name = name.trim(),
                startDate = start,
                reminderTime = reminder,
                cue = cue.trim().ifEmpty { null },
                smallest = smallest.trim().ifEmpty { null },
                why = why.trim().ifEmpty { null },
                lengthDays = length,
            ),
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // 1 · Welcome
            Spacer(Modifier.height(32.dp))
            Text("One habit.", color = Accent.text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("One beat a day.", color = Accent.accent, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Caption("Your habit has a heart. Every day you show up is a beat; miss a few and it goes quiet, come back and it revives.")

            Spacer(Modifier.height(40.dp))

            // 2 · Name
            HabitNameField(value = name, onValueChange = { name = it })
            OptionalField("When (optional)", "After I pour my coffee", cue) { cue = it }
            OptionalField("Smallest version (optional)", "Just one push-up", smallest) { smallest = it }
            OptionalField("Why it matters (optional)", "To feel strong", why) { why = it }

            Spacer(Modifier.height(24.dp))

            // 3 · When
            Group {
                SettingRow(label = "Starts", value = SetupDates.label(start, today), onClick = { showDate = true })
                SettingRow(label = "How long", value = HabitLength.title(length), onClick = { showLength = true })
                ReminderRow(
                    time = reminder,
                    lastTime = lastReminder,
                    onPick = { showTime = true },
                    onChange = { reminder = it },
                    notificationsOff = gate.blocked(reminder),
                )
            }

            Spacer(Modifier.height(24.dp))
        }

        // 4 · Start (pinned to the bottom, above the keyboard)
        AccentButton(
            text = "Start",
            enabled = name.isNotBlank(),
            onClick = { gate.request(reminder) },
        )
    }

    if (showDate) {
        StartDateDialog(
            initial = start,
            today = today,
            onDismiss = { showDate = false },
            onPick = {
                start = it
                showDate = false
            },
        )
    }
    if (showLength) {
        HowLongDialog(
            current = length,
            dayNumber = 1,
            onPick = {
                length = it
                showLength = false
            },
            onDismiss = { showLength = false },
        )
    }
    if (showTime) {
        ReminderTimeDialog(
            initial = reminder ?: lastReminder,
            onDismiss = { showTime = false },
            onPick = { picked ->
                reminder = picked
                if (picked != null) lastReminder = picked
                showTime = false
            },
        )
    }
}

/** Material3 date picker; only today and past days inside the journey window are selectable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartDateDialog(initial: LocalDate, today: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val earliest = SetupDates.earliestStart(today)
    val selectable = remember(today) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                SetupDates.isSelectable(SetupDates.fromPickerMillis(utcTimeMillis), today)

            override fun isSelectableYear(year: Int): Boolean = year in earliest.year..today.year
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = SetupDates.toPickerMillis(initial),
        yearRange = earliest.year..today.year,
        selectableDates = selectable,
    )
    val colors = DatePickerDefaults.colors(containerColor = Accent.surface)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis == null) onDismiss() else onPick(SetupDates.fromPickerMillis(millis))
                },
            ) { Text("Done", color = Accent.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Accent.textSecondary) }
        },
    ) {
        DatePicker(state = state, showModeToggle = false, colors = colors)
    }
}
