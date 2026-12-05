package app.heartbeat.habit.ui.moments

import app.heartbeat.habit.dev.DevOverrides
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.habit.ui.ritual.Anchor
import app.heartbeat.habit.ui.ritual.Badge
import app.heartbeat.habit.ui.ritual.FramePin
import app.heartbeat.habit.ui.orbit.homeRingLayout
import app.heartbeat.habit.ui.ritual.Sketch
import app.heartbeat.habit.ui.ritual.bump
import app.heartbeat.habit.ui.ritual.ecg
import app.heartbeat.habit.ui.ritual.ez
import app.heartbeat.habit.ui.ritual.frame
import app.heartbeat.habit.ui.ritual.kf
import app.heartbeat.habit.ui.ritual.lerp
import app.heartbeat.habit.ui.ritual.poly
import app.heartbeat.habit.ui.ritual.pt
import app.heartbeat.habit.ui.ritual.seg
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.ui.theme.ThemeState
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min

/** A frame clock in seconds, for the moments below. */
@Composable
private fun rememberClock(key: Any?): () -> Float {
    var clock by remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(key) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            clock += ((now - last) / 1_000_000_000f).coerceIn(0f, .1f)
            last = now
        }
    }
    return { clock }
}

// =====================================================================================================
// First beat: tap Start, hold, and give the heart its first beat
// =====================================================================================================

/** The first-beat scene (screen tree "First beat"), drawn in the 390 x 820 frame. */
fun Sketch.firstBeat(hold: Float, r: Float, length: String) {
    val Y = 430f; val x0 = 40f; val x1 = 350f; val mx = 195f
    val logged = r >= 0f
    if (!logged) {
        val warm = hold
        glow(mx, Y, 70f, h1, .35f * warm)
        val grad = Brush.horizontalGradient(0f to ls, .5f to mix(ls, h1, warm), 1f to ls, startX = x0, endX = x1)
        ds.drawLine(grad, Offset(x0, Y), Offset(x1, Y), lerp(2f, 3f, warm), alpha = alpha)
        circle(mx, Y, lerp(5f, 7f, warm), mix(ac, h2, warm))
        if (warm > 0f) holdArc(mx, Y, 34f, warm)
        val label = if (hold >= 1f) "Let go" else if (hold > 0f) "Keep holding…" else "Hold to give your first beat"
        text(mx, Y + 90, 14f, label, if (hold > 0f) h2 else t2, if (hold > 0f) 600 else 400, Anchor.MIDDLE)
        text(mx, 690f, 72f, "0", tx, 800, Anchor.MIDDLE, .9f)
        text(mx, 720f, 15f, "beats logged", tx, 600, Anchor.MIDDLE)
        return
    }
    val curl = ez(seg(r, 1.2f, 2.1f))
    val spikeOp = 1 - seg(r, 1.1f, 1.5f)
    // the spike fires, lub-dub
    if (spikeOp > 0f) group(spikeOp) {
        val land = kf(seg(r, 0f, .9f), floatArrayOf(0f, .22f, .42f, .62f, .8f, 1f), floatArrayOf(.05f, 1.15f, .7f, 1.05f, .95f, 1f))
        glow(mx, Y - 40, 90f, h1, .45f * (1 - seg(r, .6f, 1.1f) * .5f))
        line(x0, Y, mx - 30, Y, dim, 2.4f)
        line(mx + 30, Y, x1, Y, dim, 2.4f)
        stroke(poly(24) { j -> val t = j / 24f; Offset(mx - 30 + t * 60, Y - ecg(t) * 150 * land) }, h2, 4f)
        listOf(0f, .2f).forEach { at -> val u = seg(r, at, at + .6f); if (u > 0f && u < 1f) hapt(mx, Y, 30 + 30 * u, .5f * (1 - u)) }
    }
    // the line curls into the ring
    if (curl > 0f) {
        val p = poly(60) { j ->
            val s = j / 60f
            val a = Offset(lerp(x0, x1, s), Y)
            val b = pt(195f, 419f, 130f, s * 2 * PI.toFloat() * .999f)
            Offset(lerp(a.x, b.x, curl), lerp(a.y, b.y, curl))
        }
        stroke(p, dim, 2f, .8f * (1 - seg(r, 2.0f, 2.4f)))
        group(seg(r, 1.8f, 2.4f)) { ring("L" + "U".repeat(29), 195f, 419f, 130f, 54f) }
    }
    // the count: 0 rolls to 1 under the spike, then moves into the ring
    val ru = ez(seg(r, .25f, .65f))
    val cy = lerp(690f, 449f, curl); val size = lerp(72f, 100f, curl)
    countRoll(mx, cy, size, "0", "1", ru, kf(seg(r, .6f, 1f), floatArrayOf(0f, .3f, 1f), floatArrayOf(1f, 1.08f, 1f)), Anchor.MIDDLE)
    text(mx, cy + lerp(30f, 30f, curl), 15f, "beats logged", tx, 600, Anchor.MIDDLE)
    text(mx, cy + 54, 13f, if (r < 2.2f) "Lub-dub." else "Your heart is beating", ac, 400, Anchor.MIDDLE)
    if (r >= 2.2f) group(seg(r, 2.2f, 2.6f)) { badge(Badge.STEADY); text(195f, 600f, 13f, length, t2, 400, Anchor.MIDDLE) }
}

