package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.CprMoment
import app.heartbeat.core.HabitLength
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import app.heartbeat.habit.ui.theme.Palettes
import app.heartbeat.habit.ui.theme.ThemeMode

/** An optional one-line text field (cue, smallest version, why). */
@Composable
internal fun OptionalField(label: String, placeholder: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(60)) },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        singleLine = true,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        shape = RoundedCornerShape(14.dp),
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

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text(title, color = Accent.text) },
        text = { Text(text, color = Accent.textSecondary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Accent.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Accent.textSecondary) } },
    )
}

/** "How long?": 21 / 66 / 90 / 180 / 365, custom from 7, or no end date. Changing it never loses a beat. */
@Composable
internal fun HowLongDialog(current: Int?, dayNumber: Int, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    val presets = HabitLength.CHOICES.mapNotNull { it.days }
    var selected by rememberSaveable { mutableStateOf(if (current == null) "endless" else if (current in presets) current.toString() else "custom") }
    var custom by rememberSaveable { mutableStateOf(if (current != null && current !in presets) current.toString() else "") }
    val value: Int? = when (selected) {
        "endless" -> null
        "custom" -> custom.toIntOrNull() ?: -1
        else -> selected.toInt()
    }
    val error = if (value == -1) "Type a number of days" else HabitLength.validate(value, dayNumber)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("How long?", color = Accent.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (c in HabitLength.CHOICES) {
                    val key = c.days?.toString() ?: "endless"
                    LengthOption(c.title, c.label + if (c.days == HabitLength.DEFAULT) " (default)" else "", selected == key) { selected = key }
                    if (c.days == 365) {
                        LengthOption("Custom", "Any number from ${HabitLength.MIN_CUSTOM} days", selected == "custom") { selected = "custom" }
                        if (selected == "custom") {
                            OutlinedTextField(
                                value = custom,
                                onValueChange = { custom = it.filter(Char::isDigit).take(4) },
                                singleLine = true,
                                label = { Text("Days") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().padding(start = 40.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
                Text(
                    error ?: "66 days is about how long a habit takes to stick for many people, but it's different for everyone.",
                    color = if (error != null) Accent.skipped else Accent.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (error == null) onPick(value) }, enabled = error == null) {
                Text("Done", color = if (error == null) Accent.accent else Accent.textSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Accent.textSecondary) } },
    )
}

internal fun dayEndsLabel(hour: Int): String = if (hour <= 0) "Midnight" else "$hour AM"

/** "Day ends at": when a new day starts, so a late-night log can still count for the evening before. */
@Composable
internal fun DayEndsDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("Day ends at", color = Accent.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (h in 0..4) {
                    val note = when (h) {
                        0 -> "A new day starts at 12:00 AM"
                        app.heartbeat.habit.data.AppClock.DEFAULT_DAY_ENDS_HOUR -> "Late-night logs count for the evening before (default)"
                        else -> "Late-night logs count for the evening before"
                    }
                    LengthOption(dayEndsLabel(h), note, current == h) { onPick(h) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Accent.accent) } },
    )
}

@Composable
private fun LengthOption(title: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = Accent.accent, unselectedColor = Accent.lineStrong),
        )
        Column {
            Text(title, color = Accent.text, fontSize = 15.sp)
            Text(label, color = Accent.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Text(title, color = Accent.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Appearance: two palette cards (Amber, Neon green), each with its dark and light swatch; System / Dark / Light. */
@Composable
fun AppearanceScreen(palette: String, mode: String, onChange: (String, String) -> Unit, onBack: () -> Unit) {
    SubScreen("Appearance", onBack) {
        Text("Palette", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            PaletteCard("Amber", Palettes.Amber, Palettes.AmberLight, palette == "amber", Modifier.weight(1f)) { onChange("amber", mode) }
            PaletteCard("Neon green", Palettes.NeonGreen, Palettes.NeonGreenLight, palette == "neon", Modifier.weight(1f)) { onChange("neon", mode) }
        }
        Spacer(Modifier.height(24.dp))
        Text("Mode", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Accent.surface).border(1.dp, Accent.line, RoundedCornerShape(50)),
        ) {
            for (m in ThemeMode.entries) {
                val sel = m.key == mode
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) Accent.accent else Accent.surface)
                        .clickable { onChange(palette, m.key) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(m.title, color = if (sel) Accent.onAccent else Accent.text, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Caption("System follows your phone's day and night. Widgets follow the same mode.")
    }
}

@Composable
private fun PaletteCard(name: String, dark: HeartbeatPalette, light: HeartbeatPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Accent.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) Accent.accent else Accent.line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Swatch(dark, Modifier.weight(1f))
            Swatch(light, Modifier.weight(1f))
        }
        Text(name, color = Accent.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Swatch(p: HeartbeatPalette, modifier: Modifier) {
    Canvas(modifier.height(64.dp).clip(RoundedCornerShape(10.dp)).background(p.background)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.32f
        drawCircle(p.dim2, radius = r, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawArc(p.accent, startAngle = 90f, sweepAngle = 250f, useCenter = false, topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()))
        drawCircle(p.skipped, radius = 2.dp.toPx(), center = Offset(c.x + r * 0.7f, c.y - r * 0.7f))
    }
}

/** Comeback rituals: on/off, the tiers, CPR rule and moment, tap instead of hold, paused days. */
@Composable
fun ComebackScreen(
    home: HomeState,
    onRitualsOn: (Boolean) -> Unit,
    onTapInstead: (Boolean) -> Unit,
    onCprMoment: (String?) -> Unit,
    onPause: (Int) -> Unit,
    onEndPause: () -> Unit,
    onUnwell: () -> Unit,
    onBack: () -> Unit,
) {
    val p = home.prefs
    var pauseDays by rememberSaveable { mutableIntStateOf(3) }
    val pausedNow = home.today in p.paused
    SubScreen("Revivals", onBack) {
        ToggleRow("Revivals", "After missed days, a short revival welcomes you back.", p.ritualsOn, onRitualsOn)
        ToggleRow("Tap instead of hold", "Plays a short version of each revival with a single tap.", p.tapInsteadOfHold, onTapInstead)
        Spacer(Modifier.height(16.dp))
        Text("The ladder", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Caption(
            "1 day missed: a plain tap. 2 to 3: Pluck, Listen or Shock. 4 to 5: Drop or Stitch. 6 to 7: Breathe or " +
                "Lantern, then three days tapping along. 8 or more: Ember, which lights the fire again and keeps the gap as a quiet trail.",
        )
        Spacer(Modifier.height(16.dp))
        Text("CPR", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Caption("Every 7 days in a row earns one (up to 3). It is used on its own when it covers the whole gap.")
        Spacer(Modifier.height(8.dp))
        Text("CPR moment", color = Accent.textSecondary, fontSize = 13.sp)
        val options = listOf<Pair<String?, String>>(null to "Random") + CprMoment.entries.map { it.key to it.title }
        for ((key, title) in options) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { onCprMoment(key) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = p.cprMoment == key,
                    onClick = { onCprMoment(key) },
                    colors = RadioButtonDefaults.colors(selectedColor = Accent.accent, unselectedColor = Accent.lineStrong),
                )
                Text(title, color = Accent.text, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Paused days", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Caption("Pause 1 to 14 days from today. Paused days are not misses and the end date moves back.")
        if (pausedNow) {
            val until = p.paused.filter { !it.isBefore(home.today) }.maxOrNull()
            Text("Paused until ${until ?: home.today}", color = Accent.accent, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = onEndPause) { Text("End the pause", color = Accent.accent) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                StepButton("−") { pauseDays = (pauseDays - 1).coerceAtLeast(1) }
                Text("$pauseDays day${if (pauseDays == 1) "" else "s"}", color = Accent.text, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp))
                StepButton("+") { pauseDays = (pauseDays + 1).coerceAtMost(14) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onPause(pauseDays) }) { Text("Pause", color = Accent.accent, fontSize = 15.sp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        val missedRecent = home.report.heartDays.count { it.kind == app.heartbeat.core.DayKind.SKIPPED && !it.date.isBefore(home.today.minusDays(7)) }
        TextButton(onClick = onUnwell, enabled = missedRecent > 0) {
            Text(
                if (missedRecent > 0) "I was unwell · pause the last $missedRecent missed day${if (missedRecent == 1) "" else "s"}" else "I was unwell (no missed days this week)",
                color = if (missedRecent > 0) Accent.accent else Accent.textSecondary,
            )
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).border(1.dp, Accent.line, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Accent.text, fontSize = 18.sp) }
}

@Composable
private fun ToggleRow(title: String, caption: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Accent.text, fontSize = 15.sp)
            Caption(caption)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent.accent, checkedThumbColor = Accent.onAccent),
        )
    }
}
