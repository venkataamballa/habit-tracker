package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.animation.togetherWith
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
 * First run, one question per screen (decided 2026-12-05): habit (required) · when · the least that counts ·
 * why · start, length and reminder. Each question says what the app does with the answer.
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

    var step by rememberSaveable { mutableStateOf(0) }
    androidx.activity.compose.BackHandler(enabled = step > 0) { step = (step - 1).coerceAtLeast(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        // Where you are: five small dots, and Back from the second question on.
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) {
                Text(
                    "Back",
                    color = Accent.textSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.width(64.dp).clickable(role = Role.Button) { step = (step - 1).coerceAtLeast(0) }.padding(vertical = 8.dp),
                )
            } else {
                Spacer(Modifier.width(64.dp))
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(STEPS) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (i == step) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (i <= step) Accent.accent else Accent.lineStrong),
                    )
                }
            }
            Spacer(Modifier.width(64.dp))
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(20.dp))
            // Each question drifts in from the side it comes from, so Next and Back never cut.
            androidx.compose.animation.AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dir = if (targetState >= initialState) 1 else -1
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, delayMillis = 60)) +
                        androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(300)) { dir * it / 8 }) togetherWith
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                },
                label = "step",
            ) { shown ->
            Column {
            when (shown) {
                0 -> {
                    Text("One habit.", color = Accent.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("One beat a day.", color = Accent.accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(28.dp))
                    Question(
                        title = "What habit do you want to build?",
                        use = "Pick one thing. You will log it once a day, and each day you do it is one beat.",
                    )
                    HabitNameField(value = name, onValueChange = { name = it })
                    Example("For example: read 10 pages, walk 15 minutes, meditate.")
                    Example("This is the only question you have to answer.")
                }
                1 -> {
                    Question(
                        title = "When will you do it?",
                        use = "Tie it to something you already do every day. We show it on your home screen as today's plan.",
                    )
                    OptionalField("When", "After dinner", cue) { cue = it }
                    Example("For example: after I pour my coffee, before bed.")
                }
                2 -> {
                    Question(
                        title = "On a really bad day, what is the least you could do?",
                        use = "So a hard day is never a zero. This still earns your beat.",
                    )
                    OptionalField("The least that counts", "One page", smallest) { smallest = it }
                    Example("For example: one push-up, two minutes, one sentence.")
                }
                3 -> {
                    Question(
                        title = "Why does this matter to you?",
                        use = "In your own words. We show it back to you when you return after missed days. Only you see it.",
                    )
                    OptionalField("Why it matters", "To feel calmer at night", why) { why = it }
                    Example("For example: to have more energy, to be a reader again.")
                }
                else -> {
                    Question(
                        title = "Ready when you are",
                        use = "These are already set. Change them only if you want to.",
                    )
                    Text("How long", color = Accent.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val presets = listOf(21, 66, 90)
                        for (d in presets) LengthChip("$d days", selected = length == d) { length = d }
                        val other = length !in presets
                        LengthChip(if (other) HabitLength.title(length) else "More", selected = other) { showLength = true }
                    }
                    Example("66 days is about how long a habit takes to stick for many people. It is different for everyone, and you can change it later.")
                    Spacer(Modifier.height(18.dp))
                    RowCard {
                        SettingRow(label = "Starts", value = SetupDates.label(start, today), onClick = { showDate = true })
                        ReminderRow(
                            time = reminder,
                            lastTime = lastReminder,
                            onPick = { showTime = true },
                            onChange = { reminder = it },
                            notificationsOff = gate.blocked(reminder),
                            order = 1,
                        )
                    }
                }
            }
            }
            }
            Spacer(Modifier.height(24.dp))
        }

        // Pinned to the bottom, above the keyboard.
        val last = step == STEPS - 1
        val answered = when (step) {
            1 -> cue.isNotBlank()
            2 -> smallest.isNotBlank()
            3 -> why.isNotBlank()
            else -> true
        }
        AccentButton(
            text = if (last) "Start" else "Next",
            enabled = name.isNotBlank(),
            onClick = {
                if (last) {
                    gate.request(reminder)
                } else {
                    step = step + 1
                }
            },
        )
        // Questions two to four can be skipped; the space is kept so the button does not jump.
        val skippable = step in 1..3 && !answered
        if (skippable) {
            Text(
                "Skip for now",
                color = Accent.textSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { step = (step + 1).coerceAtMost(STEPS - 1) }.padding(vertical = 12.dp),
            )
        } else {
            Spacer(Modifier.height(44.dp))
        }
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

private const val STEPS = 5

/** One setup question: the question, then straight under it what the app does with the answer. */
@Composable
private fun Question(title: String, use: String) {
    Text(title, color = Accent.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp)
    Text(use, color = Accent.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
}

@Composable
private fun LengthChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Accent.onAccent else Accent.text,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Accent.accent else Accent.surface)
            .then(if (selected) Modifier else Modifier.border(1.dp, Accent.lineStrong, CircleShape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun Example(text: String) {
    Text(text, color = Accent.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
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