/**
 * Day 1, right after Start: hold to warm the flat line, let go and the first spike fires, lub-dub, then
 * the line curls into the ring and Orbit takes over. "Not now" goes to Orbit without a beat.
 */
@Composable
fun FirstBeatScreen(name: String, lengthLine: String, onLog: () -> Unit, onDone: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var hold by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    var r by remember { mutableFloatStateOf(-1f) }
    var nextBuzz by remember { mutableFloatStateOf(0f) }
    val log by rememberUpdatedState(onLog)
    val done by rememberUpdatedState(onDone)
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val landed by remember { derivedStateOf { r >= 0f } }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var ended = false
        while (!ended) withFrameNanos { now ->
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, .1f)
            last = now
            if (r >= 0f) {
                r += dt
                if (r >= nextBuzz && nextBuzz < .3f) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); nextBuzz += .2f }
                if (r >= 3.4f) { ended = true }
            } else if (holding) {
                val was = hold
                hold = (hold + dt / 1.0f).coerceAtMost(1f)
                if (was < 1f && hold >= 1f) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else if (hold > 0f) hold = (hold - dt * 2.5f).coerceAtLeast(0f)
        }
        done()
    }
    // The scene is pinned so its circle is drawn exactly where the home ring will be: nothing moves at the hand-over.
    val density = LocalDensity.current.density
    var boxPos by remember { mutableStateOf(Offset.Zero) }
    var canvasPos by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { boxPos = it.positionInRoot() }) {
    val widthDp = maxWidth.value
    val heightDp = if (constraints.hasBoundedHeight) maxHeight.value else widthDp * 844f / 390f
    val spot = homeRingLayout(widthDp, heightDp, cueShown = true)
    Column(Modifier.fillMaxSize()) {
        Text(name, color = Accent.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 14.dp))
        Text("Day 1", color = Accent.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { canvasPos = it.positionInRoot() }
                .semantics { contentDescription = "Hold, then let go, to give your first beat" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        if (r < 0f) holding = true
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.none { it.pressed }) break
                        }
                        holding = false
                        if (r < 0f && hold >= 1f) { r = 0f; log() }
                    }
                },
        ) {
            val pin = FramePin(
                spot.cxDp * density - (canvasPos.x - boxPos.x),
                spot.cyDp * density - (canvasPos.y - boxPos.y),
                spot.radiusDp * density,
            )
            frame(ThemeState.palette, measurer, top = 110f, pin = pin) { firstBeat(hold, r, lengthLine) }
        }
        Text(
            if (landed) "" else "Not now",
            color = Accent.textSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().then(if (!landed) Modifier.clickable { done() } else Modifier).padding(14.dp),
        )
    }
    }
}

// =====================================================================================================
// Lub-dub: every 7th day in a row earns a CPR
// =====================================================================================================

/**
 * Drawn over Orbit after the 7th beat in a row lands: today's spike fires twice and a CPR token drifts up
 * the dotted path into the chip on the heart badge (screen tree "Lub-dub: CPR earned").
 */
@Composable
internal fun LubDubLayer(geo: OrbitGeometry, slot: Int, chip: Offset, onDone: () -> Unit) {
    val clock = rememberClock(slot)
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(slot) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        kotlinx.coroutines.delay(330)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        kotlinx.coroutines.delay(2100)
        done()
    }
    Canvas(Modifier.fillMaxSize()) {
        val s = Sketch(this, ThemeState.palette, measurer)
        val t = clock()
        val k = geo.radius / 130f
        val amp = geo.spikeAmplitude
        fun echo(w: Float, op: Float, grow: Float) = s.stroke(
            poly(40) { j -> val tt = j / 40f; val p = geo.point((slot + tt) * geo.slotAngle, geo.radius + amp * grow * ecg(tt)); Offset(p.x, p.y) },
            s.h2, w * k, op,
        )
        val e1 = seg(t, 0f, .5f); val e2 = seg(t, .33f, .85f)
        if (e1 > 0f && e1 < 1f) echo(6f, .35f * (1 - e1), lerp(1f, 1.35f, e1))
        if (e2 > 0f && e2 < 1f) echo(3f, .6f * (1 - e2), lerp(1f, 1.25f, e2))
        val mid = geo.point((slot + .5) * geo.slotAngle, geo.radius)
        listOf(0f, .33f).forEach { at -> val u = seg(t, at, at + .5f); if (u > 0f && u < 1f) s.hapt(mid.x, mid.y, (18 + 14 * u) * k, .5f * (1 - u)) }
        // the token drifts up to the chip
        val fly = seg(t, .7f, 1.9f)
        if (fly > 0f) {
            val p0 = Offset(mid.x, mid.y)
            val c1 = Offset(lerp(p0.x, chip.x, .2f) + 50 * k, lerp(p0.y, chip.y, .45f))
            val c2 = Offset(chip.x + 10 * k, lerp(p0.y, chip.y, .8f))
            val path = Path().apply { moveTo(p0.x, p0.y); cubicTo(c1.x, c1.y, c2.x, c2.y, chip.x, chip.y) }
            s.stroke(path, s.h1, 1.4f * k, .7f * (1 - seg(t, 1.9f, 2.3f)), dash = floatArrayOf(2f * k, 6f * k))
            if (fly < 1f) {
                val q = ez(fly)
                val m = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                val at = m.getPosition(m.length * q)
                s.glow(at.x, at.y, 16 * k, s.h1, .6f)
                s.heartAt(at.x, at.y, .55f * k, fillCol = s.h1)
            }
            val land = seg(t, 1.9f, 2.3f)
            if (land > 0f && land < 1f) s.ringStroke(chip.x, chip.y, (8 + 20 * land) * k, s.h1, 1.6f * k, 1 - land)
        }
    }
}

