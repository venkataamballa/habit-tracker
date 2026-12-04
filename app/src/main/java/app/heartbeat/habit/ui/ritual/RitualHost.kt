package app.heartbeat.habit.ui.ritual

import app.heartbeat.habit.dev.DevOverrides

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import app.heartbeat.habit.ui.orbit.HomeRingSpot
import app.heartbeat.habit.ui.orbit.animationsOff
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartLabel
import app.heartbeat.core.Ritual
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.orbit.StoryCard
import app.heartbeat.habit.ui.orbit.StoryNudge
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.ui.theme.ThemeState
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.hypot

/**
 * One comeback ritual, full screen, drawn as the screen tree shows it (see RitualScenes.kt). Shared grammar:
 * - Back and a "?" that replays the story card; the first ritual ever opens with the Rituals intro card,
 * - one gesture per ritual (hold and let go; drag for Listen and Stitch; taps for Pacemaker; swipes for Ember),
 * - letting go early springs back and logs nothing ("Hold a little longer"),
 * - "Tap instead of hold" in Settings turns any first touch into the whole ritual playing by itself,
 * - the beat is logged the moment the ritual lands; the ending plays, then back to Orbit,
 * - "Just log today" always logs a plain beat and leaves,
 * - replay mode (from home's "Replay") plays everything but logs nothing.
 */
