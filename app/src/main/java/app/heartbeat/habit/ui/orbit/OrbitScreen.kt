package app.heartbeat.habit.ui.orbit

import app.heartbeat.habit.dev.DevOverrides
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.geometry.Offset
import app.heartbeat.core.BeatLog
import app.heartbeat.core.ComebackTier
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartLabel
import app.heartbeat.core.HeartState
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.core.Ritual
import app.heartbeat.habit.CprEvent
import app.heartbeat.habit.ui.common.WidgetChooser
import app.heartbeat.habit.widget.WidgetPinning
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Reference frame of the design (390 wide). */
private const val REF_WIDTH = 390f
private const val REF_MIN_HEIGHT = 760f

/** Full spike height in reference units for a 130-unit ring. */
private const val AMPLITUDE = 34f

/** Everything Orbit can ask the app to do. */
class OrbitActions(
    val onLog: (source: String) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onFixDay: (LocalDate) -> Unit = {},
    val onUndoFix: (LocalDate) -> Unit = {},
    val onOpenStats: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    val onOpenRitual: (Ritual, Boolean) -> Unit = { _, _ -> },
    val onAnswerCheck: (List<Int>) -> Unit = {},
    val onDismissCheck: () -> Unit = {},
    val onKeepBeating: () -> Unit = {},
    val onNewHabit: () -> Unit = {},
    val onDismissFullHeart: () -> Unit = {},
    val onDismissQuiet: () -> Unit = {},
    val onCprEventDone: () -> Unit = {},
    val onSeen: (String) -> Unit = {},
    val onFeel: (String) -> Unit = {},
    val onFeelAsked: () -> Unit = {},
    val onRestToday: () -> Unit = {},
    val onEndRest: () -> Unit = {},
    val onWelcomeShown: () -> Unit = {},
    val onWeekSeen: () -> Unit = {},
    val onWidgetTipSeen: () -> Unit = {},
)

/**
 * Orbit home (decided 3 Dec 2026): title, cue line, heart badge with CPR dots, day line, the ring with
 * tree rings inside, the count, a hairline thread from 6 o'clock to the button. The check-in plays Relay A
 * (trimmed) with today's pulse character and landing from the daily pulse engine.
 */
