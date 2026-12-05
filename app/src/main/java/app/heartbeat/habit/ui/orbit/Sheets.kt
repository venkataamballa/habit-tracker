package app.heartbeat.habit.ui.orbit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.Automaticity
import app.heartbeat.core.CprMoment
import app.heartbeat.core.Day
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartLabel
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.habit.CprEvent
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val NOTE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "Tue 3 Dec". */
internal fun fixDayLabel(date: LocalDate): String = date.format(NOTE_DATE)

/** Story note for a tapped slot: its date and what the mark means; a missed day within 7 days can be fixed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayNoteSheet(
    day: Day,
    today: LocalDate,
    todayLogged: Boolean,
    mark: String?,
    stitched: Boolean,
    ashed: Boolean = false,
    onFix: () -> Unit,
    onRemoveToday: (() -> Unit)? = null,
    small: Boolean = false,
    resting: Boolean = false,
    canRest: Boolean = true,
    onRest: (() -> Unit)? = null,
    onDidAfterAll: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val (title, body) = when {
        day.date == today -> "Today" to if (todayLogged && small) "Today's beat is logged as the small version. It counts like any other beat." else if (todayLogged) "Today's beat is logged." else if (resting) "Resting today. It is not a miss, and your run is kept." else "Today's beat is waiting."
        day.kind == DayKind.BEAT && day.fixedLater -> fixDayLabel(day.date) to "Logged later. It counts like any other beat (${day.streakPosition} in a row)."
        day.kind == DayKind.BEAT -> fixDayLabel(day.date) to "Logged on this day, beat ${day.streakPosition} of its streak."
        day.kind == DayKind.REVIVED && mark == "kintsugi" -> fixDayLabel(day.date) to "Saved by CPR (Kintsugi). The gold marks the mend."
        day.kind == DayKind.REVIVED -> fixDayLabel(day.date) to "Saved by CPR. A spare beat you earned covered this day."
        day.kind == DayKind.PAUSED -> fixDayLabel(day.date) to "Paused on purpose, or marked \"I was unwell\". Not a miss."
        stitched -> fixDayLabel(day.date) to "Mended. You came back with Stitch; the stitches stay."
        ashed -> fixDayLabel(day.date) to "Away. The fire burned low here, and you lit it again with Ember."
        else -> fixDayLabel(day.date) to "Missed. A quiet day; it doesn't undo your other beats."
    }
    val canFix = day.kind == DayKind.SKIPPED && !day.date.isBefore(today.minusDays(7)) && day.date.isBefore(today)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Accent.surface,
        contentColor = Accent.text,
        scrimColor = Accent.background.copy(alpha = 0.5f),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            Text(title, color = Accent.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = Accent.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            if (canFix) {
                Button(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            onFix()
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent.accent, contentColor = Accent.onAccent),
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 48.dp),
                ) { Text("I did it · fix this day", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (onRest != null && day.date == today && !todayLogged) {
                // Rest today: one tap, no reason asked. After three in a row, Pause is the better tool.
                val label = when {
                    resting -> "I did it after all"
                    canRest -> "Not feeling well? Rest today"
                    else -> null
                }
                if (label == null) {
                    Text(
                        "You have rested three days in a row. For a longer break, use Pause in Settings.",
                        color = Accent.textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                } else {
                    Text(
                        label,
                        color = if (resting) Accent.accent else Accent.textSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                scope.launch { sheetState.hide() }.invokeOnCompletion {
                                    if (resting) onDidAfterAll() else onRest()
                                    onDismiss()
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
            }
            if (onRemoveToday != null && day.date == today && todayLogged) {
                // The quiet way to undo once the short Undo has gone.
                Text(
                    "Remove today's beat",
                    color = Accent.textSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) {
                            scope.launch { sheetState.hide() }.invokeOnCompletion {
                                onRemoveToday()
                                onDismiss()
                            }
                        }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

/** Your heart: each state, what moves it, CPR held. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YourHeartSheet(label: HeartLabel, cpr: Int, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Accent.surface,
        contentColor = Accent.text,
        scrimColor = Accent.background.copy(alpha = 0.5f),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text("Your heart is ${label.label.lowercase()}", color = Accent.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            val rows = listOf(
                HeartLabel.STRONG to "7 or more days in a row.",
                HeartLabel.STEADY to "Beating along. Every logged day keeps it here.",
                HeartLabel.FAINT to "1 to 3 days missed. One beat brings it back.",
                HeartLabel.QUIET to "4 or more days missed. A revival welcomes you back.",
                HeartLabel.RECOVERING to "After a long gap: three days tapping along, then Steady.",
            )
            for ((l, text) in rows) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Text(
                        l.label,
                        color = if (l == label) Accent.accent else Accent.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(end = 12.dp).size(width = 96.dp, height = 20.dp),
                    )
                    Text(text, color = Accent.textSecondary, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("CPR held: $cpr of 3", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Every 7 days in a row earns one CPR. When you miss days and your CPR covers the whole gap, it is used " +
                    "on its own and the missed days still count. Everyone misses days. Coming back is the habit.",
                color = Accent.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** The four SRBAI questions (day 21, day 66, then monthly). */