@Composable
fun RitualHost(
    ritual: Ritual,
    replay: Boolean,
    home: HomeState,
    onRemember: (Ritual) -> Unit,
    onComplete: (Ritual) -> Unit,
    onSeen: (String) -> Unit,
    onFixDay: (LocalDate) -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val autoShow = DevOverrides.autoShow
    val tapMode = home.prefs.tapInsteadOfHold || autoShow
    val data = remember(ritual) { sceneData(home, ritual) }
    val run = remember(ritual) { RitualRun(ritual, data.todaySlot, tapMode) }
    var showCard by remember(ritual) { mutableStateOf("card:${ritual.key}" !in home.prefs.seen && !autoShow) }
    var introOpen by remember(ritual) { mutableStateOf("intro" !in home.prefs.seen && !replay && !autoShow) }
    val complete by rememberUpdatedState(onComplete)
    val close by rememberUpdatedState(onClose)
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val landed by remember(run) { derivedStateOf { run.committed } }

    // The ending hands over to home: a revival with a ring glides it onto the home ring; the others fade
    // out and home arrives on a beat; reduced motion cross-fades.
    val context = LocalContext.current
    val reduced = remember(context) { animationsOff(context) } || DevOverrides.reducedMotion
    var leaving by remember(ritual) { mutableStateOf(false) }
    val leave = remember(ritual) { Animatable(0f) }
    val glides = !reduced && (ritual == Ritual.LISTEN || ritual == Ritual.EMBER) && HomeRingSpot.radius > 0f
    var canvasOrigin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        leave.animateTo(1f, tween(if (glides) 420 else 260))
        HomeRingSpot.arriveWith(
            when {
                reduced -> HomeRingSpot.Arrival.FADE
                glides -> HomeRingSpot.Arrival.GLIDE
                else -> HomeRingSpot.Arrival.BEAT
            },
        )
        close()
    }

    LaunchedEffect(ritual) { if (!replay) onRemember(ritual) }
    // Auto show: the ritual plays itself, like "tap instead of hold".
    LaunchedEffect(run) { if (autoShow) { kotlinx.coroutines.delay(900); run.down(Offset.Zero) } }
    // The ritual waits while a story card is open, and starts when "Got it" is tapped.
    val cardOpen = rememberUpdatedState(introOpen || showCard)
    androidx.compose.runtime.DisposableEffect(introOpen || showCard) {
        DevOverrides.cardOpen = introOpen || showCard
        onDispose { DevOverrides.cardOpen = false }
    }
    LaunchedEffect(run) {
        run.onTick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        run.onBeat = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        run.onCommit = { if (!replay) complete(ritual) }
        run.onEnd = { leaving = true }
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, .1f)
                last = now
                if (!cardOpen.value) run.step(dt)
            }
        }
    }

    val gesture = Modifier.pointerInput(run) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (cardOpen.value) { StoryNudge.nudge(); return@awaitEachGesture }
            val w = size.width.toFloat(); val h = size.height.toFloat()
            fun frameOf(o: Offset) = toFrame(o.x, o.y, w, h)
            val start = frameOf(down.position)
            run.down(start)
            var pointer = down
            var travelled = 0f
            var lastPos = start
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointer.id } ?: break
                if (!change.pressed) break
                pointer = change
                val p = frameOf(change.position)
                travelled += hypot(p.x - lastPos.x, p.y - lastPos.y)
                lastPos = p
                if (run.move(start, p)) change.consume()
            }
            run.up(travelled < 14f)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { canvasOrigin = it.positionInRoot() }
                    .graphicsLayer {
                        val t = leave.value
                        if (t <= 0f) return@graphicsLayer
                        if (glides) {
                            // The sketch ring (frame 195, 419, r 130) in canvas px.
                            val k = minOf(size.width / FRAME_W, size.height / (FRAME_H - 60f))
                            val cx = 195f * k + (size.width - FRAME_W * k) / 2f
                            val cy = (419f - 60f) * k
                            val e = t * t * (3f - 2f * t)
                            val target = HomeRingSpot.center - canvasOrigin
                            transformOrigin = TransformOrigin(cx / size.width, cy / size.height)
                            val sc = 1f + (HomeRingSpot.radius / (130f * k) - 1f) * e
                            scaleX = sc; scaleY = sc
                            translationX = (target.x - cx) * e
                            translationY = (target.y - cy) * e
                            alpha = 1f - 0.65f * ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        } else {
                            alpha = 1f - t
                        }
                    }
                    .then(gesture)
                    .semantics { contentDescription = "${ritual.title}. ${instruction(ritual, tapMode)}" },
            ) {
                // Reading the clock makes the canvas redraw every frame.
                val f = run.frame()
                frame(ThemeState.palette, measurer) { ritualScene(ritual, data, f) }
            }
            Row(Modifier.fillMaxWidth().padding(4.dp).graphicsLayer { alpha = 1f - leave.value }, verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        ritual.title + if (replay) " · replay" else "",
                        color = Accent.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text("${data.name} · ${data.dayLine}", color = Accent.textSecondary, fontSize = 12.sp, maxLines = 1)
                }
                Text(
                    "?",
                    color = Accent.textSecondary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { introOpen = false; showCard = true }.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
            if (introOpen) {
                StoryCard(
                    title = "Revivals",
                    text = "Everyone misses days. Coming back is the habit. After 2 or more quiet days, the check-in " +
                        "becomes a small revival to welcome you back: a bigger gap, a slightly bigger moment. You can always just log today.",
                    onGotIt = {
                        introOpen = false
                        onSeen("intro")
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp, start = 16.dp, end = 16.dp),
                )
            } else if (showCard) {
                StoryCard(
                    title = ritual.title,
                    text = ritual.card,
                    onGotIt = {
                        showCard = false
                        onSeen("card:${ritual.key}")
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp, start = 16.dp, end = 16.dp),
                )
            }
        }
        Text(
            when {
                replay -> "Replay · nothing is logged"
                landed -> ritual.doneCopy
                else -> "Just log today"
            },
            color = if (landed && !replay) Accent.accent else Accent.textSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!replay && !landed) {
                        Modifier.clickable {
                            onComplete(ritual)
                            onClose()
                        }
                    } else Modifier,
                )
                .padding(12.dp),
        )
        Spacer(Modifier.height(4.dp))
    }
}

/** Seconds to hold before letting go (dev guide ladder: 1.0 s, 1.25 s, 1.5 s). */
/** Breathe: seconds for one breath in, and the same out. */
internal const val BREATH_SECONDS = 1.4f

internal fun holdSeconds(r: Ritual): Float = when (r) {
    Ritual.PLUCK, Ritual.SHOCK -> 1.0f
    Ritual.DROP -> 1.25f
    Ritual.LANTERN -> 1.5f
    else -> 1.0f
}

