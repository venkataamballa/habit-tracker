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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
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
    onFix: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val (title, body) = when {
        day.date == today -> "Today" to if (todayLogged) "Today's beat is logged." else "Today's beat is waiting."
        day.kind == DayKind.BEAT && day.fixedLater -> fixDayLabel(day.date) to "Logged later. It counts like any other beat (${day.streakPosition} in a row)."
        day.kind == DayKind.BEAT -> fixDayLabel(day.date) to "Logged on this day, beat ${day.streakPosition} of its streak."
        day.kind == DayKind.REVIVED && mark == "kintsugi" -> fixDayLabel(day.date) to "Saved by CPR (Kintsugi). The gold marks the mend."
        day.kind == DayKind.REVIVED -> fixDayLabel(day.date) to "Saved by CPR. A spare beat you earned covered this day."
        day.kind == DayKind.PAUSED -> fixDayLabel(day.date) to "Paused on purpose, or marked \"I was unwell\". Not a miss."
        stitched -> fixDayLabel(day.date) to "Mended. You came back with Stitch; the stitches stay."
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
                HeartLabel.QUIET to "4 or more days missed. A comeback ritual welcomes you back.",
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

/** A first-time story card: two or three lines and "Got it". Never blocks the gesture underneath. */
@Composable
internal fun StoryCard(title: String, text: String, onGotIt: () -> Unit, modifier: Modifier = Modifier) {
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
            modifier = Modifier.align(Alignment.End).clickable(onClick = onGotIt).padding(8.dp),
        )
    }
}

/**
 * CPR catches a miss: the moment plays over the ring's saved days. Compressions waits for three presses in
 * the middle of the ring; the others play on their own.
 */
@Composable
internal fun CprMomentLayer(
    event: CprEvent,
    geo: OrbitGeometry,
    u: Float,
    reduced: Boolean,
    firstTime: Boolean,
    onSeen: () -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val progress = remember(event) { Animatable(0f) }
    var presses by remember(event) { mutableIntStateOf(0) }
    var squeeze by remember(event) { mutableStateOf(0f) }
    var showCard by remember(event) { mutableStateOf(firstTime) }
    val compressions = event.moment == CprMoment.COMPRESSIONS && !reduced
    val slots = remember(event, geo) { geo.days.indices.filter { geo.days[it].date in event.dates } }

    LaunchedEffect(event, compressions) {
        if (!compressions) {
            progress.animateTo(1f, tween(if (reduced) 300 else 2400, easing = LinearEasing))
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            kotlinx.coroutines.delay(600)
            onDone()
        }
    }
    LaunchedEffect(presses) {
        if (compressions) {
            squeeze = 1f
            progress.animateTo(presses / 3f, tween(350))
            squeeze = 0f
            if (presses >= 3) {
                kotlinx.coroutines.delay(700)
                onDone()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(event) {
                    detectTapGestures { o ->
                        if (compressions && presses < 3) {
                            val d = kotlin.math.hypot(o.x - geo.cx, o.y - geo.cy)
                            if (d < geo.radius * 0.8f) {
                                presses++
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    }
                },
        ) {
            val p = progress.value
            val centre = Offset(geo.cx, geo.cy)
            when (event.moment) {
                CprMoment.COMPRESSIONS -> {
                    val r = geo.radius * (0.35f - 0.05f * squeeze)
                    drawCircle(Accent.accent, radius = r, center = centre, alpha = 0.12f + 0.1f * squeeze)
                    drawCircle(Accent.accent, radius = r, center = centre, alpha = 0.6f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * u))
                    for (k in slots) {
                        val pt = geo.point((k + 0.5) * geo.slotAngle, geo.radius)
                        drawCircle(Accent.highlight, radius = 6f * u * p, center = Offset(pt.x, pt.y), alpha = p)
                    }
                }
                CprMoment.SPARK_BRIDGE -> {
                    if (slots.isNotEmpty()) {
                        val a = geo.point((slots.first() + 0.1) * geo.slotAngle, geo.radius)
                        val b = geo.point((slots.last() + 0.9) * geo.slotAngle, geo.radius)
                        val q0 = (p / 0.4f).coerceIn(0f, 1f)
                        val top = Offset(centre.x, centre.y - geo.radius * 1.4f)
                        val token = Offset(top.x + (a.x - top.x) * q0, top.y + (a.y - top.y) * q0)
                        if (p < 0.45f) drawCircle(Accent.highlight2, radius = 5f * u, center = token)
                        if (p >= 0.4f) {
                            val q = ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)
                            val mid = Offset((a.x + b.x) / 2f + (centre.x - (a.x + b.x) / 2f) * -0.25f, (a.y + b.y) / 2f + (centre.y - (a.y + b.y) / 2f) * -0.25f)
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(a.x, a.y)
                                quadraticBezierTo(mid.x, mid.y, a.x + (b.x - a.x) * q, a.y + (b.y - a.y) * q)
                            }
                            drawPath(path, Accent.highlight2, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * u, cap = StrokeCap.Round))
                        }
                    }
                }
                CprMoment.SPARE_BEATS -> {
                    slots.forEachIndexed { i, k ->
                        val q = ((p - i * 0.15f) / 0.6f).coerceIn(0f, 1f)
                        val target = geo.point((k + 0.5) * geo.slotAngle, geo.radius)
                        val start = Offset(centre.x, centre.y - geo.radius * 1.3f)
                        val pos = Offset(start.x + (target.x - start.x) * q, start.y + (target.y - start.y) * q)
                        if (q < 1f) drawHeart(pos, 6f * u, Accent.accent)
                    }
                }
                CprMoment.KINTSUGI -> {
                    for (k in slots) {
                        val f0 = k.toDouble()
                        val f1 = k + p.toDouble()
                        val path = androidx.compose.ui.graphics.Path()
                        val steps = 12
                        for (i in 0..steps) {
                            val f = f0 + (f1 - f0) * i / steps
                            val pt = geo.point(f * geo.slotAngle, geo.radius + (if (i % 2 == 0) 2f else -2f) * u)
                            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        drawPath(path, Accent.gold, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4f * u, cap = StrokeCap.Round))
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 140.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showCard) {
                StoryCard(
                    title = event.moment.title,
                    text = event.moment.card,
                    onGotIt = {
                        showCard = false
                        onSeen()
                    },
                )
            } else {
                Text(
                    if (compressions) "Press the middle of the ring · ${3 - presses.coerceAtMost(3)} to go" else "CPR saved ${event.dates.size} day${if (event.dates.size == 1) "" else "s"}",
                    color = Accent.text,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Accent.surface)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHeart(c: Offset, r: Float, color: androidx.compose.ui.graphics.Color) {
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(c.x, c.y + r)
        cubicTo(c.x - r * 1.6f, c.y - r * 0.2f, c.x - r * 0.6f, c.y - r * 1.4f, c.x, c.y - r * 0.5f)
        cubicTo(c.x + r * 0.6f, c.y - r * 1.4f, c.x + r * 1.6f, c.y - r * 0.2f, c.x, c.y + r)
        close()
    }
    drawPath(path, color)
}