@Composable
internal fun AutomaticityDialog(onAnswer: (List<Int>) -> Unit, onDismiss: () -> Unit) {
    val answers = remember { mutableStateListOf(0, 0, 0, 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("How automatic does it feel?", color = Accent.text, fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "1 = not at all, 7 = completely. It's different for everyone; there's no right answer.",
                    color = Accent.textSecondary,
                    fontSize = 13.sp,
                )
                Automaticity.QUESTIONS.forEachIndexed { i, q ->
                    Text(q, color = Accent.text, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (v in 1..7) {
                            val sel = answers[i] == v
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) Accent.accent else Accent.background)
                                    .border(1.dp, if (sel) Accent.accent else Accent.line, CircleShape)
                                    .clickable { answers[i] = v },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("$v", color = if (sel) Accent.onAccent else Accent.text, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer(answers.toList()) }, enabled = answers.all { it > 0 }) {
                Text("Save", color = if (answers.all { it > 0 }) Accent.accent else Accent.textSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now", color = Accent.textSecondary) } },
    )
}

/** Full heart on the last day (or each anniversary when endless). */
@Composable
internal fun FullHeartDialog(endless: Boolean, beats: Int, onKeepBeating: () -> Unit, onNewHabit: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text(if (endless) "A year of heartbeats" else "Full heart", color = Accent.text, fontSize = 20.sp) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                FullHeartArt(Modifier.size(140.dp))
                Text(
                    "$beats beats, gaps and all. Every one of them was you showing up.",
                    color = Accent.textSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = if (endless) onDismiss else onKeepBeating,
                colors = ButtonDefaults.buttonColors(containerColor = Accent.accent, contentColor = Accent.onAccent),
            ) { Text("Keep it beating") }
        },
        dismissButton = {
            if (!endless) TextButton(onClick = onNewHabit) { Text("Begin a new habit", color = Accent.textSecondary) }
        },
    )
}

/** A heart drawn from a heartbeat line that beats slowly. */
@Composable
private fun FullHeartArt(modifier: Modifier) {
    val beat = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            beat.snapTo(0f)
            beat.animateTo(1f, tween(1600, easing = LinearEasing))
        }
    }
    Canvas(modifier) {
        val p = beat.value
        val k = 1f + 0.06f * (if (p < 0.12f) p / 0.12f else if (p < 0.24f) (0.24f - p) / 0.12f else 0f)
        val c = center
        val sz = size.minDimension * 0.42f * k
        val path = androidx.compose.ui.graphics.Path()
        val n = 120
        for (i in 0..n) {
            val t = i.toDouble() / n * 2 * Math.PI
            val x = 16 * sin(t) * sin(t) * sin(t)
            val y = 13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)
            val px = c.x + (x / 17.0 * sz).toFloat()
            val py = c.y - (y / 17.0 * sz).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, Accent.accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        drawPath(path, Accent.accent, alpha = 0.12f)
    }
}