/** How long the ending plays after the ritual lands, before going back to Orbit. */
internal fun endSeconds(r: Ritual): Float = when (r) {
    Ritual.PLUCK -> 3.9f
    Ritual.LISTEN -> 3.0f
    Ritual.SHOCK -> 2.6f
    Ritual.DROP -> 2.7f
    Ritual.STITCH -> 3.2f
    Ritual.BREATHE -> 2.0f
    Ritual.LANTERN -> 3.2f
    Ritual.PACEMAKER -> 1.8f
    Ritual.EMBER -> 4.8f
}

/** Haptic beats after landing (seconds since the commit). */
private fun beatTimes(r: Ritual): FloatArray = when (r) {
    Ritual.PLUCK -> floatArrayOf(.45f, .62f)
    Ritual.LISTEN -> floatArrayOf(.9f, 1.07f)
    Ritual.SHOCK -> floatArrayOf(.8f, .97f)
    Ritual.DROP -> floatArrayOf(.35f, 1.1f, 1.27f)
    Ritual.STITCH -> floatArrayOf(.8f, 1.5f, 1.67f)
    Ritual.BREATHE -> floatArrayOf(.35f, .62f)
    Ritual.LANTERN -> floatArrayOf(1.6f, 2.5f, 2.67f)
    Ritual.PACEMAKER -> floatArrayOf(.5f, .8f)
    Ritual.EMBER -> floatArrayOf(2.72f, 3.0f)
}

internal fun instruction(r: Ritual, tap: Boolean): String {
    if (tap) return "Tap once and it plays by itself"
    return when (r) {
        Ritual.PLUCK -> "Hold to pull the string, then let go"
        Ritual.LISTEN -> "Drag round the ring to find the pulse, then tap"
        Ritual.SHOCK -> "Hold to charge, let go to shock"
        Ritual.DROP -> "Hold for a steady drip, then let go"
        Ritual.STITCH -> "Draw the needle across the gap"
        Ritual.BREATHE -> "Hold to breathe in, let go to breathe out, three times"
        Ritual.LANTERN -> "Hold to light the lantern, then let it go"
        Ritual.PACEMAKER -> "Tap along with the heart, three times"
        Ritual.EMBER -> "Swipe up gently, three times"
    }
}

/** The habit as the scenes draw it, frozen when the ritual opens. */
internal fun sceneData(home: HomeState, ritual: Ritual): SceneData {
    val days = home.report.days
    val past = days.dropLast(1).takeLast(17)
    val past17 = " ".repeat(17 - past.size) + past.joinToString("") { charOf(it.kind).toString() }
    val ringDays = home.ring
    val slot = (home.report.lap.todaySlot).coerceIn(0, N_SLOTS - 1)
    val ring = buildString {
        ringDays.forEachIndexed { i, d -> if (i < N_SLOTS) append(if (i == ringDays.lastIndex) 'T' else charOf(d.kind)) }
        while (length < minOf(N_SLOTS, home.report.lap.slots)) append('U')
        while (length < N_SLOTS) append(' ')
    }
    val before = home.report.totalBeats
    val badgeBefore = when (home.report.label) {
        HeartLabel.STRONG -> Badge.STRONG
        HeartLabel.STEADY -> Badge.STEADY
        HeartLabel.FAINT -> Badge.FAINT
        HeartLabel.QUIET -> Badge.QUIET
        HeartLabel.RECOVERING -> Badge.RECOVERING
    }
    val badgeAfter = when (ritual) {
        Ritual.BREATHE, Ritual.LANTERN, Ritual.PACEMAKER -> Badge.RECOVERING
        else -> Badge.STEADY
    }
    return SceneData(
        name = home.habit.name,
        dayLine = home.report.dayLine,
        past17 = past17,
        ring = ring,
        todaySlot = slot,
        before = before,
        after = before + 1,
        badgeBefore = badgeBefore,
        badgeAfter = badgeAfter,
    )
}

private fun charOf(k: DayKind): Char = when (k) {
    DayKind.SKIPPED -> 'R'
    DayKind.PENDING -> 'T'
    DayKind.PAUSED -> 'P'
    else -> 'G'
}

/**
 * The ritual's state machine, stepped once per frame. Everything the scenes draw comes from [frame].
 */
