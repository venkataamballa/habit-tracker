package app.heartbeat.habit.ui.setup

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
    order: Int = 0,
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
        Text(value, color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        TapArrow(order)
        if (trailing != null) {
            Row(Modifier.padding(start = 12.dp)) { trailing() }
        }
    }
}

/**
 * The amber arrow that says "this row opens" (row style C, decided 2026-12-05). When the screen opens it
 * gives one small lub-dub nudge, a moment later for each row down the list, then stays still.
 */
@Composable
internal fun TapArrow(order: Int = 0) {
    val context = LocalContext.current
    val still = remember(context) {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (e: Exception) {
            false
        }
    }
    val nudge = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        kotlinx.coroutines.delay(250L + 70L * order)
        nudge.animateTo(1f, androidx.compose.animation.core.tween(170))
        nudge.animateTo(0f, androidx.compose.animation.core.tween(160))
        nudge.animateTo(0.6f, androidx.compose.animation.core.tween(150))
        nudge.animateTo(0f, androidx.compose.animation.core.tween(180))
    }
    val color = Accent.accent
    androidx.compose.foundation.Canvas(
        Modifier
            .padding(start = 10.dp)
            .size(width = 9.dp, height = 14.dp)
            .graphicsLayer { translationX = nudge.value * 5.dp.toPx() },
    ) {
        val w = 2.dp.toPx()
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        drawLine(color, androidx.compose.ui.geometry.Offset(w, w), androidx.compose.ui.geometry.Offset(size.width - w, size.height / 2f), w, cap)
        drawLine(color, androidx.compose.ui.geometry.Offset(size.width - w, size.height / 2f), androidx.compose.ui.geometry.Offset(w, size.height - w), w, cap)
    }
}

/** One tidy card around a group of rows (and their captions). */
@Composable
internal fun RowCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Accent.surface)
            .border(1.dp, Accent.line, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 2.dp),
    ) { content() }
}

/**
 * Reminder row: shows the time (or "Off"); tapping opens the time picker, the switch turns it off/on.
 * [lastTime] is what the switch restores when turned back on.
 */
@Composable
internal fun ReminderRow(
    time: LocalTime?,
    lastTime: LocalTime,
    onPick: () -> Unit,
    onChange: (LocalTime?) -> Unit,
    notificationsOff: Boolean = false,
    order: Int = 0,
) {
    Column(Modifier.fillMaxWidth()) {
        SettingRow(
            label = "Daily reminder",
            value = if (time == null) "Off" else ReminderMath.formatTime(time),
            onClick = onPick,
            order = order,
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
        if (notificationsOff) NotificationsOffHint()
    }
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
 * POST_NOTIFICATIONS handling for the setup screens.
 *
 * [request] runs the screen's [onProceed] right away, or (Android 13+, reminder set, permission missing) after
 * the system dialog, whatever the answer. The action itself is NOT stored: the screen derives it from its own
 * saved state each time, and only the "waiting for the answer" flag is saved, so a rotation while the dialog
 * is up still completes Start/Save.
 */
internal class NotificationGate(
    val request: (LocalTime?) -> Unit,
    /** True when a set reminder could not be shown (permission denied or app notifications turned off). */
    val blocked: (LocalTime?) -> Boolean,
)

/**
 * @param hintBeforeAsking show [NotificationGate.blocked] even if this screen never asked (Settings: first run
 *   already asked). First run passes false so the hint doesn't appear before the user was ever asked.
 */
@Composable
internal fun rememberNotificationGate(hintBeforeAsking: Boolean, onProceed: () -> Unit): NotificationGate {
    val context = LocalContext.current
    val proceed by rememberUpdatedState(onProceed)
    var awaiting by rememberSaveable { mutableStateOf(false) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Bumped on every resume so the hint follows changes made in system settings.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        asked = true
        resumes++
        if (awaiting) {
            awaiting = false
            proceed()
        }
    }

    val enabled = remember(resumes) { notificationsAllowed(context) }
    return NotificationGate(
        request = { time ->
            val needsAsk = time != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            if (needsAsk) {
                awaiting = true
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                proceed()
            }
        },
        blocked = { time -> time != null && !enabled && (asked || hintBeforeAsking) },
    )
}

private fun notificationsAllowed(context: Context): Boolean {
    val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

/** One-line hint under the reminder row; tapping opens the app's notification settings. */
@Composable
internal fun NotificationsOffHint() {
    val context = LocalContext.current
    Text(
        text = "Notifications are off for Heartbeat",
        color = Accent.skipped,
        fontSize = 13.sp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    // No settings screen to open: the hint still explains why nothing arrives.
                }
            }
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 4.dp),
    )
}