/** Taps that land outside an open story card call [nudge]; the card's "Got it" then flashes so it is clear what to press. */
internal object StoryNudge {
    var tick by mutableIntStateOf(0)
        private set

    fun nudge() { tick++ }
}

/** A first-time story card: two or three lines and "Got it". The screen underneath waits until it is tapped. */
@Composable
internal fun StoryCard(title: String, text: String, onGotIt: () -> Unit, modifier: Modifier = Modifier) {
    val flash = remember { Animatable(0f) }
    val shownAt = remember { StoryNudge.tick }
    val tick = StoryNudge.tick
    LaunchedEffect(tick) {
        if (tick != shownAt) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(800))
        }
    }
    val f = flash.value
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Accent.surface)
            .border(1.dp, Accent.line, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Text(title, color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = Accent.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        Text(
            "Got it",
            color = Accent.accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = 6.dp)
                .graphicsLayer { scaleX = 1f + 0.14f * f; scaleY = 1f + 0.14f * f }
                .clip(RoundedCornerShape(50))
                .background(Accent.accent.copy(alpha = 0.12f + 0.38f * f))
                .border(1.dp, Accent.accent.copy(alpha = 0.35f + 0.65f * f), RoundedCornerShape(50))
                .clickable(onClick = onGotIt)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}


/** The weekly look-back: three plain facts and one idea. Never a report card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeekLookSheet(week: app.heartbeat.core.WeekLook, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Accent.surface,
        contentColor = Accent.text,
        scrimColor = Accent.background.copy(alpha = 0.5f),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 28.dp)) {
            Text("Your week", color = Accent.textSecondary, fontSize = 13.sp)
            Text(week.headline, color = Accent.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
            Text(week.detail, color = Accent.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp).height(64.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                for ((date, mark) in week.days) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom, modifier = Modifier.width(28.dp)) {
                        val (h, color) = when (mark) {
                            app.heartbeat.core.WeekMark.FULL -> 40.dp to Accent.accent
                            app.heartbeat.core.WeekMark.SMALL -> 22.dp to Accent.accent
                            app.heartbeat.core.WeekMark.MISSED -> 4.dp to Accent.lineStrong
                            app.heartbeat.core.WeekMark.PAUSED -> 4.dp to Accent.line
                        }
                        Box(Modifier.width(8.dp).height(h).clip(RoundedCornerShape(4.dp)).background(color))
                        Text(
                            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
                            color = Accent.textSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            if (week.hard > 0) {
                Text(
                    if (week.hard == 1) "1 day felt hard." else "${week.hard} days felt hard.",
                    color = Accent.textSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            Text("One idea for next week", color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
            Text(week.idea, color = Accent.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            Button(
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                colors = ButtonDefaults.buttonColors(containerColor = Accent.accent, contentColor = Accent.onAccent),
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 48.dp),
            ) { Text("Got it", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** One-time tip: the app says a home-screen widget exists, shows it, and offers to add one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WidgetTipSheet(onChoose: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Accent.surface,
        contentColor = Accent.text,
        scrimColor = Accent.background.copy(alpha = 0.5f),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 28.dp)) {
            Text("New for you", color = Accent.textSecondary, fontSize = 13.sp)
            Text("Log from your home screen", color = Accent.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
            Text(
                "Add a Heartbeat widget. It shows your task and your week, and one tap logs today without opening the app.",
                color = Accent.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(app.heartbeat.habit.ui.common.widgetPicture(app.heartbeat.habit.widget.WidgetStyle.THREAD)),
                contentDescription = "The Thread widget",
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(120.dp),
            )
            Button(
                onClick = onChoose,
                colors = ButtonDefaults.buttonColors(containerColor = Accent.accent, contentColor = Accent.onAccent),
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            ) { Text("Choose a widget", fontWeight = FontWeight.SemiBold) }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Not now", color = Accent.textSecondary)
            }
            Text(
                "You can add one any time from Settings.",
                color = Accent.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
