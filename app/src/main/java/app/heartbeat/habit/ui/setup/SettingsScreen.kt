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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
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
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.BuildConfigInfo
import app.heartbeat.habit.dev.Dev
import app.heartbeat.core.HabitLength
import app.heartbeat.habit.ui.theme.ThemeMode
import androidx.compose.foundation.clickable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.widget.WidgetPinning
import app.heartbeat.habit.ui.common.WidgetChooser
import java.time.LocalTime

/** Everything Settings can ask the app to do. */
class SettingsActions(
    val onSave: (Habit) -> Unit = {},
    val onRestart: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onBeatScaleChange: (Float) -> Unit = {},
    val onLength: (Int?) -> Unit = {},
    val onOpenAppearance: () -> Unit = {},
    val onOpenComeback: () -> Unit = {},
    val onDayEnds: (Int) -> Unit = {},
)

/**
 * Settings: habit (name, cue, smallest version, why, reminder, Save) · How long · look (Appearance, beat
 * strength, widget) · Comeback rituals · start over (Restart, Delete habit) · version (tap 7 times in a debug
 * build for developer mode). Insets are applied by the root.
 */
@Composable
fun SettingsScreen(home: HomeState, actions: SettingsActions) {
    val habit = home.habit
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(habit.name) }
    var cue by rememberSaveable { mutableStateOf(habit.cue.orEmpty()) }
    var smallest by rememberSaveable { mutableStateOf(habit.smallest.orEmpty()) }
    var why by rememberSaveable { mutableStateOf(habit.why.orEmpty()) }
    var reminder by rememberSaveable { mutableStateOf(habit.reminderTime) }
    var lastReminder by rememberSaveable { mutableStateOf(habit.reminderTime ?: ReminderMath.DEFAULT_TIME) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    var showLength by rememberSaveable { mutableStateOf(false) }
    var showDayEnds by rememberSaveable { mutableStateOf(false) }
    var confirmRestart by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var versionTaps by rememberSaveable { mutableIntStateOf(0) }
    val gate = rememberNotificationGate(hintBeforeAsking = true) {
        actions.onSave(habit.copy(name = name.trim(), reminderTime = reminder, cue = cue, smallest = smallest, why = why))
    }

    val changed = name.trim() != habit.name || reminder != habit.reminderTime ||
        cue.trim() != habit.cue.orEmpty() || smallest.trim() != habit.smallest.orEmpty() || why.trim() != habit.why.orEmpty()

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(actions.onBack)
            Text("Settings", color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            HabitNameField(value = name, onValueChange = { name = it })
            Spacer(Modifier.height(8.dp))
            OptionalField("After I…", "e.g. after dinner", cue) { cue = it }
            OptionalField("On a hard day, the least that counts is…", "e.g. one page", smallest) { smallest = it }
            OptionalField("Why this matters", "Optional", why) { why = it }
            Spacer(Modifier.height(8.dp))
            RowCard {
            ReminderRow(
                time = reminder,
                lastTime = lastReminder,
                onPick = { showTime = true },
                onChange = { reminder = it },
                notificationsOff = gate.blocked(reminder),
            )
                TestReminderRow(habit)
            }
            Spacer(Modifier.height(12.dp))
            AccentButton(text = "Save", enabled = changed && name.isNotBlank(), onClick = { gate.request(reminder) })

            Spacer(Modifier.height(28.dp))
            RowCard {
                SettingRow(label = "How long", value = HabitLength.title(habit.lengthDays), onClick = { showLength = true }, order = 2)
                Caption(home.report.dayLine + if (home.report.effectiveLength != null && home.report.effectiveLength != habit.lengthDays) " (paused days move the end back)" else "", Modifier.padding(start = 4.dp, bottom = 10.dp))
                SettingRow(label = "Day ends at", value = dayEndsLabel(home.prefs.dayEndsHour), onClick = { showDayEnds = true }, order = 3)
                Caption(if (home.prefs.dayEndsHour == 0) "A new day starts at midnight." else "A beat logged before ${dayEndsLabel(home.prefs.dayEndsHour)} still counts for the evening before.", Modifier.padding(start = 4.dp, bottom = 10.dp))
            }

            Spacer(Modifier.height(20.dp))
            RowCard {
                SettingRow(label = "Appearance", value = appearanceLabel(home.prefs.palette, home.prefs.mode), onClick = actions.onOpenAppearance, order = 4)
                BeatStrength(initial = home.prefs.beatScale, onChange = actions.onBeatScaleChange)
                Spacer(Modifier.height(4.dp))
                AddWidgetRow(showName = home.prefs.widgetName)
                WallpaperRow(home.prefs)
            }

            Spacer(Modifier.height(20.dp))
            RowCard {
                SettingRow(
                    label = "Revivals",
                    value = if (home.prefs.ritualsOn) "On" else "Off",
                    onClick = actions.onOpenComeback,
                    order = 7,
                )
                Caption("Revivals, CPR moment, tap instead of hold, paused days.", Modifier.padding(start = 4.dp, bottom = 10.dp))
            }

            Spacer(Modifier.height(32.dp))
            Text("Start over", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Caption("Restart clears every beat and begins again from today. Delete removes the habit completely.")
            Row {
                TextButton(onClick = { confirmRestart = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Restart the journey", color = Accent.skipped, fontSize = 15.sp)
                }
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Delete habit", color = Accent.skipped, fontSize = 15.sp)
                }
            }

            Spacer(Modifier.height(24.dp))
            val version = remember { BuildConfigInfo.version(context) }
            Text(
                "Heartbeat $version",
                color = Accent.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { versionTaps++ }
                    .padding(vertical = 8.dp),
            )
            if (Dev.tools.available && (versionTaps >= 7 || Dev.tools.isOn(context))) {
                val on = Dev.tools.isOn(context)
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Developer mode", color = Accent.text, fontSize = 15.sp)
                        Caption("Debug build only. Uses its own test data; turning it on or off restarts the app.")
                    }
                    Switch(
                        checked = on,
                        onCheckedChange = { Dev.tools.setOn(context, it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent.accent, checkedThumbColor = Accent.onAccent),
                    )
                }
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
    if (showDayEnds) {
        DayEndsDialog(current = home.prefs.dayEndsHour, onPick = { showDayEnds = false; actions.onDayEnds(it) }, onDismiss = { showDayEnds = false })
    }
    if (showLength) {
        HowLongDialog(
            current = habit.lengthDays,
            dayNumber = home.report.dayNumber,
            onPick = {
                actions.onLength(it)
                showLength = false
            },
            onDismiss = { showLength = false },
        )
    }
    if (confirmRestart) {
        ConfirmDialog(
            title = "Restart the journey?",
            text = "Every beat so far is cleared and day 1 starts today. This can't be undone.",
            confirm = "Restart",
            onConfirm = {
                confirmRestart = false
                actions.onRestart()
            },
            onDismiss = { confirmRestart = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this habit?",
            text = "The habit, every beat and its reminder are removed, and you start again from the beginning. This can't be undone.",
            confirm = "Delete",
            onConfirm = {
                confirmDelete = false
                actions.onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

internal fun appearanceLabel(palette: String, mode: String): String =
    (if (palette == "neon") "Neon green" else "Amber") + " · " + ThemeMode.ofKey(mode).title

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
private fun AddWidgetRow(showName: Boolean) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    val placed = remember(resumes) { WidgetPinning.isPlaced(context) }
    var showManual by rememberSaveable { mutableStateOf(false) }

    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        label = "Add widget to home screen",
        value = if (placed) "Added" else "3 styles",
        onClick = { choosing = true },
        order = 5,
    )
    if (showManual) {
        Caption("Long-press your home screen → Widgets → Heartbeat", Modifier.padding(horizontal = 4.dp))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Show habit name on widget", color = Accent.text, fontSize = 15.sp)
            Caption("Turn off if you would rather people near your phone did not see it.")
        }
        Switch(
            checked = showName,
            onCheckedChange = { on ->
                val appCtx = context.applicationContext
                scope.launch {
                    app.heartbeat.habit.data.ServiceLocator.prefs(appCtx).update { it.copy(widgetName = on) }
                    app.heartbeat.habit.widget.refreshWidgets(appCtx)
                }
            },
            colors = SwitchDefaults.colors(checkedTrackColor = Accent.accent, checkedThumbColor = Accent.onAccent),
        )
    }
    if (choosing) {
        WidgetChooser(
            onPick = { style ->
                choosing = false
                if (!WidgetPinning.requestPin(context, style)) showManual = true
            },
            onDismiss = { choosing = false },
        )
    }
}

/** "Wallpaper and lock screen": the habit's whole length as the phone's wallpaper, in one of four designs. */
@Composable
private fun WallpaperRow(prefs: app.heartbeat.habit.data.PrefsState) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    SettingRow(
        label = "Wallpaper and lock screen",
        value = if (prefs.wallpaperOn) app.heartbeat.habit.wallpaper.WallpaperStyle.ofKey(prefs.wallpaperStyle).title else "4 designs",
        onClick = { choosing = true },
        order = 6,
    )
    Caption(
        note ?: if (prefs.wallpaperOn) "Redraws itself when you log and when the day ends." else "A picture of every day of your habit, kept up to date for you.",
        Modifier.padding(start = 4.dp, bottom = 10.dp),
    )
    if (choosing) {
        app.heartbeat.habit.ui.common.WallpaperChooser(
            prefs = prefs,
            onSet = { style, where, showName ->
                choosing = false
                val appCtx = context.applicationContext
                scope.launch {
                    val ok = app.heartbeat.habit.wallpaper.HabitWallpaper.turnOn(appCtx, style, where, showName)
                    note = if (ok) "Set. Lock your phone to see it." else "This phone did not let Heartbeat set the wallpaper."
                }
            },
            onTurnOff = {
                choosing = false
                val appCtx = context.applicationContext
                scope.launch {
                    app.heartbeat.habit.wallpaper.HabitWallpaper.turnOff(appCtx)
                    note = "Turned off."
                }
            },
            onDismiss = { choosing = false },
        )
    }
}

/** "Send a test reminder": posts the real reminder now, so it can be checked in a few seconds. */
@Composable
private fun TestReminderRow(habit: Habit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    SettingRow(
        label = "Send a test reminder",
        value = "",
        order = 1,
        onClick = {
            val appCtx = context.applicationContext
            val allowed = androidx.core.app.NotificationManagerCompat.from(appCtx).areNotificationsEnabled() &&
                (android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(appCtx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
            if (!allowed) {
                result = "Notifications are off for Heartbeat. Turn them on in your phone's Settings, then try again."
            } else {
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        app.heartbeat.habit.reminder.ReminderRun.remindIfDue(appCtx, habit, force = true)
                        result = "Sent. Pull down your notifications to see it."
                    } catch (e: Exception) {
                        result = "Could not send it: ${e.message ?: "unknown error"}"
                    }
                }
            }
        },
    )
    result?.let { Caption(it, Modifier.padding(start = 4.dp, bottom = 10.dp)) }
    Caption("The daily reminder stays quiet on days you have already logged.", Modifier.padding(start = 4.dp, bottom = 10.dp))
}