@Composable
fun OrbitScreen(
    state: OrbitUiState,
    actions: OrbitActions,
    cprEvent: CprEvent? = null,
    seen: Set<String> = emptySet(),
) {
    val context = LocalContext.current
    var systemReduced by remember(context) { mutableStateOf(animationsOff(context)) }
    LifecycleResumeEffect(context) {
        systemReduced = animationsOff(context)
        onPauseOrDispose { }
    }
    val reduced = systemReduced || state.reducedMotion
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val timeline = remember { Animatable(if (state.todayLogged) Timeline.END else 0f) }
    var phase by remember { mutableStateOf(if (state.todayLogged) CheckInPhase.SETTLED else CheckInPhase.IDLE) }
    val runJob = remember { arrayOfNulls<Job>(1) }
    var rollFrom by remember { mutableIntStateOf(state.totalBeats) }
    val loopClock = remember { mutableFloatStateOf(0f) }
    var noteDay by remember { mutableStateOf<LocalDate?>(null) }
    var showHeart by remember { mutableStateOf(false) }
    var momentText by remember { mutableStateOf<String?>(null) }
    /** Today's slot while the Lub-dub moment plays (7 in a row). */
    var lubDubSlot by remember { mutableStateOf<Int?>(null) }
    var dayShown by remember { mutableStateOf(state.today) }
    var midnight by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val openStats by rememberUpdatedState(actions.onOpenStats)
    val latestLogged by rememberUpdatedState(state.todayLogged)
    val latestState by rememberUpdatedState(state)
    val lastLogAt = remember { longArrayOf(-1L) }
    /** "How did it feel today?" is on offer (after a beat lands), and the moment after a tap when it says Noted. */
    var feelAsk by remember { mutableStateOf(false) }
    var feelNoted by remember { mutableStateOf(false) }
    /** The quiet Undo under the button, for a few seconds after a beat lands. */
    var undoOffer by remember { mutableStateOf(false) }
    // First open of the day: the ring wakes up clockwise from 6 o'clock and today's line fades in.
    val welcome = remember(state.today) { state.welcomeDue }
    val wake = remember(state.today) { Animatable(if (welcome) 0f else 1f) }
    LaunchedEffect(state.today) {
        if (welcome) {
            actions.onWelcomeShown()
            wake.animateTo(1f, tween(if (reduced) 500 else 1150))
        }
    }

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

    fun phaseFromState(): CheckInPhase = if (latestLogged) CheckInPhase.SETTLED else CheckInPhase.IDLE

    /** Plays the check-in. [log] false replays it (dev) without logging. */
    fun play(log: Boolean, source: String) {
        if (state.ring.isEmpty()) return
        lastLogAt[0] = System.nanoTime()
        if (wake.value < 1f) scope.launch { wake.snapTo(1f) }
        if (log) {
            rollFrom = state.totalBeats
            actions.onLog(source)
        } else {
            rollFrom = (state.totalBeats - 1).coerceAtLeast(0)
        }
        runJob[0]?.cancel()
        if (reduced) {
            phase = if (log) phaseFromState() else CheckInPhase.SETTLED
            runJob[0] = scope.launch {
                timeline.snapTo(if (phase == CheckInPhase.SETTLED) Timeline.END else 0f)
                lubDub(haptic)
            }
            if (log) {
                undoOffer = true
                if (source == BeatLog.SOURCE_SMALL) {
                    momentText = smallText(state.smallest)
                } else if (state.feelToday == null && state.feelDue) {
                    feelAsk = true
                    actions.onFeelAsked()
                }
            }
            return
        }
        phase = CheckInPhase.RUNNING
        val speed = (state.pulse?.speed ?: 1f) / (if (state.slowMotion) 4f else 1f)
        runJob[0] = scope.launch {
            timeline.snapTo(0f)
            launch {
                delay((Timeline.HAPTIC_MS / speed).toLong())
                lubDub(haptic)
            }
            timeline.animateTo(
                targetValue = Timeline.END,
                animationSpec = tween(durationMillis = (Timeline.END * 1000f / speed).roundToInt(), easing = LinearEasing),
            )
            phase = if (log) phaseFromState() else CheckInPhase.SETTLED
            if (phase == CheckInPhase.IDLE) timeline.snapTo(0f)
            val s = latestState
            if (log && s.todayLogged) {
                if (s.lubDubToday && !reduced) lubDubSlot = s.ring.lastIndex
                momentText = when {
                    s.lubDubToday && s.cprHeld > 0 -> "Lub-dub · 7 in a row earned a CPR (${s.cprHeld} of 3)"
                    s.lubDubToday -> "Lub-dub · 7 in a row. Your CPR is full (3 of 3)"
                    s.fullCircleToday -> "Full circle · every beat of this ring"
                    source == BeatLog.SOURCE_SMALL -> smallText(s.smallest)
                    "card:orbit" !in seen -> "Each tap is one beat. The ring is this lap of 30 days; finished laps rest inside it."
                    else -> null
                }
                undoOffer = true
                if (source != BeatLog.SOURCE_SMALL && s.feelToday == null && s.feelDue) {
                    feelAsk = true
                    actions.onFeelAsked()
                }
                if ("card:orbit" !in seen) actions.onSeen("card:orbit")
            }
        }
    }

    fun withUndo(message: String, action: () -> Unit, undo: () -> Unit) {
        action()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message = message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }

    fun undoToday() {
        undoOffer = false
        lastLogAt[0] = -1L
        feelAsk = false
        feelNoted = false
        momentText = null
        runJob[0]?.cancel()
        phase = CheckInPhase.IDLE
        scope.launch { timeline.snapTo(0f) }
        actions.onUndo()
    }

    /**
     * The main button / ring tap on a waiting day: a ritual day opens the ritual (Pacemaker days open its
     * three-taps-in-time screen, decided 2026-12-03); otherwise the tap logs.
     */
    fun checkIn() {
        val r = state.ritual
        if (r != null) {
            actions.onOpenRitual(r, false)
        } else {
            play(log = true, source = "tap")
        }
    }

    LaunchedEffect(DevOverrides.autoLogTick) {
        if (DevOverrides.autoShow && !state.todayLogged) play(log = true, source = "tap")
    }
    LaunchedEffect(state.replayTick) {
        if (state.replayTick > 0 && state.todayLogged) play(log = false, source = "")
    }
    LaunchedEffect(state.today) {
        if (state.today != dayShown) {
            dayShown = state.today
            midnight = true
            delay(4_000)
            midnight = false
        }
    }
    LaunchedEffect(momentText) {
        if (momentText != null) {
            delay(5_000)
            momentText = null
        }
    }
    // The feel question waits for any moment card to go, then stays a few seconds; ignoring it records nothing.
    LaunchedEffect(feelAsk, feelNoted, momentText == null) {
        if (feelNoted) {
            delay(1_300)
            feelAsk = false
            feelNoted = false
        } else if (feelAsk && momentText == null) {
            delay(8_000)
            feelAsk = false
        }
    }

    val pastLanding by remember { derivedStateOf { timeline.value >= Timeline.LANDED } }
    val landed = phase == CheckInPhase.SETTLED || (phase == CheckInPhase.RUNNING && pastLanding)
    val streakNow = if (state.todayLogged) state.currentStreak else state.currentStreak + 1
    val notStarted = state.ring.isEmpty()
    val ritualDay = state.ritual != null && state.ritual != Ritual.PACEMAKER && !state.todayLogged
    val status = when {
        notStarted -> "Your journey starts soon"
        landed && streakNow >= 7 -> "Strong rhythm · $streakNow in a row"
        landed -> "Back in rhythm · $streakNow in a row"
        phase == CheckInPhase.RUNNING -> " "
        state.restToday -> "Resting today"
        state.totalBeats == 0 -> "Your first beat is waiting"
        state.ritual == Ritual.PACEMAKER -> "Finding its rhythm · tap along"
        state.gap > 0 -> "Everyone misses days. One beat brings it back"
        else -> "Today’s beat is waiting"
    }
    val bright = (if (phase == CheckInPhase.IDLE) state.currentStreak else streakNow) >= 30

    // Coming back from a revival: the ring is already where the revival left it, so home fades up around it
    // (with one soft beat when the revival had no ring to glide).
    val arrival = remember { HomeRingSpot.take() }
    val arrive = remember { Animatable(if (arrival == HomeRingSpot.Arrival.NONE) 1f else 0f) }
    LaunchedEffect(Unit) { if (arrive.value < 1f) arrive.animateTo(1f, tween(if (arrival == HomeRingSpot.Arrival.BEAT) 620 else 340)) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInRoot() }
            .graphicsLayer {
                val a = arrive.value
                if (a < 1f) {
                    when (arrival) {
                        HomeRingSpot.Arrival.GLIDE -> alpha = 0.35f + 0.65f * a
                        HomeRingSpot.Arrival.BEAT -> {
                            alpha = (a / 0.45f).coerceAtMost(1f)
                            // lub at .35, dub at .62
                            fun bump(c: Float, w: Float) = kotlin.math.exp(-((a - c) / w) * ((a - c) / w))
                            val k = 1f + 0.035f * bump(0.35f, 0.09f) + 0.022f * bump(0.62f, 0.09f)
                            scaleX = k; scaleY = k
                        }
                        else -> alpha = a
                    }
                }
            }
            .pointerInput(Unit) {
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
        val s = min(widthDp / REF_WIDTH, heightDp / REF_MIN_HEIGHT)
        val headerTop = 4f
        val cueShown = state.todayLine.isNotBlank() && state.ring.isNotEmpty()
        val lineH = if (cueShown) 38f else 0f
        val headerH = 48f + lineH + 34f + 20f
        val buttonHeight = max(52f, 58f * s)
        // Under the button: one quiet link ("I did the small version", or Undo for a few seconds).
        val linkH = 36f
        val buttonTop = heightDp - 6f - linkH - buttonHeight
        val ringTop = headerTop + headerH + 8f
        val avail = (buttonTop - 28f - ringTop).coerceAtLeast(160f)
        val spot = homeRingLayout(widthDp, heightDp, cueShown)
        val radiusDp = spot.radiusDp
        val ringScale = radiusDp / (130f * s)
        val u = s * density
        val cyDp = spot.cyDp
        val cxDp = spot.cxDp

        // While a CPR moment plays, its saved days show as the gap it fills.
        val savingDates = cprEvent?.dates
        val geo = remember(state.ring, state.slots, state.beatScale, widthDp, heightDp, density, cueShown, savingDates) {
            OrbitGeometry(
                ring = if (savingDates == null) state.ring else state.ring.map { d ->
                    if (d.date in savingDates) d.copy(kind = DayKind.SKIPPED, height = 0f, streakPosition = 0, tier = null, milestone = null) else d
                },
                cx = cxDp * density,
                cy = cyDp * density,
                radius = radiusDp * density,
                amplitude = AMPLITUDE * u * ringScale,
                beatScale = state.beatScale,
                slots = state.slots.coerceAtLeast(1),
            )
        }
        SideEffect {
            HomeRingSpot.center = rootOrigin + Offset(geo.cx, geo.cy)
            HomeRingSpot.radius = geo.radius
        }
        val paths = remember(geo) { OrbitPaths(geo) }
        val pens = remember(u) { OrbitPens(u) }
        val currentGeo by rememberUpdatedState(geo)
        val extras = remember(state.pulse, state.revivedMarks, state.stitched, state.ashed, state.finishedLaps, geo, state.fullCircleToday, state.ritual) {
            val bySlot = HashMap<Int, String>()
            val stitchedSlots = HashSet<Int>()
            val ashSlots = HashSet<Int>()
            geo.days.forEachIndexed { i, d ->
                state.revivedMarks[d.date]?.let { bySlot[i] = it }
                if (d.date in state.stitched) stitchedSlots += i
                if (d.date in state.ashed) ashSlots += i
            }
            OrbitExtras(
                pulse = state.pulse,
                revivedMarks = bySlot,
                stitchedSlots = stitchedSlots,
                ashSlots = ashSlots,
                laps = state.finishedLaps.map { lap -> BooleanArray(lap.size) { lap[it].kind == DayKind.SKIPPED } },
                fullCircle = state.fullCircleToday,
                pacemaker = state.ritual == Ritual.PACEMAKER,
            )
        }
        val description = ringDescription(state)
        val noteActions = remember(state.ring) {
            state.ring.filter { it.kind == DayKind.SKIPPED }.map { day ->
                CustomAccessibilityAction("About ${fixDayLabel(day.date)}") {
                    noteDay = day.date
                    true
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    customActions = noteActions
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { offset ->
                        val g = currentGeo
                        val k = g.slotAt(offset.x, offset.y)
                        val st = latestState
                        if (k != null) {
                            val d = g.days[k]
                            if (d.kind == DayKind.PENDING && !st.todayLogged && phase == CheckInPhase.IDLE && !tapGuarded()) {
                                checkIn()
                            } else {
                                noteDay = d.date
                            }
                        } else if (st.finishedLaps.isNotEmpty()) {
                            val r = hypot(offset.x - g.cx, offset.y - g.cy)
                            if (r < g.radius * 0.9f && r > g.radius * 0.45f) actions.onOpenHistory()
                        }
                    })
                },
        ) {
            if (state.warmth > 0f) {
                // The glow warms as the habit settles in.
                val c = Offset(geo.cx, geo.cy)
                val a = 0.11f * state.warmth
                drawCircle(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        0f to Accent.accent.copy(alpha = 0f),
                        0.66f to Accent.accent.copy(alpha = a),
                        1f to Accent.accent.copy(alpha = 0f),
                        center = c,
                        radius = geo.radius * 1.5f,
                    ),
                    radius = geo.radius * 1.5f,
                    center = c,
                )
            }
            val w = if (reduced) 1f else wake.value
            val sector = if (w < 1f) {
                androidx.compose.ui.graphics.Path().apply {
                    val big = geo.radius * 2.2f
                    moveTo(geo.cx, geo.cy)
                    arcTo(androidx.compose.ui.geometry.Rect(geo.cx - big, geo.cy - big, geo.cx + big, geo.cy + big), 88f, 4f + 356f * w, false)
                    close()
                }
            } else {
                null
            }
            if (sector != null) drawContext.canvas.save()
            if (sector != null) drawContext.canvas.clipPath(sector)
            drawOrbit(
                paths = paths,
                phase = phase,
                t = timeline.value,
                clock = loopClock.floatValue,
                reduced = reduced,
                pens = pens,
                stemFromY = buttonTop * density,
                bright = bright,
                flatlined = state.gap > 0 && !state.todayLogged,
                extras = extras,
            )
            if (sector != null) {
                drawContext.canvas.restore()
                // The light that wakes the ring.
                val ang = Math.toRadians((90.0 + 360.0 * w))
                val head = Offset(geo.cx + geo.radius * kotlin.math.cos(ang).toFloat(), geo.cy + geo.radius * kotlin.math.sin(ang).toFloat())
                val glow = kotlin.math.sin(Math.PI * w).toFloat().coerceIn(0f, 1f)
                val hour = app.heartbeat.habit.data.AppClock.now().hour
                val tint = if (hour in 4..11) Accent.highlight else Accent.accent
                drawCircle(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(listOf(tint.copy(alpha = 0.55f * glow), tint.copy(alpha = 0f)), center = head, radius = 26f * u),
                    radius = 26f * u,
                    center = head,
                )
                drawCircle(tint.copy(alpha = glow), radius = 3.2f * u, center = head)
            }
        }

        // ---- header: stats · title · settings, then cue line, heart badge, day line ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = headerTop.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButtonBox("Stats", actions.onOpenStats) { drawStatsBars(Accent.textSecondary) }
                Text(
                    text = state.habitName,
                    color = Accent.text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButtonBox("Settings", actions.onOpenSettings) { drawGear(Accent.textSecondary) }
            }
            if (cueShown) {
                // Today's line: built from the person's own answers; changes with the day and the stage.
                Box(Modifier.height(lineH.dp).padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                    Text(
                        // Once logged, the line is the clear "that is it for today": accent, bolder, with a tick.
                        text = if (state.todayLogged && !state.restToday) "✓  " + state.todayLine else state.todayLine,
                        color = if (state.todayLogged) Accent.accent else Accent.text,
                        fontWeight = if (state.todayLogged) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = if (state.todayLogged) 15.sp else 13.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.graphicsLayer { alpha = ((wake.value - 0.55f) / 0.45f).coerceIn(0f, 1f) },
                    )
                }
            }
            HeartBadge(
                label = state.label,
                cpr = state.cprHeld,
                onClick = { showHeart = true },
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = state.dayLine,
                color = Accent.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (state.showSeed && state.pulse != null) {
                Text(
                    text = "seed ${java.lang.Long.toHexString(state.pulse.seed).take(8)} · ${state.pulse.character.title} · ${state.pulse.landing.title}",
                    color = Accent.textSecondary,
                    fontSize = 10.sp,
                )
            }
        }

        // ---- the count ----
        val countDp = (radiusDp * 0.5f).coerceIn(44f, 72f)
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
            onClick = actions.onOpenStats,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 56.dp)
                .offset(y = (cyDp - 62f * countDp / 108f - 10f).dp),
        )

        // ---- a card above the button: check-in questions, revived quietly, a moment ----
        val cardText: String? = when {
            momentText != null -> momentText
            state.quietReplay != null && state.todayLogged -> "Revived quietly"
            else -> null
        }
        if (cardText != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (buttonTop - 64f).dp)
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent.surface)
                    .border(1.dp, Accent.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(cardText, color = Accent.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                val quiet = state.quietReplay
                if (momentText == null && quiet != null) {
                    Text(
                        "Replay",
                        color = Accent.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { actions.onOpenRitual(quiet, true) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Text(
                        "×",
                        color = Accent.textSecondary,
                        fontSize = 16.sp,
                        modifier = Modifier.clickable { actions.onDismissQuiet() }.padding(horizontal = 6.dp),
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = feelAsk && momentText == null && state.todayLogged,
            enter = androidx.compose.animation.fadeIn(tween(250)),
            exit = androidx.compose.animation.fadeOut(tween(450)),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (buttonTop - 64f).dp),
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent.surface)
                    .border(1.dp, Accent.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (feelNoted) {
                    Text("Noted", color = Accent.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                } else {
                    Text("How did it feel today?", color = Accent.text, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    for (f in app.heartbeat.core.Feel.entries) {
                        Text(
                            f.title,
                            color = Accent.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, Accent.lineStrong, RoundedCornerShape(50))
                                .clickable(role = Role.Button, onClickLabel = "Today felt ${f.title.lowercase()}") {
                                    actions.onFeel(f.key)
                                    feelNoted = true
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        // ---- one quiet link under the button ----
        val smallOffer = phase == CheckInPhase.IDLE && !state.todayLogged && state.ritual == null && !state.smallest.isNullOrBlank() && !notStarted
        // Undo stays in this one place for the rest of the day (decided 2026-12-05): quiet, but always findable.
        val showUndo = state.todayLogged && phase == CheckInPhase.SETTLED
        if (smallOffer || showUndo) {
            Text(
                text = if (showUndo) "Undo today’s beat" else "I did the small version",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (buttonTop + buttonHeight + 2f).dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button) {
                        if (showUndo) undoToday() else if (!tapGuarded()) play(log = true, source = BeatLog.SOURCE_SMALL)
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (!notStarted) {
            val idleLabel = when {
                ritualDay && state.ritual == Ritual.EMBER -> "Relight the fire"
                ritualDay -> "Bring your heart back"
                else -> "Log today’s beat"
            }
            CheckInButton(
                phase = phase,
                timeline = { timeline.value },
                clock = { loopClock.floatValue },
                reduced = reduced,
                u = u,
                height = buttonHeight.dp,
                idleLabel = idleLabel,
                onClick = {
                    if (!tapGuarded()) when (phase) {
                        CheckInPhase.IDLE -> checkIn()
                        // Undo is quiet now: the small link for a few seconds, then today's beat on the ring.
                        CheckInPhase.SETTLED, CheckInPhase.RUNNING -> Unit
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = buttonTop.dp)
                    .padding(horizontal = (24f * s).dp)
                    .widthIn(max = 520.dp),
            )
        }

        val chipAt = Offset(geo.cx + 52f * u, (headerTop + 48f + lineH + 19f) * density)
        lubDubSlot?.let { slot -> app.heartbeat.habit.ui.moments.LubDubLayer(geo, slot, chipAt, onDone = { lubDubSlot = null }) }
        app.heartbeat.habit.ui.moments.MidnightChip(midnight, Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
        if (cprEvent != null) {
            CprMomentLayer(
                event = cprEvent,
                geo = geo,
                u = u,
                chip = chipAt,
                reduced = reduced,
                firstTime = "moment:${cprEvent.moment.key}" !in seen,
                onSeen = { actions.onSeen("moment:${cprEvent.moment.key}") },
                onDone = actions.onCprEventDone,
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = (6f + linkH + buttonHeight + 12f).dp),
        ) { data ->
            Snackbar(snackbarData = data, containerColor = Accent.surface, contentColor = Accent.text, actionColor = Accent.accent)
        }
    }

    noteDay?.let { date ->
        val day = state.ring.firstOrNull { it.date == date }
        if (day != null) {
            DayNoteSheet(
                day = day,
                today = state.today,
                todayLogged = state.todayLogged,
                mark = state.revivedMarks[date],
                stitched = date in state.stitched,
                ashed = date in state.ashed,
                onFix = { withUndo("Beat added", { actions.onFixDay(date) }, { actions.onUndoFix(date) }) },
                resting = state.restToday,
                canRest = state.restBefore < 3,
                onRest = actions.onRestToday,
                onDidAfterAll = {
                    actions.onEndRest()
                    if (state.ritual == null) play(log = true, source = "tap")
                },
                small = state.smallToday,
                onDismiss = { noteDay = null },
            )
        } else {
            noteDay = null
        }
    }
    val week = state.week
    if (week != null && wake.value >= 1f && phase != CheckInPhase.RUNNING && noteDay == null && cprEvent == null) {
        WeekLookSheet(week = week, onDismiss = actions.onWeekSeen)
    }
    // One-time tip, a few beats in and right after logging: the app says a widget exists and offers it.
    var widgetChoose by remember { mutableStateOf(false) }
    val widgetOffer = remember { WidgetPinning.canOffer(context) }
    if (state.widgetTipDue && widgetOffer && state.todayLogged && phase == CheckInPhase.SETTLED && !feelAsk && week == null && noteDay == null && cprEvent == null) {
        WidgetTipSheet(
            onChoose = {
                actions.onWidgetTipSeen()
                widgetChoose = true
            },
            onDismiss = actions.onWidgetTipSeen,
        )
    }
    if (widgetChoose) {
        WidgetChooser(
            onPick = { style ->
                widgetChoose = false
                WidgetPinning.requestPin(context, style)
            },
            onDismiss = { widgetChoose = false },
        )
    }
    if (showHeart) {
        YourHeartSheet(label = state.label, cpr = state.cprHeld, onDismiss = { showHeart = false })
    }
    if (state.checkDue && phase == CheckInPhase.SETTLED) {
        AutomaticityDialog(onAnswer = actions.onAnswerCheck, onDismiss = actions.onDismissCheck)
    }
    // The full heart fades in over home and fades away again; it never cuts.
    androidx.compose.animation.AnimatedVisibility(
        visible = !state.checkDue && state.fullHeartDue && phase == CheckInPhase.SETTLED,
        enter = androidx.compose.animation.fadeIn(tween(420)),
        exit = androidx.compose.animation.fadeOut(tween(300)),
    ) {
        app.heartbeat.habit.ui.moments.FullHeartScreen(
            strip = state.heartStrip,
            days = state.dayNumber,
            endless = state.endless,
            onKeepBeating = actions.onKeepBeating,
            onNewHabit = actions.onNewHabit,
            onDismiss = actions.onDismissFullHeart,
        )
    }
}

@Composable
private fun IconButtonBox(label: String, onClick: () -> Unit, draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Open ${label.lowercase()}", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) { draw() }
    }
}

/** The heart badge: ♥ Strong / Steady / Faint / Quiet / Recovering, with one dot per CPR held. */
@Composable
internal fun HeartBadge(label: HeartLabel, cpr: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = when (label) {
        HeartLabel.STRONG -> Accent.accent
        HeartLabel.STEADY, HeartLabel.RECOVERING -> Accent.highlight
        HeartLabel.FAINT -> Accent.textSecondary
        HeartLabel.QUIET -> Accent.skipped
    }
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(50))
            .background(Accent.surface)
            .border(1.dp, Accent.line, RoundedCornerShape(50))
            .clickable(onClickLabel = "About your heart", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Heart ${label.label}, $cpr CPR held" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("♥", color = color, fontSize = 13.sp)
        Text(label.label, color = Accent.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (cpr > 0) Spacer(Modifier.width(2.dp))
        repeat(cpr.coerceIn(0, 3)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Accent.accent))
        }
    }
}

private fun smallText(smallest: String?): String {
    val what = smallest?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }
    return if (what == null) "Small still counts. Your run carries on." else "Small still counts. $what is logged, and your run carries on."
}

private suspend fun lubDub(haptic: HapticFeedback) {
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    delay(Timeline.HAPTIC_GAP_MS)
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
}

/** True when the system "Remove animations" setting is on (animator duration scale 0). */
internal fun animationsOff(context: Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (e: Exception) {
    false
}

private fun ringDescription(state: OrbitUiState): String {
    val beats = state.ring.count { it.kind == DayKind.BEAT }
    val skipped = state.ring.count { it.kind == DayKind.SKIPPED }
    val today = if (state.todayLogged) "today is logged" else "today is waiting"
    return "Heartbeat ring, ${state.dayLine}: $beats beats, $skipped missed, $today. Heart ${state.label.label}. " +
        "Tap a day to see what it means."
}

/** Keeps the old flatline wording available for the widget and tests. */
internal fun OrbitUiState.flatlined(): Boolean = heart.state == HeartState.FLATLINE || (gap > 0 && tier != ComebackTier.NONE)

/** Where the home ring sits inside the app's content box, in dp. */
internal class HomeRingLayout(val cxDp: Float, val cyDp: Float, val radiusDp: Float)

/**
 * The home ring's place for a content box of [widthDp] x [heightDp]. The home screen lays its ring out with
 * this, and so does any scene that must end with its circle exactly where the home ring is (the first beat).
 * Keep it in step with the header and button sizes in [OrbitScreen].
 */
internal fun homeRingLayout(widthDp: Float, heightDp: Float, cueShown: Boolean): HomeRingLayout {
    val s = min(widthDp / REF_WIDTH, heightDp / REF_MIN_HEIGHT)
    val headerH = 48f + (if (cueShown) 38f else 0f) + 34f + 20f
    val buttonHeight = max(52f, 58f * s)
    val buttonTop = heightDp - 6f - 36f - buttonHeight
    val ringTop = 4f + headerH + 8f
    val avail = (buttonTop - 28f - ringTop).coerceAtLeast(160f)
    val radiusDp = min(130f * s, avail / 2f - 38f * s).coerceAtLeast(70f)
    return HomeRingLayout(widthDp / 2f, ringTop + avail / 2f, radiusDp)
}