// =====================================================================================================
// Full heart (Resting heart): the habit's last day, or each anniversary when endless
// =====================================================================================================

/** [strip] is every heart day oldest first: G beat, R missed, P paused. */
fun Sketch.restingHeart(strip: String, t: Float, days: Int) {
    val rows = 6; val per = 61; val x0 = 28f; val wd = 334f / per
    val shown = strip.takeLast(rows * per)
    val stripOp = 1 - seg(t, 2.6f, 3.2f)
    if (stripOp > 0f) group(stripOp) {
        val nRows = ceil(shown.length / per.toFloat()).toInt().coerceAtLeast(1)
        for (r in 0 until nRows) {
            val y = 210f + r * 62
            val reveal = seg(t, r * .28f, r * .28f + .7f)
            if (reveal <= 0f) continue
            val upto = (per * reveal).toInt()
            val path = Path()
            var started = false
            for (j in 0 until min(per, upto)) {
                val i = r * per + j
                if (i >= shown.length) break
                val x = x0 + j * wd
                when (shown[i]) {
                    'R' -> { line(x, y, x + wd, y, sk, 2f); started = false }
                    'P' -> { line(x, y, x + wd, y, ls, 1.4f); started = false }
                    else -> for (q in 0..6) {
                        val tt = q / 6f
                        val px = x + tt * wd; val py = y - ecg(tt) * 9
                        if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
                    }
                }
            }
            stroke(path, ac, 1f)
        }
        text(195f, 640f, 15f, if (t < 1.9f) "The year unrolls…" else "$days days, gaps and all", t2, 400, Anchor.MIDDLE)
    }
    val draw = ez(seg(t, 2.8f, 4.0f))
    if (draw > 0f) {
        val beatT = if (t > 4.0f) ((t - 4.0f) % 1.6f) / 1.6f else 0f
        val b = if (t > 4.0f) bump(beatT, .1f, .05f) + .6f * bump(beatT, .26f, .05f) else 0f
        val sc = 10.4f * (1 + .06f * b)
        glow(195f, 350f, 130 + 30 * b, h1, .35f * draw + .15f * b)
        heartAt(195f, 360f, sc, fillCol = ac, fillOp = .12f * seg(t, 3.6f, 4.2f), strokeCol = h2, strokeW = 2.8f, drawn = draw)
        group(seg(t, 3.6f, 4.2f)) {
            text(195f, 600f, 22f, "$days days.", tx, 700, Anchor.MIDDLE)
            text(195f, 630f, 17f, "This heart is yours.", ac, 600, Anchor.MIDDLE)
        }
    }
}

@Composable
internal fun FullHeartScreen(strip: String, days: Int, endless: Boolean, onKeepBeating: () -> Unit, onNewHabit: () -> Unit, onDismiss: () -> Unit) {
    val clock = rememberClock(strip)
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val ready by remember { derivedStateOf { clock() >= 3.8f } }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (DevOverrides.autoShow) { kotlinx.coroutines.delay(7_000); onDismiss() }
    }
    Box(Modifier.fillMaxSize().background(Accent.background).clickable(enabled = false) {}) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "$days days, gaps and all. This heart is yours." }) {
            frame(ThemeState.palette, measurer, top = 120f) { restingHeart(strip, clock(), days) }
        }
        Text(
            if (endless) "A year of heartbeats" else "Full heart",
            color = Accent.text,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
        )
        AnimatedVisibility(ready, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = if (endless) onDismiss else onKeepBeating,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent.accent, contentColor = Accent.onAccent),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) { Text(if (endless) "Keep it beating" else "Keep this heart beating", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                if (!endless) {
                    Text(
                        "Begin a new habit",
                        color = Accent.textSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onNewHabit).padding(16.dp),
                    )
                }
            }
        }
    }
}

// =====================================================================================================
// Midnight: a small clock chip when the day turns over with the app open
// =====================================================================================================
@Composable
internal fun MidnightChip(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Text(
            (if (app.heartbeat.habit.data.AppClock.dayEndsHour == 0) "12:00 AM" else "${app.heartbeat.habit.data.AppClock.dayEndsHour}:00 AM") + " · A new day",
            color = Accent.onAccent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Accent.accent.copy(alpha = .9f))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