internal class RitualRun(val ritual: Ritual, private val todaySlot: Int, private val tapMode: Boolean) {
    var clock by mutableFloatStateOf(0f); private set
    var hold by mutableFloatStateOf(0f); private set
    var holding by mutableStateOf(false); private set
    var r by mutableFloatStateOf(-1f); private set
    var count by mutableIntStateOf(0); private set
    private val times = ArrayList<Float>()
    var value by mutableFloatStateOf(0f); private set
    var inhaling by mutableStateOf(true); private set
    private var vx = 0f
    private var vy = 0f
    private var swipeFrom by mutableFloatStateOf(Float.NaN)
    private var swipeAt by mutableFloatStateOf(Float.NaN)
    private var swipeCounted = false
    private var nudge by mutableFloatStateOf(99f)
    private var auto = false
    private var autoT = 0f
    private var heldFor = 0f
    private var idle = 0f
    private var ended = false
    private var nextBeat = 0
    private val beats = beatTimes(ritual)

    var onTick: () -> Unit = {}
    var onBeat: () -> Unit = {}
    var onCommit: () -> Unit = {}
    var onEnd: () -> Unit = {}

    val committed: Boolean get() = r >= 0f

    init {
        if (ritual == Ritual.LISTEN) value = ((todaySlot - 9) % N_SLOTS + N_SLOTS) % N_SLOTS.toFloat()
    }

    fun frame() = RitualFrame(
        clock = clock, hold = hold, holding = holding, r = r, count = count, times = times.toList(), value = value,
        inhaling = inhaling, vx = vx, vy = vy, swipeFrom = swipeFrom, swipeAt = swipeAt, nudge = nudge,
    )

    private fun commit() {
        if (committed) return
        r = 0f
        holding = false
        onBeat()
        onCommit()
    }

    // ---------------- input ----------------
    fun down(p: Offset) {
        if (committed) return
        if (tapMode) { auto = true; return }
        nudge = 99f
        when (ritual) {
            Ritual.PLUCK, Ritual.SHOCK, Ritual.DROP, Ritual.LANTERN, Ritual.BREATHE -> { holding = true; heldFor = 0f }
            Ritual.PACEMAKER -> tap()
            Ritual.EMBER -> { swipeFrom = p.y; swipeAt = p.y; swipeCounted = false }
            Ritual.STITCH -> { holding = true; move(p, p) }
            Ritual.LISTEN -> holding = true
        }
    }

    /** True when the move belongs to the ritual (consumed). */
    fun move(start: Offset, p: Offset): Boolean {
        if (committed || auto) return false
        when (ritual) {
            Ritual.LISTEN -> {
                if (hypot(p.x - start.x, p.y - start.y) < 6f) return false
                setSlot(ringSlotAt(p))
                return true
            }
            Ritual.STITCH -> {
                if (abs(p.y - STITCH_Y) > 140f) return false
                val prog = ((p.x - STITCH_G0) / (STITCH_G1 - STITCH_G0)).coerceIn(0f, 1f)
                // The needle only moves forward, and only from where the thread is.
                if (prog > value && prog < value + .25f) {
                    val crossed = (prog * 14).toInt() > (value * 14).toInt()
                    value = prog
                    idle = 0f
                    if (crossed) onTick()
                    if (value >= .995f) { value = 1f; commit() }
                }
                return true
            }
            Ritual.EMBER -> {
                swipeAt = p.y
                if (!swipeCounted && swipeFrom - p.y > 90f) {
                    swipeCounted = true
                    breathOnEmber()
                }
                return true
            }
            else -> return false
        }
    }

    fun up(wasTap: Boolean) {
        if (committed || auto) return
        when (ritual) {
            Ritual.PLUCK, Ritual.SHOCK, Ritual.DROP, Ritual.LANTERN -> {
                holding = false
                if (hold >= 1f) commit() else if (hold > .05f) { nudge = 0f; onTick() }
            }
            Ritual.BREATHE -> {
                holding = false
                if (inhaling && value >= .95f) inhaling = false
                else if (inhaling && value > .05f) { nudge = 0f; onTick() }
            }
            Ritual.LISTEN -> {
                holding = false
                if (wasTap) {
                    if (slotDistance(value, todaySlot.toFloat()) < .75f) commit() else { nudge = 0f; onTick() }
                }
            }
            Ritual.STITCH -> { holding = false; if (value in .02f..0.99f) nudge = 0f }
            Ritual.EMBER -> {
                if (!swipeCounted && wasTap) nudge = 0f
                swipeFrom = Float.NaN; swipeAt = Float.NaN
            }
            Ritual.PACEMAKER -> Unit
        }
    }

