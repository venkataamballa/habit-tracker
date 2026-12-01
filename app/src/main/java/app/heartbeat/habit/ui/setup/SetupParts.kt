package app.heartbeat.habit.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.heartbeat.core.ReminderMath
import app.heartbeat.habit.ui.theme.Accent
import java.time.LocalTime

/** Longest habit name accepted (keeps the Orbit header on one line). */
internal const val MAX_NAME_LENGTH = 40

/** Habit-name field shared by first run and settings. */
@Composable
internal fun HabitNameField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(MAX_NAME_LENGTH)) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Habit") },
        placeholder = { Text("e.g. Read 10 pages") },
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Accent.text,
            unfocusedTextColor = Accent.text,
            focusedContainerColor = Accent.surface,
            unfocusedContainerColor = Accent.surface,
            cursorColor = Accent.accent,
            focusedBorderColor = Accent.accent,
            unfocusedBorderColor = Accent.line,
            focusedLabelColor = Accent.accent,
            unfocusedLabelColor = Accent.textSecondary,
            focusedPlaceholderColor = Accent.textSecondary,
            unfocusedPlaceholderColor = Accent.textSecondary,
        ),
    )
}

/** A tappable "label · value" row, at least 56dp tall. */
@Composable
internal fun SettingRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Accent.textSecondary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (trailing != null) {
            Row(Modifier.padding(start = 12.dp)) { trailing() }
        }
    }
}

/**
 * Reminder row: shows the time (or "Off"); tapping opens the time picker, the switch turns it off/on.
 * [lastTime] is what the switch restores when turned back on.
 */
@Composable
internal fun ReminderRow(time: LocalTime?, lastTime: LocalTime, onPick: () -> Unit, onChange: (LocalTime?) -> Unit) {
    SettingRow(
        label = "Daily reminder",
        value = if (time == null) "Off" else ReminderMath.formatTime(time),
        onClick = onPick,
        trailing = {
            Switch(
                checked = time != null,
                onCheckedChange = { on -> onChange(if (on) lastTime else null) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Accent.onAccent,
                    checkedTrackColor = Accent.accent,
                    checkedBorderColor = Accent.accent,
                    uncheckedThumbColor = Accent.textSecondary,
                    uncheckedTrackColor = Accent.background,
                    uncheckedBorderColor = Accent.lineStrong,
                ),
            )
        },
    )
}

/** Material3 TimePicker in a dialog. "No reminder" clears it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderTimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime?) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("Daily reminder", color = Accent.text) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) {
                Text("Set", color = Accent.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = { onPick(null) }) {
                Text("No reminder", color = Accent.textSecondary)
            }
        },
    )
}

/** The one accent pill per screen (≥ 48dp; 56dp to sit with Orbit's 58dp button). */
@Composable
internal fun AccentButton(text: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent.accent,
            contentColor = Accent.onAccent,
            disabledContainerColor = Accent.surface,
            disabledContentColor = Accent.textSecondary,
        ),
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Small secondary caption under a group. */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Accent.textSecondary, fontSize = 13.sp, modifier = modifier)
}

/** Vertical stack with the setup screens' rhythm. */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

/**
 * Returns `gate(reminderTime) { proceed() }`: on Android 13+ it asks for POST_NOTIFICATIONS first when a
 * reminder is set and the permission is missing; [proceed] runs whatever the answer (the app works
 * without notifications, the reminder just stays silent).
 */
@Composable
internal fun rememberNotificationPermissionGate(): (LocalTime?, () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val next = pending
        pending = null
        next?.invoke()
    }
    return remember(context, launcher) {
        { time: LocalTime?, proceed: () -> Unit ->
            val needs = time != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            if (needs) {
                pending = proceed
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                proceed()
            }
        }
    }
}
