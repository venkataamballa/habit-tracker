package app.heartbeat.habit.ui.orbit

import app.heartbeat.habit.dev.DevOverrides
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.CprMoment
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.habit.CprEvent
import app.heartbeat.habit.ui.ritual.Sketch
import app.heartbeat.habit.ui.ritual.bump
import app.heartbeat.habit.ui.ritual.cl
import app.heartbeat.habit.ui.ritual.ecg
import app.heartbeat.habit.ui.ritual.ez
import app.heartbeat.habit.ui.ritual.lerp
import app.heartbeat.habit.ui.ritual.poly
import app.heartbeat.habit.ui.ritual.rnd
import app.heartbeat.habit.ui.ritual.seg
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.ui.theme.ThemeState
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Seconds each self-playing moment runs (the tree's loop lengths). */
private fun momentSeconds(m: CprMoment): Float = when (m) {
    CprMoment.COMPRESSIONS -> 5.2f
    CprMoment.SPARK_BRIDGE -> 4.6f
    CprMoment.SPARE_BEATS -> 5.0f
    CprMoment.KINTSUGI -> 5.0f
}

/**
 * CPR catches a miss, ported from the screen tree (cprPress, cprSpark, cprSeeds, cprGold). The ring under it
 * shows the saved days as a gap until the moment fills them; then the ring's own revived marks take over.
 * Compressions waits for three presses in the middle of the ring; the others play on their own.
 *
 * @param chip where the CPR dots sit on the heart badge (tokens leave from here).
 */
@Composable
internal fun CprMomentLayer(
    event: CprEvent,
    geo: OrbitGeometry,
    u: Float,
    chip: Offset,
    reduced: Boolean,
    firstTime: Boolean,
    onSeen: () -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var showCard by remember(event) { mutableStateOf(firstTime) }
    androidx.compose.runtime.DisposableEffect(showCard) {
        DevOverrides.cardOpen = showCard
        onDispose { DevOverrides.cardOpen = false }
    }
    val compressions = event.moment == CprMoment.COMPRESSIONS && !reduced
    val slots = remember(event, geo) { geo.days.indices.filter { geo.days[it].date in event.dates } }
    var clock by remember(event) { mutableFloatStateOf(0f) }
    val presses = remember(event) { mutableStateListOf<Float>() }
    val done by rememberUpdatedState(onDone)
    val measurer = rememberTextMeasurer()

    LaunchedEffect(event) {
        val total = if (reduced) .4f else momentSeconds(event.moment)
        var last = withFrameNanos { it }
        var ended = false
        var buzzed = 0
        while (!ended) {
            withFrameNanos { now ->
                // The moment waits while its story card is open, and starts when "Got it" is tapped.
                if (!showCard) clock += ((now - last) / 1_000_000_000f).coerceIn(0f, .1f)
                last = now
            }
            // Auto show presses the middle three times by itself.
            if (compressions && DevOverrides.autoShow && presses.size < 3 && clock > .8f + presses.size * .75f) {
                presses.add(clock)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            // A heartbeat buzz as each day fills, then the end.
            val fills = fillTimes(event.moment, slots.size, presses, total)
            while (buzzed < fills.size && clock >= fills[buzzed]) { buzzed++; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            val endAt = if (compressions) (if (presses.size >= 3) presses[2] + .47f + 1.1f else Float.MAX_VALUE) else total * .8f
            if (clock >= endAt) ended = true
        }
        done()
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(event) {
                    detectTapGestures { o ->
                        if (showCard) StoryNudge.nudge()
                        if (!showCard && compressions && presses.size < 3 && hypot(o.x - geo.cx, o.y - geo.cy) < geo.radius * .8f) {
                            presses.add(clock)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                },
        ) {
            val s = Sketch(this, ThemeState.palette, measurer)
            if (reduced) s.reducedMoment(geo, slots, u, clock / .4f)
            else when (event.moment) {
                CprMoment.COMPRESSIONS -> s.compressions(geo, slots, u, clock, presses)
                CprMoment.SPARK_BRIDGE -> s.sparkBridge(geo, slots, u, chip, clock / 4.6f)
                CprMoment.SPARE_BEATS -> s.spareBeats(geo, slots, u, chip, clock / 5.0f)
                CprMoment.KINTSUGI -> s.kintsugi(geo, slots, u, chip, clock / 5.0f)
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
                val n = event.dates.size
                val label = when {
                    compressions && presses.size < 3 -> if (presses.isEmpty()) "Press the middle of the ring 3 times" else listOf("One…", "Two…", "Three!")[presses.size - 1]
                    else -> "Your CPR caught $n day${if (n == 1) "" else "s"}"
                }
                Text(
                    label,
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

/** When each saved day becomes a beat (seconds), for the haptics. */
private fun fillTimes(m: CprMoment, n: Int, presses: List<Float>, total: Float): List<Float> = when (m) {
    CprMoment.COMPRESSIONS -> if (presses.size >= 3) listOf(presses[2] + .47f) else emptyList()
    CprMoment.SPARK_BRIDGE -> (0 until n).map { (.32f + .24f * (it + 1) / n) * total }
    CprMoment.SPARE_BEATS -> (0 until n).map { (.46f + .12f * it + .06f) * total }
    CprMoment.KINTSUGI -> (0 until n).map { (.3f + .32f * (it + 1) / n) * total }
}

// ------------------------------------------------------------------------------------------------
// Shared pieces, in ring coordinates (k = pixels per tree unit, from a 130-unit ring)
// ------------------------------------------------------------------------------------------------
private fun OrbitGeometry.at(slot: Float, r: Float = radius): Offset {
    val p = point(slot * slotAngle, r)
    return Offset(p.x, p.y)
}

private fun OrbitGeometry.k() = radius / 130f

/** A saved day: still a gap (f = 0), a beat rising (0..1), or the full revived beat (1). */
private fun Sketch.savedDay(geo: OrbitGeometry, slot: Int, f: Float, isGold: Boolean) {
    val k = geo.k()
    val amp = geo.spikeFor(Heartbeat.REVIVED_HEIGHT)
    if (f <= 0f) {
        stroke(poly(8) { j -> geo.at(slot + .27f + .46f * j / 8) }, sk, 4f * k)
        return
    }
    val a = amp * ez(cl(f))
    val p = poly(40) { j -> val t = j / 40f; geo.at(slot + t, geo.radius + a * ecg(t)) }
    if (f < 1f) stroke(p, h2, 3.4f * k, .5f + .5f * f)
    else {
        stroke(p, if (isGold) gold else h1, 7f * k, .25f)
        stroke(p, if (isGold) gold else h1, 2.6f * k)
        if (!isGold) for (i in 0 until 3) {
            val fr = .3f + .2f * i
            val a0 = geo.at(slot + fr, geo.radius - 4f * k); val b0 = geo.at(slot + fr + .08f, geo.radius + 4f * k)
            line(a0.x, a0.y, b0.x, b0.y, h2, 1.3f * k, .9f)
        }
    }
}

/** The token: a small glowing heart. */
private fun Sketch.flyHeart(x: Float, y: Float, s: Float, k: Float, op: Float = 1f) {
    glow(x, y, 16 * s * k, h1, .45f * op)
    heartAt(x, y, .7f * s * k, fillCol = h1, op = op)
}

private fun Sketch.finishGlow(geo: OrbitGeometry, slots: List<Int>, fin: Float, flash: Boolean = false) {
    if (fin <= 0f || fin >= 1f || slots.isEmpty()) return
    val k = geo.k()
    val mid = geo.at((slots.first() + slots.last() + 1) / 2f)
    glow(mid.x, mid.y, (60 * fin + 20) * k, h1, .5f * (1 - fin))
    if (flash) rect(0f, 0f, ds.size.width, ds.size.height, 0f, h2, .12f * (1 - fin))
}

private fun Sketch.reducedMoment(geo: OrbitGeometry, slots: List<Int>, u: Float, p: Float) {
    slots.forEach { savedDay(geo, it, ez(cl(p)), false) }
}

// ------------------------------------------------------------------------------------------------
// 1. Compressions: press the middle of the ring three times
// ------------------------------------------------------------------------------------------------
private fun Sketch.compressions(geo: OrbitGeometry, slots: List<Int>, u: Float, clock: Float, presses: List<Float>) {
    val k = geo.k()
    val press = .47f
    var fill = 0f
    presses.forEach { fill += ez(seg(clock, it, it + press)) / 3 }
    val all = presses.size >= 3 && clock >= presses[2] + press
    val squeeze = 1 - .06f * presses.fold(0f) { s, p -> s + bump(clock, p + .08f, .13f) }
    scaled(squeeze, geo.cx, geo.cy) {
        slots.forEach { savedDay(geo, it, if (all) 1f else fill, false) }
    }
    val today = geo.today?.slot?.toFloat() ?: (slots.lastOrNull()?.plus(1f) ?: 0f)
    val first = slots.firstOrNull()?.toFloat() ?: today
    presses.forEach { p ->
        val v = seg(clock, p, p + .52f)
        if (v > 0f && v < 1f) {
            val head = lerp(today + .5f, first, ez(v))
            val tail = min(head + .9f, today + .5f)
            stroke(poly(16) { j -> geo.at(lerp(tail, head, j / 16f)) }, h1, 6f * k, 1 - v * .6f)
        }
        val w = seg(clock, p - .15f, p + .26f)
        if (w > 0f && w < 1f) hapt(geo.cx, geo.cy, (60 + 40 * w) * k, .55f * (1 - w))
    }
    if (presses.isEmpty()) group(.5f + .5f * sin(clock * 11.5f)) { hapt(geo.cx, geo.cy, 62 * k, .35f) }
    if (presses.size >= 3) finishGlow(geo, slots, seg(clock, presses[2] + .47f, presses[2] + .9f))
}

// ------------------------------------------------------------------------------------------------
// 2. Spark bridge: the token lands before the gap and a spark jumps across it
// ------------------------------------------------------------------------------------------------
private fun Sketch.sparkBridge(geo: OrbitGeometry, slots: List<Int>, u: Float, chip: Offset, t: Float) {
    if (slots.isEmpty()) return
    val k = geo.k()
    val n = slots.size
    val fly = seg(t, .1f, .3f); val zap = seg(t, .32f, .56f); val fin = seg(t, .58f, .66f)
    val g0 = slots.first().toFloat()
    val head = g0 + n * ez(zap)
    slots.forEach { savedDay(geo, it, cl(head - it), false) }
    if (fly > 0f && fly < 1f) {
        val e = geo.at(g0); val q = ez(fly)
        val x = lerp(chip.x, e.x, q); val y = lerp(chip.y, e.y, q) - sin(q * PI.toFloat()) * 60 * k
        flyHeart(x, y, 1 + .3f * sin(q * PI.toFloat()), k)
    }
    if (zap > 0f && zap < 1f) {
        val fr = floor(t * 90)
        val path = poly(18) { j ->
            val a = lerp(g0, head, j / 18f)
            val jit = if (j == 0 || j == 18) 0f else (rnd(fr * 31 + j) - .5f) * 26 * k
            geo.at(a, geo.radius + jit)
        }
        stroke(path, h1, 7f * k, .25f)
        stroke(path, h2, 2.2f * k)
        val hp = geo.at(head)
        glow(hp.x, hp.y, 26 * k, h1, .7f)
        circle(hp.x, hp.y, 4 * k, h2)
    }
    finishGlow(geo, slots, fin, flash = true)
}

// ------------------------------------------------------------------------------------------------
// 3. Spare beats: one small heart per missed day floats down into its slot
// ------------------------------------------------------------------------------------------------
private fun Sketch.spareBeats(geo: OrbitGeometry, slots: List<Int>, u: Float, chip: Offset, t: Float) {
    val k = geo.k()
    slots.forEachIndexed { j, slot ->
        val start = .14f + .12f * j; val land = .46f + .12f * j
        savedDay(geo, slot, ez(seg(t, land, land + .06f)), false)
        val e = geo.at(slot + .5f)
        val v = seg(t, start, land)
        if (v > 0f && v < 1f) {
            val q = v * v * (3 - 2 * v)
            val x = lerp(chip.x, e.x, q) + sin(v * PI.toFloat() * 3 + j) * 14 * k * (1 - v)
            val y = lerp(chip.y, e.y, q * q * .4f + q * .6f)
            flyHeart(x, y, .9f + .15f * sin(v * 20), k)
        }
        val r = seg(t, land, land + .12f)
        if (r > 0f && r < 1f) {
            ringStroke(e.x, e.y, (10 + 40 * r) * k, h1, 2f * k, .7f * (1 - r))
            if (r < .4f) flyHeart(e.x, e.y, 1.4f * (1 - r), k, 1 - r * 2.5f)
        }
    }
    if (t < .14f) { val p = bump(t, .08f, .03f); circle(chip.x, chip.y, (40 + 20 * p) * k, h1, .12f * p) }
}

// ------------------------------------------------------------------------------------------------
// 4. Kintsugi: the gap is a crack, and gold runs along it
// ------------------------------------------------------------------------------------------------
private fun Sketch.kintsugi(geo: OrbitGeometry, slots: List<Int>, u: Float, chip: Offset, t: Float) {
    // "Break and join" (decided 2026-12-04): the rest of the ring dims, the ring cracks open at the missed days,
    // thick gold pours into the break, and the break closes with a glint. A gold seam stays.
    if (slots.isEmpty()) return
    val k = geo.k()
    val n = slots.size
    val dimIn = seg(t, .04f, .14f); val dimOut = seg(t, .74f, .84f)
    val open = ez(seg(t, .06f, .18f)) - ez(seg(t, .56f, .68f))
    val drop = seg(t, .12f, .26f); val flow = seg(t, .26f, .56f); val join = seg(t, .56f, .68f); val cool = seg(t, .68f, .8f)
    val g0 = slots.first().toFloat()
    val g1 = g0 + n
    val head = g0 + n * ez(flow)
    val steps = 11 * n

    // Dim everything else so the eye lands on the break.
    val scrim = .6f * (dimIn - dimOut)
    if (scrim > 0f) rect(0f, 0f, ds.size.width, ds.size.height, 0f, bg, scrim)

    // The days on each side pull away from the break, and come back as the gold joins it (decided 2026-12-05).
    if (open > .01f) {
        val amp = geo.amplitude
        for ((edge, dir) in listOf(g0 to -1f, g1 to 1f)) {
            val a0 = if (dir < 0f) edge - 3f else edge
            val band = Path().apply {
                for (j in 0..18) { val p = geo.at(a0 + 3f * j / 18f, geo.radius + .45f * amp); if (j == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            }
            stroke(band, bg, 1.5f * amp, 1f, cap = androidx.compose.ui.graphics.StrokeCap.Butt)
        }
        for (b in geo.beats) {
            val dist = if (b.slot < g0) g0 - 1f - b.slot else if (b.slot >= g1) b.slot - g1 else continue
            if (dist > 2.5f) continue
            val dir = if (b.slot < g0) -1f else 1f
            val rot = dir * .26f * open * (1f - dist / 3f) * geo.slotAngle.toFloat()
            val cs = kotlin.math.cos(rot); val sn = sin(rot)
            val pts = b.line.points
            val moved = Path().apply {
                var j = 0
                while (j < pts.size) {
                    val x = pts[j] - geo.cx; val y = pts[j + 1] - geo.cy
                    val px = geo.cx + x * cs - y * sn; val py = geo.cy + x * sn + y * cs
                    if (j == 0) moveTo(px, py) else lineTo(px, py)
                    j += 2
                }
            }
            stroke(moved, dim, 2.4f * k)
        }
    }

    val crackPts = (0..steps).map { j ->
        val a = g0 + n * j.toFloat() / steps
        val jit = (if (j % 2 == 1) 1f else -1f) * (3 + 5 * rnd(j * 7.3f)) * k
        geo.at(a, geo.radius + jit)
    }
    fun crackPath(upTo: Int) = Path().apply { crackPts.take(upTo + 1).forEachIndexed { j, p -> if (j == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    if (join < 1f) stroke(crackPath(steps), sk, 2.4f * k, .9f * (1 - join))

    // The broken ends: two jagged edges that pull apart, with a few chips falling away.
    if (open > .02f) {
        val w = .32f * open
        for ((edge, dir) in listOf(g0 to -1f, g1 to 1f)) {
            val a = geo.at(edge + dir * w, geo.radius - 9f * k)
            val b = geo.at(edge + dir * (w + .12f), geo.radius + 1f * k)
            val c2 = geo.at(edge + dir * w, geo.radius + 10f * k)
            val shard = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c2.x, c2.y) }
            stroke(shard, h2, 3f * k, open)
            for (i in 0 until 3) {
                val f = seg(t, .08f + .02f * i, .3f + .03f * i)
                if (f <= 0f || f >= 1f) continue
                val from = geo.at(edge + dir * (.1f + .12f * i), geo.radius + (rnd(i * 3.1f + edge) - .5f) * 10f * k)
                circle(from.x + dir * 6f * k * f, from.y + 34f * k * f * f, (2.2f - .5f * i) * k, h2, 1 - f)
            }
        }
    }

    // A drop of gold leaves the CPR dots and lands at the start of the break.
    if (drop > 0f && drop < 1f) {
        val e = geo.at(g0)
        val x = lerp(chip.x, e.x, ez(drop)); val y = lerp(chip.y, e.y, drop * drop)
        glow(x, y, 22 * k, gold, .7f)
        circle(x, y, 6.5f * k, gold)
        circle(x - 1.5f * k, y - 1.5f * k, 2.2f * k, h2)
    }

    // Thick molten gold pours along the break.
    if (flow > 0f) {
        val k1 = ((head - g0) / n * steps).roundToInt()
        val part = crackPath(k1)
        val thick = lerp(8f, 3.2f, cool)
        stroke(part, gold, (thick + 10f) * k, .22f)
        stroke(part, gold, thick * k)
        stroke(part, h2, 1.6f * k, .8f * (1 - cool))
        if (flow < 1f) { val hp = geo.at(head); glow(hp.x, hp.y, 26 * k, h2, .85f); circle(hp.x, hp.y, 5f * k, h2) }
        slots.forEach { i ->
            val f = cl(head - i)
            if (join <= 0f && f > .5f) savedDay(geo, i, ez((f - .5f) * 2) * .999f, true)
        }
        if (join > 0f) slots.forEach { savedDay(geo, it, 1f, true) }
    }

    // The join: one glint runs back along the seam as the break closes.
    if (join > 0f && join < 1f) {
        val at = geo.at(lerp(g1, g0, join))
        glow(at.x, at.y, 30 * k, h2, .9f * (1 - kotlin.math.abs(join - .5f) * 2f) + .2f)
        circle(at.x, at.y, 3.5f * k, white, 1 - join)
    }
    finishGlow(geo, slots, cool)
}