    private fun tap() {
        if (count >= 3) return
        count++
        times.add(clock)
        onBeat()
        if (count >= 3) commit()
    }

    private fun breathOnEmber() {
        if (count >= 3) return
        count++
        times.add(clock)
        onBeat()
        if (count >= 3) commit()
    }

    private fun setSlot(s: Float) {
        val prev = value
        val a = (s - prev + N_SLOTS * 1.5f) % N_SLOTS - N_SLOTS / 2f
        val p0 = pt(195f, 419f, 130f, ang(prev, .5f))
        val p1 = pt(195f, 419f, 130f, ang(s, .5f))
        vx = lerp(vx, (p1.x - p0.x) * 6f, .5f)
        vy = lerp(vy, (p1.y - p0.y) * 6f, .5f)
        value = s
        if (abs(a) > 0f && slotDistance(s, todaySlot.toFloat()) < .75f && slotDistance(prev, todaySlot.toFloat()) >= .75f) onTick()
    }

    // ---------------- per frame ----------------
    fun step(dt: Float) {
        clock += dt
        nudge += dt
        vx *= .85f
        vy *= .85f
        if (committed) {
            r += dt
            while (nextBeat < beats.size && r >= beats[nextBeat]) { nextBeat++; onBeat() }
            if (!ended && r >= endSeconds(ritual)) { ended = true; onEnd() }
            return
        }
        if (auto) autoT += dt
        when (ritual) {
            Ritual.PLUCK, Ritual.SHOCK, Ritual.DROP, Ritual.LANTERN -> {
                if (auto) holding = true
                if (holding) {
                    val was = hold
                    hold = (hold + dt / holdSeconds(ritual)).coerceAtMost(1f)
                    if (was < 1f && hold >= 1f) onTick()
                    if (auto && hold >= 1f) { heldFor += dt; if (heldFor > .4f) commit() }
                } else if (hold > 0f) hold = (hold - dt * 2.5f).coerceAtLeast(0f)
            }
            Ritual.BREATHE -> {
                if (auto) {
                    // Paces three breaths by itself: 1.4 s in, then out.
                    if (inhaling) holding = true
                    if (inhaling && value >= 1f) { holding = false; inhaling = false }
                }
                if (inhaling) {
                    if (holding) {
                        heldFor += dt
                        val was = value
                        value = (value + dt / BREATH_SECONDS).coerceAtMost(1f)
                        if (was < 1f && value >= 1f) onTick()
                    }
                    // Letting go early pauses the breath where it is (decided 2026-12-03); holding again carries on.
                } else {
                    value = (value - dt / BREATH_SECONDS).coerceAtLeast(0f)
                    if (value <= 0f) {
                        count++
                        inhaling = true
                        onBeat()
                        if (count >= 3) commit()
                    }
                }
            }
            Ritual.PACEMAKER -> {
                if (auto) {
                    val k = (clock / PACE_PERIOD).toInt()
                    if (k > count && clock - k * PACE_PERIOD < .1f) tap()
                }
            }
            Ritual.STITCH -> {
                if (auto) {
                    val was = value
                    value = (value + dt / 2.2f).coerceAtMost(1f)
                    if ((value * 14).toInt() > (was * 14).toInt()) onTick()
                    if (value >= 1f) commit()
                } else if (!holding && value > 0f) {
                    idle += dt
                    if (idle > 5f) value = (value - dt * .8f).coerceAtLeast(0f)
                }
            }
            Ritual.LISTEN -> {
                if (auto) {
                    val d = (todaySlot - value + N_SLOTS * 1.5f) % N_SLOTS - N_SLOTS / 2f
                    if (abs(d) < .05f) { if (autoT > 2.4f) commit() } else setSlot(value + d.coerceIn(-dt * 4f, dt * 4f))
                }
            }
            Ritual.EMBER -> {
                if (auto) {
                    val k = ((autoT - .3f) / .9f).toInt() + 1
                    if (autoT > .3f && k > count) breathOnEmber()
                }
            }
        }
    }
}
