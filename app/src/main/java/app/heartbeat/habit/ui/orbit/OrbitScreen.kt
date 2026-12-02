package app.heartbeat.habit.ui.orbit

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.heartbeat.core.BeatLog
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartRules
import app.heartbeat.core.HeartState
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.core.StatsCalculator
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Reference frame of the prototype (390 x 844, minus status bar and gesture area). */
private const val REF_WIDTH = 390f
private const val REF_MIN_HEIGHT = 760f

/**
 * Ring centre sits this far between the header top and the button top. The prototype's 404 between 44 and
 * 730 (0.525) left a lot of empty space above the ring on real phones, so it sits a bit higher.
 */
private const val RING_Y = 0.47f

/**
 * Full spike height in reference units. The prototype's 54 was tuned for 18 slots; with 30 slots that
 * made a spiky sun with overlapping neighbours, so it is scaled by 18/30 (32.4), rounded up a little for
 * readability. Ring radius + amplitude + glow stays well inside the 195-unit half width.
 */
private const val AMPLITUDE = 34f

/**
 * Orbit home: the heartbeat ring, the big count and the check-in button.
 * Port of `docs/orbit-prototype.html` (see docs/BRIEF.md for the timeline).
 */
@Composable
fun OrbitScreen(
    state: OrbitUiState,
    onLogToday: () -> Unit,
    onUndoToday: () -> Unit,
    onFixDay: (LocalDate) -> Unit,
    onUndoFix: (LocalDate) -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onReviveDay: (LocalDate) -> Unit = {},
    onUndoRevive: (LocalDate) -> Unit = {},
) {
    val context = LocalContext.current
    // "Remove animations" can change while we are in the background: re-read it on every resume.
    var reduced by remember(context) { mutableStateOf(animationsOff(context)) }
    LifecycleResumeEffect(context) {
        reduced = animationsOff(context)
        onPauseOrDispose { }
    }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val timeline = remember { Animatable(if (state.todayLogged) Timeline.END else 0f) }
    var phase by remember {
        mutableStateOf(if (state.todayLogged) CheckInPhase.SETTLED else CheckInPhase.IDLE)
    }
    val runJob = remember { arrayOfNulls<Job>(1) }
    var rollFrom by remember { mutableIntStateOf(state.totalBeats) }
    val loopClock = remember { mutableFloatStateOf(0f) }
    var fixTarget by remember { mutableStateOf<LocalDate?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val openStats by rememberUpdatedState(onOpenStats)
    val latestLogged by rememberUpdatedState(state.todayLogged)
    // When the last log tap happened (System.nanoTime), or -1: the button ignores taps for a moment after it.
    val lastLogAt = remember { longArrayOf(-1L) }

    // Follow the data when it changes from outside (logged from the widget, undone, a new day).
    LaunchedEffect(state.todayLogged, state.today) {
        if (state.todayLogged && phase == CheckInPhase.IDLE) {
            phase = CheckInPhase.SETTLED
            timeline.snapTo(Timeline.END)
        } else if (!state.todayLogged && phase != CheckInPhase.IDLE) {
            runJob[0]?.cancel()
            phase = CheckInPhase.IDLE
            timeline.snapTo(0f)
        }
    }

    // Seconds since the current phase started: drives the idle and settled loops.
    LaunchedEffect(phase, reduced) {
        loopClock.floatValue = 0f
        if (reduced || phase == CheckInPhase.RUNNING) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> loopClock.floatValue = (now - start) / 1_000_000_000f }
        }
    }

    fun tapGuarded(): Boolean {
        val at = lastLogAt[0]
        return at >= 0L && System.nanoTime() - at < Timeline.TAP_GUARD_MS * 1_000_000L
    }

    /** End state after a check-in: settled only if the data really says today is logged. */
    fun phaseFromState(): CheckInPhase = if (latestLogged) CheckInPhase.SETTLED else CheckInPhase.IDLE

    fun logToday() {
        if (state.ring.isEmpty()) return
        lastLogAt[0] = System.nanoTime()
        rollFrom = state.totalBeats
        onLogToday()
        runJob[0]?.cancel()
        if (reduced) {
            // No animation: jump to the end state. If the new state has not arrived yet this is IDLE,
            // and the LaunchedEffect on state.todayLogged settles it as soon as it does.
            phase = phaseFromState()
            runJob[0] = scope.launch {
                timeline.snapTo(if (phase == CheckInPhase.SETTLED) Timeline.END else 0f)
                lubDub(haptic)
            }
            return
        }
        phase = CheckInPhase.RUNNING
        runJob[0] = scope.launch {
            timeline.snapTo(0f)
            launch {
                delay(Timeline.HAPTIC_MS)
                lubDub(haptic)
            }
            timeline.animateTo(
                targetValue = Timeline.END,
                animationSpec = tween(durationMillis = (Timeline.END * 1000f).roundToInt(), easing = LinearEasing),
            )
            phase = phaseFromState()
            if (phase == CheckInPhase.IDLE) timeline.snapTo(0f)
        }
    }

    /** Runs [action] now, then offers Undo on a snackbar. */
    fun withUndo(message: String, action: () -> Unit, undo: () -> Unit) {
        action()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }

    fun markDayDone(date: LocalDate) = withUndo("Beat added", { onFixDay(date) }, { onUndoFix(date) })

    fun reviveDay(date: LocalDate) = withUndo("Heart revived", { onReviveDay(date) }, { onUndoRevive(date) })

    fun undoToday() {
        runJob[0]?.cancel()
        phase = CheckInPhase.IDLE
        scope.launch { timeline.snapTo(0f) }
        onUndoToday()
    }

    val pastLanding by remember { derivedStateOf { timeline.value >= Timeline.LANDED } }
    val landed = phase == CheckInPhase.SETTLED || (phase == CheckInPhase.RUNNING && pastLanding)
    // A pending today does not break the streak, so once logged it is one longer.
    val streakNow = if (state.todayLogged) state.currentStreak else state.currentStreak + 1
    val notStarted = state.ring.isEmpty()
    val status = when {
        notStarted -> "Your journey starts soon"
        landed -> "Heart beating · streak $streakNow"
        phase == CheckInPhase.RUNNING -> "Going round…"
        state.totalBeats == 0 -> "Your first beat is waiting"
        state.heart.state == HeartState.FLATLINE -> "Flatlined · one beat brings it back"
        else -> "Today\u2019s beat keeps it alive"
    }
    val bright = (if (phase == CheckInPhase.IDLE) state.currentStreak else streakNow) >= 30

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Swipe up anywhere opens Stats.
                val threshold = 64.dp.toPx()
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -threshold) openStats() },
                    onVerticalDrag = { change, dragAmount ->
                        total += dragAmount
                        change.consume()
                    },
                )
            },
    ) {
        val density = LocalDensity.current.density
        val widthDp = maxWidth.value
        val heightDp = if (constraints.hasBoundedHeight) maxHeight.value else widthDp * 844f / REF_WIDTH
        // dp per reference unit, and px per reference unit.
        val s = min(widthDp / REF_WIDTH, heightDp / REF_MIN_HEIGHT)
        val u = s * density
        val headerTop = 12f
        val buttonHeight = max(52f, 58f * s)
        val buttonTop = heightDp - 20f - buttonHeight
        val cyDp = headerTop + (buttonTop - headerTop) * RING_Y
        val cxDp = widthDp / 2f

        val geo = remember(state.ring, state.beatScale, widthDp, heightDp, density) {
            OrbitGeometry(
                ring = state.ring,
                cx = cxDp * density,
                cy = cyDp * density,
                radius = 130f * u,
                amplitude = AMPLITUDE * u,
                beatScale = state.beatScale,
            )
        }
        val paths = remember(geo) { OrbitPaths(geo) }
        val pens = remember(u) { OrbitPens(u) }
        val currentGeo by rememberUpdatedState(geo)
        val description = ringDescription(state)
        // Accessibility, per skipped day: "Mark Tue 3 Dec as done" opens the sheet (both choices);
        // "Revive Tue 3 Dec with CPR" (only with a CPR banked) revives it directly, with an Undo snackbar.
        val cprLeft = state.heart.cprAvailable
        val fixActions = remember(state.ring, cprLeft) {
            state.ring.filter { it.kind == DayKind.SKIPPED }.flatMap { day ->
                val label = fixDayLabel(day.date)
                val mark = CustomAccessibilityAction("Mark $label as done") {
                    fixTarget = day.date
                    true
                }
                if (cprLeft > 0) {
                    listOf(mark, CustomAccessibilityAction("Revive $label with CPR") { reviveDay(day.date); true })
                } else {
                    listOf(mark)
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    customActions = fixActions
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { offset ->
                        val g = currentGeo
                        g.skippedSlotAt(offset.x, offset.y)?.let { k -> fixTarget = g.days[k].date }
                    })
                },
        ) {
            drawOrbit(
                paths = paths,
                phase = phase,
                t = timeline.value,
                clock = loopClock.floatValue,
                reduced = reduced,
                pens = pens,
                stemFromY = buttonTop * density,
                bright = bright,
                flatlined = state.heart.state == HeartState.FLATLINE,
            )
        }

        // Header: habit name, "Day N of 365", settings.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (24f * s).dp, end = (12f * s).dp, top = headerTop.dp)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeartGlyph(
                heart = state.heart,
                phase = phase,
                timeline = { timeline.value },
                clock = { loopClock.floatValue },
                reduced = reduced,
                modifier = Modifier.padding(end = 10.dp),
            )
            Text(
                text = state.habitName,
                color = Accent.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val journey = max(1, state.journeyLength)
            Text(
                text = "Day ${state.dayNumber.coerceIn(1, journey)} of $journey",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "Open stats", role = Role.Button, onClick = onOpenStats)
                    .semantics { contentDescription = "Stats" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(22.dp)) { drawStatsBars(Accent.textSecondary) }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "Open settings", role = Role.Button, onClick = onOpenSettings)
                    .semantics { contentDescription = "Settings" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(22.dp)) { drawGear(Accent.textSecondary) }
            }
        }

        // The big count in the middle of the ring.
        // 108 at the reference width, never below 96 or above 128 (dp-based so font scale cannot overflow the ring).
        val countDp = min(108f * s, 128f).coerceAtLeast(96f)
        val countSize = with(LocalDensity.current) { countDp.dp.toSp() }
        BeatCount(
            phase = phase,
            timeline = { timeline.value },
            total = state.totalBeats,
            rollFrom = rollFrom,
            countSize = countSize,
            boxWidth = (countDp * 230f / 108f).dp,
            boxHeight = (countDp * 100f / 108f).dp,
            status = status,
            statusColor = if (landed) Accent.accent else Accent.textSecondary,
            onClick = onOpenStats,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = (cyDp - 78f * countDp / 108f).dp),
        )

        if (!notStarted) CheckInButton(
            phase = phase,
            timeline = { timeline.value },
            clock = { loopClock.floatValue },
            reduced = reduced,
            u = u,
            height = buttonHeight.dp,
            onClick = {
                if (!tapGuarded()) when (phase) {
                    CheckInPhase.IDLE -> logToday()
                    CheckInPhase.SETTLED -> undoToday()
                    CheckInPhase.RUNNING -> Unit
                }
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = buttonTop.dp)
                .padding(horizontal = (24f * s).dp)
                .widthIn(max = 520.dp),
        )

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = (20f + buttonHeight + 12f).dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = Accent.surface,
                contentColor = Accent.text,
                actionColor = Accent.accent,
            )
        }
    }

    fixTarget?.let { date ->
        key(date) {
            FixDaySheet(
                date = date,
                cprLeft = state.heart.cprAvailable,
                onMarkDone = { markDayDone(date) },
                onRevive = { reviveDay(date) },
                onDismiss = { fixTarget = null },
            )
        }
    }
}

/** Lub-dub: two haptic taps ~120 ms apart. */
private suspend fun lubDub(haptic: HapticFeedback) {
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    delay(Timeline.HAPTIC_GAP_MS)
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
}

/** True when the system "Remove animations" setting is on (animator duration scale 0). */
private fun animationsOff(context: Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (e: Exception) {
    false
}

private fun ringDescription(state: OrbitUiState): String {
    val beats = state.ring.count { it.kind == DayKind.BEAT }
    val skipped = state.ring.count { it.kind == DayKind.SKIPPED }
    val revived = state.ring.count { it.kind == DayKind.REVIVED }
    val today = if (state.todayLogged) "today is logged" else "today is waiting"
    val revivedText = if (revived > 0) ", $revived revived" else ""
    return "Heartbeat ring for the last ${state.ring.size} days: $beats beats, $skipped skipped$revivedText, $today. " +
        "Tap a skipped day to mark it done or revive it."
}

// ---------------------------------------------------------------- previews

private fun previewState(
    pattern: String,
    todayLogged: Boolean,
    fixed: Set<Int> = emptySet(),
    beatScale: Float = 1f,
    revived: Set<Int> = emptySet(),
): OrbitUiState {
    val today = LocalDate.of(2026, 12, 1)
    val start = today.minusDays(pattern.length.toLong())
    val logs = ArrayList<BeatLog>()
    pattern.forEachIndexed { i, c -> if (c == 'G') logs += BeatLog(start.plusDays(i.toLong()), i in fixed) }
    if (todayLogged) logs += BeatLog(today)
    val days = Heartbeat.days(start, logs, today, revived = revived.map { start.plusDays(it.toLong()) }.toSet())
    val stats = StatsCalculator.compute(days)
    return OrbitUiState(
        habitName = "Read 20 pages",
        dayNumber = stats.dayNumber,
        journeyLength = stats.journeyLength,
        ring = Heartbeat.ring(days),
        totalBeats = stats.totalBeats,
        currentStreak = stats.currentStreak,
        todayLogged = stats.todayLogged,
        today = today,
        beatScale = beatScale,
        heart = HeartRules.status(days),
    )
}

@Preview(name = "Orbit · flatlined, 2 CPRs, a revived day", widthDp = 390, heightDp = 800)
@Composable
private fun OrbitFlatlinePreview() {
    Box(Modifier.fillMaxSize().background(Accent.background)) {
        // 21 beats earn 3 CPRs, day 22 revived (2 left), two more beats, yesterday missed: flatlined.
        OrbitScreen(
            state = previewState("G".repeat(21) + "RGGR", todayLogged = false, revived = setOf(21)),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }
}

@Preview(name = "Orbit · day 1, first beat waiting", widthDp = 390, heightDp = 800)
@Composable
private fun OrbitDayOnePreview() {
    Box(Modifier.fillMaxSize().background(Accent.background)) {
        OrbitScreen(
            state = previewState("", todayLogged = false),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }
}

@Preview(name = "Orbit · beat scale 0.25", widthDp = 390, heightDp = 800)
@Composable
private fun OrbitLowBeatScalePreview() {
    Box(Modifier.fillMaxSize().background(Accent.background)) {
        OrbitScreen(
            state = previewState("GGRGGGGGGGGG", todayLogged = false, beatScale = 0.25f),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }
}

@Preview(name = "Orbit · day 18, waiting", widthDp = 390, heightDp = 800)
@Composable
private fun OrbitWaitingPreview() {
    Box(Modifier.fillMaxSize().background(Accent.background)) {
        OrbitScreen(
            state = previewState("GRGGGGGGGRGGGGRGR", todayLogged = false, fixed = setOf(4)),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }
}

@Preview(name = "Orbit · 120-day streak, logged", widthDp = 390, heightDp = 800)
@Composable
private fun OrbitLongStreakPreview() {
    Box(Modifier.fillMaxSize().background(Accent.background)) {
        OrbitScreen(
            state = previewState("G".repeat(120), todayLogged = true),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }
}
