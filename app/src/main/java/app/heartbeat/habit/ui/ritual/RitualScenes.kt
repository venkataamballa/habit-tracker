package app.heartbeat.habit.ui.ritual

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The comeback rituals, ported from the screen tree's mockups (pluckOrig, listen2 + stethoscope, shockClear,
 * drop2, stitch, breathe, lantern2, pacemaker, ember). The tree plays each as a loop of t; here every phase is
 * driven by the person's gesture ([RitualFrame]) and, once committed, by seconds since the commit (r).
 */

/** What every ritual scene knows about the habit. Frozen when the ritual opens. */
data class SceneData(
    val name: String,
    val dayLine: String,
    /** The 17 days before today, oldest first: G beat, R missed, space before the habit began. */
    val past17: String,
    /** The current ring as the tree's pattern string (today is T), and today's slot. */
    val ring: String,
    val todaySlot: Int,
    val before: Int,
    val after: Int,
    val badgeBefore: Badge,
    val badgeAfter: Badge,
)

/** The live state of a ritual, as the scenes read it. */
class RitualFrame(
    /** Seconds since the ritual opened. */
    val clock: Float,
    /** Hold / charge / drag progress 0..1 (1 = ready to let go). */
    val hold: Float,
    val holding: Boolean,
    /** Seconds since the ritual was committed (logged), or negative before. */
    val r: Float,
    /** Breaths, taps or swipes done. */
    val count: Int,
    /** When each tap or swipe happened (seconds since open). */
    val times: List<Float>,
    /** Breathe: current breath size 0..1; Listen: the chest piece's slot; Stitch: how far it is sewn. */
    val value: Float,
    val inhaling: Boolean,
    /** Listen: movement of the chest piece this frame (for the tube's sway). */
    val vx: Float,
    val vy: Float,
    /** Ember: the live swipe (frame y where it started, and where the finger is), or NaN. */
    val swipeFrom: Float,
    val swipeAt: Float,
    /** Seconds since a gentle "not yet" (wobble), or a large number. */
    val nudge: Float,
) {
    val logged get() = r >= 0f
}

private fun Sketch.pkg(x: Float, y: Float, r: Float, op: Float) {
    if (r <= 0f) return
    val b = Brush.radialGradient(0f to h2.copy(alpha = .6f), .4f to h1.copy(alpha = .28f), 1f to ac.copy(alpha = 0f), center = Offset(x, y), radius = r)
    circle(x, y, r, b, op)
}

/** The count roll and kick shared by the endings: roll over [a]..[b] seconds, kick right after. */
private fun rollU(r: Float, a: Float, b: Float) = ez(seg(r, a, b))
private fun kickK(r: Float, a: Float, b: Float, k: Float = 1.1f) = if (r < a) 1f else kf(seg(r, a, b), floatArrayOf(0f, .3f, 1f), floatArrayOf(1f, k, 1f))

// =====================================================================================================
// PLUCK, the original: pull the heartstring and let it ring
// =====================================================================================================
fun Sketch.pluck(d: SceneData, f: RitualFrame) {
    val S = d.past17
    val X0 = 34f; val w = 15f; val Y = 420f; val A = 96f; val D = 88f; val RX = 390f; val WY = 544f
    fun amp(p: Int) = A * (.35f + .093f * min(p, 7))
    val tX = X0 + 17 * w; val px = tX + w / 2; val tEnd = tX + w
    val logged = f.logged; val r = f.r; val s = f.clock
    val pulled = !logged && f.hold > 0f
    val taut = !logged && f.hold >= 1f && f.holding
    var dy: Float
    if (!logged) {
        dy = D * ez(f.hold)
        if (taut) dy += sin(s * 90) * .7f
    } else dy = D * kf(r / .8f, floatArrayOf(0f, .12f, .28f, .46f, .64f, .82f, 1f), floatArrayOf(1f, -.42f, .26f, -.14f, .07f, -.03f, 0f))
    val xEnd = if (logged) tX else px
    val angDeg = (atan2(dy, px - X0) * 180 / PI).toFloat()
    val counted = r >= 1.5f
    hdr(d.name, d.dayLine)
    badge(if (r >= .9f) d.badgeAfter else d.badgeBefore)
    if (logged) {
        val u = seg(r, 0f, 1.5f)
        val sc = kf(u, floatArrayOf(0f, .25f, 1f), floatArrayOf(.15f, 1.1f, 1f)); val op = kf(u, floatArrayOf(0f, .25f, 1f), floatArrayOf(0f, 1f, .34f))
        pkg(px, Y - 30, 110 * sc, op)
    }
    // the wire round the peg, down to the count
    val wire = Path().apply { moveTo(X0, Y); quadraticTo(X0 - 10, Y, X0 - 10, Y + 10); lineTo(X0 - 10, WY) }
    stroke(wire, if (counted) dim else ln, 2f)
    val strC = if (pulled) h1 else if (logged) dim else ls
    val trem = if (taut) sin(s * 140) * .7f else 0f
    translate(0f, trem) {
        val rx0 = if (logged) tEnd else px
        val rdy = if (logged) dy * (tEnd - X0) / (px - X0) else dy
        line(rx0, Y + rdy, RX, Y, strC, 1.8f)
        skewedY(angDeg, X0, Y) {
            line(X0, Y, xEnd, Y, strC, 1.8f)
            var pos = 0
            val runLen = (tX - X0) + 15.7f + (WY - (Y + 10))
            S.forEachIndexed { k, ch ->
                val x = X0 + k * w
                if (ch == 'R') { pos = 0; line(x + w * .14f, Y, x + w * .86f, Y, sk, 2.8f); return@forEachIndexed }
                if (ch != 'G') { pos = 0; return@forEachIndexed }
                val a = amp(pos); pos++
                val far = (tX - (x + w / 2)) / (tX - X0); val K = .4f - .26f * far; val delay = .15f + (tX - (x + w / 2)) / runLen * 1.25f
                val u = if (logged) seg(r, delay, delay + .7f) else 0f
                val sy = if (u > 0f && u < 1f) kf(u, floatArrayOf(0f, .22f, .46f, .68f, 1f), floatArrayOf(1f, 1 + K, 1 - K * .55f, 1 + K * .25f, 1f)) else 1f
                val col = if (u > 0f && u < 1f) mix(dim2, h2, kf(u, floatArrayOf(0f, .22f, 1f), floatArrayOf(0f, 1f, 0f))) else if (counted) dim else dim2
                stroke(beatPath(x, Y, w, a * sy), col, 2.2f)
            }
            if (logged) {
                val land = kf(seg(r, .03f, .98f), floatArrayOf(0f, .26f, .48f, .68f, .84f, 1f), floatArrayOf(.02f, 2.3f, .72f, 1.14f, .96f, 1f))
                listOf(Triple(.12f, .8f, h1 to 2f), Triple(.3f, .9f, ac to 1.6f)).forEach { (dl, du, cw) ->
                    val u = seg(r, dl, dl + du)
                    if (u > 0f && u < 1f) stroke(beatPath(tX, Y, w, amp(0) * lerp(1f, 3.1f, u)), cw.first, cw.second, kf(u, floatArrayOf(0f, .15f, 1f), floatArrayOf(0f, .55f, 0f)))
                }
                glow(px, Y - 20, 16f, h1, .5f)
                stroke(beatPath(tX, Y, w, amp(0) * land), h2, 3f)
            }
        }
    }
    // the comet runs back along the string and down to the count
    if (logged) {
        val u = seg(r, .15f, 1.4f)
        if (u > 0f && u < 1f) {
            val run = Path().apply { moveTo(tX, Y); lineTo(X0, Y); quadraticTo(X0 - 10, Y, X0 - 10, Y + 10); lineTo(X0 - 10, WY) }
            stroke(partOf(run, max(0f, 1.05f * u - .05f), min(1f, 1.05f * u)), h2, 3.4f)
        }
    }
    // the pick
    var pdy = dy
    if (logged) pdy = D * (1 - kf(seg(r, .12f, .72f), floatArrayOf(0f, .6f, .8f, 1f), floatArrayOf(0f, 1.08f, .97f, 1f)))
    if (pulled) pkg(px, Y + 28 + pdy, 70 * (.4f + .6f * f.hold) * (if (taut) 1 + .08f * sin(s * 12) else 1f), f.hold)
    val lub = if (!logged && !pulled) bump((s % 1.2f) / 1.2f, .12f, .06f) else 0f
    if (lub > .01f) glow(px, Y + 28, 30f, h1, .5f * lub)
    val pc = if (logged) sf else if (f.hold >= 1f) h2 else if (pulled) h1 else ac
    val pick = svg("M22 2C27 2 30 8 35 20 40 31 42 36 42 40 42 47 34 50 22 50 10 50 2 47 2 40 2 36 4 31 9 20 14 8 17 2 22 2Z")
        .placed(px - 22, Y + 2 + pdy + (if (taut) trem else 0f), 1f)
    fill(pick, pc)
    stroke(pick, if (logged) dim else pc, 1.5f)
    val hint = when {
        logged -> if (r > 2.4f) "It's beating again" else "Ringing…"
        f.hold >= 1f -> "Let go"
        f.nudge < 1.6f -> "Hold a little longer"
        pulled -> "Keep holding"
        else -> "Hold to pluck"
    }
    text(px, Y + 92 + pdy, 13f, hint, if (logged) ac else if (f.hold >= 1f) h2 else t2, 500, Anchor.MIDDLE)
    if (f.holding && !logged) touch(px, Y + 30 + pdy)
    // the count rolls with a kick and a bloom
    val ru = rollU(r, 1.4f, 2.15f); val kick = if (logged) kf(seg(r, 1.38f, 1.93f), floatArrayOf(0f, .3f, 1f), floatArrayOf(1f, 1.1f, 1f)) else 1f
    if (logged && r >= 1.36f) { val bu = seg(r, 1.36f, 2.46f); pkg(94f, 608f, 100 * lerp(.25f, 1.7f, bu), kf(bu, floatArrayOf(0f, .22f, 1f), floatArrayOf(0f, 1f, 0f))) }
    countRoll(24f, 642f, 112f, "${d.before}", "${d.after}", ru, kick)
    text(24f, 682f, 16f, "beats logged", ink, 600)
    text(24f, 704f, 13f, if (counted) "Back in rhythm" else if (logged) "Ringing…" else "Your heart slipped a little", if (counted) ac else t2)
}

// =====================================================================================================
// LISTEN: find the faint pulse with a stethoscope
// =====================================================================================================
private val MET = androidx.compose.ui.graphics.Color(0xFFC9CED8)
private val METD = androidx.compose.ui.graphics.Color(0xFF7E8594)
private val TUBE = androidx.compose.ui.graphics.Color(0xFF3B414E)
private val TUBEH = androidx.compose.ui.graphics.Color(0xFF59606E)
private val DIAPH = androidx.compose.ui.graphics.Color(0xFF1E222A)
private val DIAPH2 = androidx.compose.ui.graphics.Color(0xFF2C323D)

/** The slot (0..30) under a frame point, measured round the ring centre. */
fun ringSlotAt(p: Offset, cx: Float = 195f, cy: Float = 419f): Float {
    var a = atan2(cx - p.x, p.y - cy)
    if (a < 0) a += (2 * PI).toFloat()
    var s = a / (2 * PI).toFloat() * N_SLOTS - .5f
    if (s < 0) s += N_SLOTS
    return s
}

fun slotDistance(a: Float, b: Float): Float {
    val d = abs(a - b) % N_SLOTS
    return min(d, N_SLOTS - d)
}

private fun Sketch.stethoscope(x: Float, y: Float, op: Float, prox: Float, t: Float, beatPh: Float, on: Float, vx: Float, vy: Float) {
    val drop = on * 190
    val jx = 195f; val jy = 744 + drop
    val tilt = cl(vx * -0.9f, -28f, 28f)
    val rx = (x - 195) / 130; var dx = rx * 1.1f; var dy = 1f; val dl = hypot(dx, dy); dx /= dl; dy /= dl
    val ra = atan2(dy, dx) + tilt * PI.toFloat() / 180
    val ux = cos(ra); val uy = sin(ra)
    val sx = x + ux * 40; val sy = y + uy * 40
    val sw = cl(-vx * 2.6f, -90f, 90f); val swy = cl(-vy * .8f, -30f, 30f)
    val ex = sx + ux * 70 + sw * .35f
    val E = if (on < 1f) Offset(jx, jy) else Offset(ex, 900f)
    val hx = if (on < 1f) jx else ex
    val p1 = Offset(sx + ux * 85 + sw, sy + uy * 85 + 60 + swy)
    val p2 = Offset(hx + sw * .5f, max(sy + 150, E.y - 260))
    val tube = Path().apply { moveTo(sx, sy); cubicTo(p1.x, p1.y, p2.x, p2.y, E.x, E.y) }
    group(op) {
        if (on < 1f) translate(0f, drop) {
            stroke(svg("M195 744C185 726 163 708 161 680M195 744C205 726 227 708 229 680"), TUBE, 7f)
            circle(195f, 744f, 5.5f, MET)
            stroke(svg("M161 682C151 650 151 628 175 610M229 682C239 650 239 628 215 610"), MET, 3.6f)
            stroke(svg("M159 664Q195 680 231 664"), METD, 2f)
            rotated(-35f, 178f, 608f) { ellipse(178f, 608f, 7f, 5.5f, DIAPH) }
            rotated(35f, 212f, 608f) { ellipse(212f, 608f, 7f, 5.5f, DIAPH) }
        }
        val overCount = abs(x - 195) < 90 && y < 330
        group(if (overCount) .45f else 1f) {
            stroke(tube, TUBE, 7.5f)
            translate(-1.5f, -1.5f) { stroke(tube, TUBEH, 1.8f, .75f) }
        }
        // lub-dub glints travel up the tube to your ears
        if (prox > .5f || t >= .44f) {
            listOf(0f to 1f, .18f to .7f).forEach { (o, k) ->
                val u = beatPh - o
                if (u > 0f && u < .6f) {
                    val fr = u / .6f
                    stroke(partOf(tube, fr, min(1f, fr + .06f)), h2, 6 * k, (1 - fr) * .9f * max(prox, .6f))
                }
            }
        }
        val pressed = t >= .44f && t < .66f
        val press = if (pressed) 1 - .05f * bump(t, .5f, .04f) - .04f else 1f
        ellipse(x + 4, y + 7, 29 * press, 26 * press, black, if (pressed) .45f else .3f)
        rotated((ra * 180 / PI).toFloat(), x, y) {
            circle(x - 30, y, 14f, METD); ringStroke(x - 30, y, 14f, white, 1f, .35f); circle(x - 33, y, 8f, DIAPH)
            rect(x + 22, y - 4.5f, 20f, 9f, 3f, MET); rect(x + 26, y - 6.5f, 5f, 13f, 2f, androidx.compose.ui.graphics.Color(0xFFE9ECF1)); rect(x + 38, y - 6f, 6f, 12f, 2f, METD)
        }
        scaled(press, x, y) {
            circle(x, y, 27f, MET)
            ringStroke(x, y, 24f, METD, 1.2f)
            circle(x, y, 21f, DIAPH)
            ringStroke(x, y, 15f, DIAPH2, 1.2f)
            ringStroke(x, y, 8f, DIAPH2, 1f)
            circle(x, y, 4 + prox * 6 * bump(beatPh, .1f, .12f), h1, .25f + prox * .75f)
        }
    }
}

fun Sketch.listen(d: SceneData, f: RitualFrame) {
    val cx = 195f; val cy = 419f; val r = 130f
    val today = d.todaySlot
    // Before the tap, t follows the search; after it, the tree's timeline from the tap (.56) on.
    val prox = 1 - min(1f, slotDistance(f.value, today + 0f) / 7f)
    val near = slotDistance(f.value, today + 0f) < .75f
    val t = if (f.logged) .56f + f.r / 6.5f else if (near) .5f else .3f
    val beatPh = (f.clock * 1.385f) % 1f
    val after = t >= .72f
    val pat = d.ring.replaceRange(today, today + 1, if (after) "L" else "T")
    hdr(d.name, d.dayLine)
    badge(if (after) d.badgeAfter else d.badgeBefore)
    group(lerp(.4f, 1f, ez(seg(t, .62f, .84f)))) { ring(pat, cx, cy, r, 54f) }
    if (t >= .6f && t < .72f) stroke(slotPath(cx, cy, r, 54 * .4f, today, true, 0f, ez(seg(t, .6f, .72f))), h2, 3.8f)
    val w = seg(t, .7f, .9f)
    if (w > 0f && w < 1f) {
        val k = today - w * 12
        for (j in 0 until 3) {
            val i = (k + j).roundToInt()
            if (i in 0 until today && pat.getOrNull(i) == 'G') slotEcho(i, 54f, h2, 6 - j * 1.5f, .5f - j * .12f)
        }
    }
    val s = f.value
    val p = pt(cx, cy, r, ang(s, .5f))
    val sop = 1 - seg(t, .66f, .76f)
    val wob = if (f.nudge < .5f) sin(f.nudge * 50) * 6 * (1 - f.nudge / .5f) else 0f
    if (sop > 0f) {
        for (j in 0 until 3) {
            val ph = (beatPh * 1f + j / 3f) % 1f
            ringStroke(p.x, p.y, 28 + ph * 46, h1, 2f, (1 - ph) * (.12f + prox * .75f) * sop)
        }
        stethoscope(p.x + wob, p.y, sop, prox, t, beatPh, ez(seg(f.clock, 0f, .65f)), f.vx, f.vy)
    }
    if (t >= .56f && t < .68f) { val u = seg(t, .56f, .68f); circle(p.x, p.y, 22 + u * 40, white, .25f * (1 - u)) }
    countRoll(cx, cy + 30, 100f, "${d.before}", "${d.after}", rollU(f.r, .9f, 1.5f), kickK(f.r, 1.45f, 1.9f, 1.07f), Anchor.MIDDLE)
    text(cx, cy + 60, 15f, "beats logged", tx, 600, Anchor.MIDDLE)
    val msg = when {
        t >= .56f -> "Heard you. Back in rhythm"
        near -> "There it is. Tap."
        f.nudge < 1.6f -> "Keep listening"
        else -> "Move round the ring and listen"
    }
    text(195f, 200f, 15f, msg, if (near || f.logged) h1 else t2, 600, Anchor.MIDDLE)
}

// =====================================================================================================
// SHOCK: Clear!
// =====================================================================================================
private fun Sketch.paddles(cx: Float, y: Float, gap: Float, lit: Boolean, op: Float = 1f) {
    group(op) {
        for (flip in listOf(false, true)) {
            val x = if (flip) cx + gap else cx - gap
            rect(x - 26, y - 14, 52f, 28f, 10f, if (lit) ac else sf, strokeCol = if (lit) h2 else ls, strokeW = 1.6f)
            rect(x - 8, y + 14, 16f, 22f, 5f, if (lit) dim else ln)
        }
    }
}

fun Sketch.shock(d: SceneData, f: RitualFrame) {
    val X0 = 30f; val w = 17f; val Y = 330f; val tX = X0 + 17 * w; val px = tX + w / 2
    val pat = d.past17
    val r = f.r
    val shockU = if (f.logged) seg(r, 0f, .22f) else 0f
    val shocking = f.logged && r < .22f
    val pause = f.logged && r >= .22f && r < .8f
    val beat = f.logged && r >= .8f && r < 1.7f
    val done = f.logged && r >= .8f
    hdr(d.name, d.dayLine)
    badge(if (done) d.badgeAfter else d.badgeBefore)
    if (shocking) rect(0f, 0f, 390f, 820f, 0f, h2, .22f * (1 - shockU))
    val jump = if (shocking) -8 * sin(shockU * PI.toFloat()) else 0f
    translate(0f, jump) {
        line(X0, Y, tX, Y, ls, 1.6f)
        skippedMarks(pat, X0, Y, w)
        beatsOnly(pat, X0, Y, w, 96f, if (done) ac else dim, 2.2f, 1f)
        if (beat) {
            // a ripple of warmth runs back over the last beats
            val u = seg(r, .85f, 1.6f)
            listOf(15, 13, 11).forEachIndexed { j, k ->
                val v = seg(u, j * .2f, j * .2f + .5f)
                if (v > 0f && v < 1f) circle(X0 + k * w + w / 2, Y - 30, 10f - j * 2, h1, (.18f + j * .12f) * sin(v * PI.toFloat()) * 2)
            }
        }
        when {
            shocking -> {
                val pts = listOf(0f to 0f, .2f to -.1f, .35f to 1.9f, .5f to -.9f, .62f to .5f, .75f to 0f, 1f to 0f)
                val path = poly(pts.size - 1) { j -> Offset(tX + pts[j].first * w * 1.4f, Y - pts[j].second * 96 * .9f) }
                glow(px, Y - 60, 70f, h2, .55f)
                stroke(path, h2, 3.4f)
            }
            done -> {
                val u = ez(seg(r, .8f, 1.0f))
                glow(px, Y - 30, 34f, h1, .4f)
                stroke(beatPath(tX, Y, w, 96 * .35f * kf(u, floatArrayOf(0f, .6f, 1f), floatArrayOf(.1f, 1.6f, 1f))), h2, 3.2f)
            }
            else -> {
                line(tX, Y, tX + w, Y, ls, 1.6f)
                circle(px, Y, 4f, if (pause && (r % .5f) < .25f) h2 else ls)
            }
        }
    }
    val PY = 520f
    when {
        !f.logged && f.hold <= 0f -> {
            paddles(195f, PY, 70f, false)
            text(195f, PY + 80, 14f, if (f.nudge < 1.6f) "Hold a little longer" else "A few beats slipped. Hold, then let go.", t2, 400, Anchor.MIDDLE)
        }
        !f.logged && f.hold < 1f -> {
            glow(195f, PY, 60f, h1, .25f * f.hold + .05f)
            paddles(195f, PY, lerp(70f, 46f, ez(f.hold)), true)
            holdArc(195f, PY, 62f, f.hold)
            text(195f, PY + 92, 14f, "Keep holding…", h1, 600, Anchor.MIDDLE)
        }
        !f.logged -> {
            glow(195f, PY, 80f, h1, .45f + .1f * sin(f.clock * 20))
            paddles(195f, PY + sin(f.clock * 60) * .8f, 30f, true)
            holdArc(195f, PY, 62f, 1f, h2)
            text(195f, PY + 92, 15f, "Clear, let go", h2, 700, Anchor.MIDDLE)
        }
        shocking -> { paddles(195f, PY, 30f, true); hapt(195f, PY, 60f + 20 * shockU, .6f * (1 - shockU)) }
        pause -> { paddles(195f, PY, lerp(30f, 70f, ez(seg(r, .22f, .5f))), false); text(195f, PY + 80, 13f, "…", t2, 400, Anchor.MIDDLE) }
        else -> { paddles(195f, PY, 70f, false, .6f); text(195f, PY + 80, 13f, if (r < 1.7f) "The heart beats on its own" else "Back in rhythm", ac, 400, Anchor.MIDDLE) }
    }
    countBlock(
        24f, 720f, "${d.before}", "${d.after}", rollU(r, 1.0f, 1.55f), kickK(r, 1.5f, 1.95f),
        if (r >= 1.7f) "Back in rhythm" else if (beat) "Lub-dub" else "A little jolt brings it back", if (done) ac else null, 72f,
    )
}

// =====================================================================================================
// DROP: transfusion
// =====================================================================================================
private const val BEAD = "M20 0C20 10 4 22 4 34 4 44 11 50 20 50 29 50 36 44 36 34 36 22 20 10 20 0Z"

fun Sketch.drop(d: SceneData, f: RitualFrame) {
    val X0 = 34f; val w = 15f; val Y = 230f; val tX = X0 + 17 * w; val px = tX + w / 2; val PT = 540f; val IY = 600f
    val r = f.r
    val falling = f.logged && r < .35f
    val splash = f.logged && r >= .35f && r < .9f
    val fire = f.logged && r >= .9f && r < 1.8f
    val lit = f.logged && r >= .9f
    val pat = d.past17
    hdr(d.name, d.dayLine)
    badge(if (lit) d.badgeAfter else d.badgeBefore)
    // pool, with the heart reflected on its surface
    rect(0f, PT, 390f, 820 - PT, Brush.verticalGradient(listOf(sf, bg), startY = PT, endY = 820f))
    line(0f, PT, 390f, PT, ls, 1f)
    val hOp = if (lit) lerp(.4f, .75f, seg(r, .9f, 1.3f)) else .4f
    val hp = svg(HEART_D).placed(px - 66, IY - 30, 5.5f, 2.4f)
    group(hOp) { fill(hp, ac, .35f); stroke(hp, h1, 1.2f) }
    // the wire: past beats
    line(X0, Y, 390f, Y, ls, 1.8f)
    skippedMarks(pat, X0, Y, w)
    if (lit) beatsOnly(pat, X0, Y, w, 84f, h1, 7f, .22f)
    beatsOnly(pat, X0, Y, w, 84f, if (lit) ac else dim, 2.2f, 1f)
    fun bead(s: Float, dy: Float = 0f, op: Float = 1f) {
        val p = svg(BEAD).placed(px - 20 * s, Y - 2 + dy, s)
        group(op) { fill(p, ac); fill(svg(BEAD).placed(px - 20 * s + 6 * s, Y - 2 + dy + 10 * s, .5f * s), h2, .35f) }
    }
    if (!f.logged) {
        val hs = ez(f.hold)
        if (f.hold > 0f) {
            glow(px, Y + 30 * hs, 58 * hs, h1, .5f)
            ellipse(px, IY, 90f, 26f, h1, .22f * hs)
        }
        bead(lerp(.32f, 1.15f, hs) * (1 + .03f * sin(f.clock * 9) * hs))
        val label = when {
            f.hold >= 1f -> "Let go"
            f.hold > 0f -> "Keep holding…"
            f.nudge < 1.6f -> "Hold a little longer"
            else -> "Hold to fill"
        }
        text(px, Y + 46 + 46 * hs, if (f.hold >= 1f) 14f else 13f, label, if (f.hold >= 1f) h2 else t2, if (f.hold >= 1f) 600 else 400, Anchor.MIDDLE)
    }
    if (falling) {
        val u = r / .35f
        val yy = lerp(0f, IY - 60 - Y, u * u)
        line(px, Y + 40, px, Y + 40 + yy, h1, 3f, .5f, dash = floatArrayOf(2f, 10f))
        bead(lerp(1.15f, .7f, u), yy)
    }
    if (splash) {
        val u = seg(r, .35f, .9f)
        ellipse(px, IY, 80 * ez(min(1f, u * 3)), 24 * ez(min(1f, u * 3)), h2, .35f * (1 - u))
        listOf(Triple(40f, 12f, h2 to 2.6f), Triple(78f, 23f, h1 to 2f), Triple(120f, 36f, ac to 1.5f)).forEachIndexed { j, (rx, ry, cw) ->
            val v = seg(u, j * .12f, 1f)
            if (v > 0f) ellipse(px, IY, rx * (.4f + .6f * v), ry * (.4f + .6f * v), cw.first, 1 - v * .6f, cw.second)
        }
        val crown = svg("M3 42Q9 40 11 15Q15 35 21 37Q26 35 30 3Q34 35 39 37Q45 35 49 15Q51 40 57 42Q30 46 3 42Z")
        val cs = sin(min(1f, u * 1.6f) * PI.toFloat())
        if (cs > 0f) scaledXY(1f, cs, px, IY) { fill(crown.placed(px - 30, IY - 42, 1f), h1) }
        listOf(Triple(-50f, 40f, 5f), Triple(-30f, 70f, 6f), Triple(-11f, 92f, 7f), Triple(13f, 86f, 6f), Triple(31f, 64f, 5f), Triple(52f, 44f, 4f)).forEach { (dx, h, rr) ->
            val k = sin(u * PI.toFloat())
            circle(px + dx * (.6f + .6f * u), IY - h * k, rr / 1.6f, h2, 1 - u * .5f)
        }
    }
    if (fire) {
        val u = seg(r, .9f, 1.8f)
        listOf(Triple(150f, 45f, Triple(h1, 1.6f, .6f)), Triple(230f, 70f, Triple(ac, 1.2f, .35f)), Triple(310f, 94f, Triple(dim, 1f, .25f))).forEach { (rx, ry, c3) ->
            ellipse(px, IY, rx * (.6f + .4f * u), ry * (.6f + .4f * u), c3.first, c3.third * (1 - u), c3.second)
        }
        val beam = seg(r, .9f, 1.15f)
        rect(px - 7, lerp(IY, Y, beam), 14f, (IY - Y) * beam, Brush.verticalGradient(listOf(h1.copy(alpha = 0f), h1.copy(alpha = .55f)), startY = Y, endY = IY), 1 - seg(r, 1.3f, 1.8f))
        line(px, IY, px, lerp(IY, Y + 6, beam), h2, 3.2f, 1 - seg(r, 1.3f, 1.8f))
        glow(px, Y - 20, 40f, h1, .5f * beam)
        if (beam >= 1f) stroke(beatPath(tX, Y, w, 84 * .35f * 1.9f), h1, 1.6f, .45f * (1 - u))
    }
    if (lit) {
        val land = kf(seg(r, 1.1f, 1.6f), floatArrayOf(0f, .4f, .7f, 1f), floatArrayOf(.1f, 1.5f, .9f, 1f))
        if (r >= 1.1f) stroke(beatPath(tX, Y, w, 84 * .35f * land), h2, 3.2f)
        if (r >= 1.8f) text(px, Y + 46, 13f, "Full again", ac, 400, Anchor.MIDDLE)
    }
    countBlock(
        24f, 440f, "${d.before}", "${d.after}", rollU(r, 1.2f, 1.75f), kickK(r, 1.7f, 2.15f),
        when { r >= 1.8f -> "Full again. Welcome back"; fire -> "Today’s beat fires back"; f.holding -> "Hold… steady drip"; else -> "A few quiet days. Hold for a slow drip" },
        if (lit) ac else null, 96f,
    )
}

// =====================================================================================================
// STITCH: sew the flat gap back into a beat
// =====================================================================================================
/** Stitch gap ends, in frame x. */
const val STITCH_G0 = 19f + 2 * 44f
const val STITCH_G1 = 19f + 7 * 44f
const val STITCH_Y = 380f

fun Sketch.stitch(d: SceneData, f: RitualFrame) {
    val Y = STITCH_Y; val W = 44f; val X0 = 19f; val amp = 80f
    val g0 = STITCH_G0; val g1 = STITCH_G1; val tX = g1
    // Sewing follows the finger; after it reaches the end the tree's timeline plays from .5.
    val t = if (f.logged) .5f + f.r / 6.5f else .1f + .4f * f.value
    hdr(d.name, d.dayLine)
    badge(if (t >= .66f) d.badgeAfter else d.badgeBefore)
    line(X0, Y, g0, Y, ln, 1.6f)
    beatsOnly("GG", X0, Y, W, amp, dim, 2.6f, 1f)
    val wv = seg(t, .66f, .86f)
    if (wv > 0f && wv < 1f) {
        val xx = lerp(g0, X0, wv)
        circle(xx, Y - 30, 40f, h1, .22f)
        group(1 - abs(wv - .5f) * 2) { beatsOnly("GG", X0, Y, W, amp, ac, 3f, 1f) }
    }
    if (t >= .86f) beatsOnly("GG", X0, Y, W, amp, ac, 2.6f, 1f)
    val n = 41
    fun zig(x: Float): Float {
        val seg8 = (g1 - g0) / 14; val j = floor((x - g0) / seg8).toInt(); val fr = ((x - g0) / seg8) - j
        val ya = if (j % 2 != 0) 16f else -16f; val yb = if ((j + 1) % 2 != 0) 16f else -16f
        return Y + lerp(ya, yb, fr)
    }
    fun tgt(x: Float) = Y - ecg((x - g0) / (g1 - g0)) * amp * .8f
    val sewU = if (f.logged) 1f else f.value
    val pullU = ez(seg(t, .52f, .64f))
    if (t < .52f) line(g0 + 6, Y, g1 - 6, Y, sk, 3f, 1 - seg(t, .4f, .52f))
    val lastX = g0 + (g1 - g0) * sewU
    val th = Path()
    var started = false
    for (q in 0 until n) {
        val x = g0 + (g1 - g0) * q / (n - 1)
        if (x > lastX + .01f) break
        val y = lerp(zig(x), tgt(x), pullU)
        if (!started) { th.moveTo(x, y); started = true } else th.lineTo(x, y)
    }
    if (started && sewU > 0f) {
        if (pullU > 0f) glow((g0 + g1) / 2, Y - 40, 60f, h1, .35f * bump(t, .62f, .05f))
        stroke(th, if (pullU > .9f) h2 else h1, lerp(2f, 3.2f, pullU))
    }
    // Mended mark (decided 2026-12-03): a small knot on each mended day; the last one, next to the day you
    // came back, is a tiny heart and a little brighter.
    if (pullU >= 1f) {
        val inK = seg(t, .64f, .72f)
        for (i in 0 until 5) {
            val x = g0 + (i + .5f) * W
            val y = tgt(x)
            if (i < 4) circle(x, y, 3.4f, gold, .85f * inK)
            else { glow(x, y, 16f, gold, .3f * inK); heartAt(x, y, .62f, fillCol = gold, op = inK) }
        }
    }
    // the needle follows the thread
    if (t < .56f) {
        val x = lastX; val y = zig(min(x, g1 - .01f))
        val dir = if (floor((x - g0) / ((g1 - g0) / 14)).toInt() % 2 != 0) -1 else 1
        val op = 1 - seg(t, .5f, .56f)
        group(op) {
            rotated(-50f + dir * 18, x, y) {
                line(x, y, x, y - 58, ink, 2.6f)
                ellipse(x, y - 50, 2.2f, 5f, bg, 1f, 1.2f)
            }
        }
        if (f.holding && !f.logged) touch(x + 24, y - 40)
    }
    // today's beat follows
    val td = seg(t, .74f, .86f)
    line(tX, Y, tX + W, Y, ln, 1.6f)
    if (td > 0f) { glow(tX + W / 2, Y - 24, 30f, h1, .4f * td); stroke(beatPath(tX, Y, W, amp * .4f, td), h2, 3.2f) }
    else circle(tX + W / 2, Y, 4f, ls)
    val msg = when {
        f.logged && t >= .66f -> "Mended"
        f.logged -> "Pull it tight"
        f.nudge < 1.6f -> "Carry the needle all the way across"
        f.value > 0f -> "Keep stitching…"
        else -> "Draw across the gap"
    }
    text(195f, 540f, 16f, msg, if (f.logged) h1 else t2, 600, Anchor.MIDDLE)
    val rt = (t - .5f) * 6.5f
    countBlock(24f, 720f, "${d.before}", "${d.after}", if (f.logged) rollU(rt, 1.9f, 2.4f) else 0f, if (f.logged) kickK(rt, 2.35f, 2.8f) else 1f,
        if (t >= .8f) "A few quiet days, mended" else "A few quiet days", if (t >= .8f) ac else null, 72f)
}

// =====================================================================================================
// BREATHE: three slow breaths, the monitor slows with you
// =====================================================================================================
fun Sketch.breathe(d: SceneData, f: RitualFrame) {
    val k = f.count
    val s = f.value
    val after = f.logged
    val r = f.r
    val beat = if (after) bump(r, .35f, .14f) + .7f * bump(r, .62f, .14f) else 0f
    hdr(d.name, d.dayLine)
    badge(if (after) d.badgeAfter else d.badgeBefore)
    // the monitor slows
    val Y = 226f
    val calm = cl(if (after) 1f else (k + (if (f.inhaling) s * .5f else .5f + (1 - s) * .5f) * (if (s > 0f || !f.inhaling) 1f else 0f)) / 3f)
    val gap = lerp(70f, 140f, calm)
    val off = (f.clock * lerp(100f, 40f, calm)) % gap
    val mon = Path()
    mon.moveTo(24f, Y)
    var x = 24 - off + gap
    while (x < 380) {
        mon.lineTo(x - 20, Y)
        for (q in 0..12) { val tt = q / 12f; mon.lineTo(x - 20 + tt * 40, Y - ecg(tt) * lerp(18f, 46f, calm)) }
        x += gap
    }
    clipped(Path().apply { addRect(Rect(24f, 150f, 366f, 260f)) }) { stroke(mon, if (after) ac else dim, 2.2f) }
    // the breath
    val rr = lerp(70f, 150f, s) + beat * 14
    halo(195f, 450f, rr * 1.25f, h1, ac)
    listOf(1f, .78f, .56f).forEachIndexed { j, q -> ringStroke(195f, 450f, rr * q, h1, 1.4f + j * .4f, .18f + j * .14f + s * .2f) }
    heartAt(195f, 450f, 3 + s * 3.2f + beat * .8f, fillCol = if (after) ac else h1, fillOp = if (after) .9f else .25f + s * .5f, strokeCol = h2, strokeW = 2f)
    val msg = when {
        after -> "Steady again"
        f.nudge < 1.6f -> "A little longer"
        f.holding && f.inhaling && s >= 1f -> "…and let go"
        f.holding && f.inhaling -> "Breathe in…"
        !f.inhaling -> "…and breathe out"
        s > .02f -> "Hold to carry on"
        else -> "Hold to breathe in"
    }
    text(195f, 660f, 20f, msg, if (after) h1 else tx, 600, Anchor.MIDDLE)
    for (j in 0 until 3) {
        val filled = j < k || after
        if (filled) circle(177f + j * 18, 692f, 5f, h1) else ringStroke(177f + j * 18, 692f, 5f, h1, 1.6f)
    }
    if (f.holding && f.inhaling) { circle(195f, 756f, 24 + s * 6, white, .14f); ringStroke(195f, 756f, 24f, white, 2f, .6f) }
    countRoll(24f, 800f, 22f, "${d.before}", "${d.after}", rollU(r, .5f, .9f), kickK(r, .85f, 1.2f))
    text(24f + (if (after) 14f * "${d.after}".length else 14f * "${d.before}".length), 800f, 13f, "beats logged", t2)
}

// =====================================================================================================
// LANTERN: keep a light on
// =====================================================================================================
private const val LBODY = "M40 4C61 4 74 19 74 41 74 61 63 76 58 90L22 90C17 76 6 61 6 41 6 19 19 4 40 4Z"

private fun Sketch.lanSmall(x: Float, y: Float, fillCol: androidx.compose.ui.graphics.Color, strokeCol: androidx.compose.ui.graphics.Color?, op: Float = 1f, dashed: Boolean = false) {
    val p = Path().apply {
        moveTo(x, y - 7); cubicTo(x + 4, y - 7, x + 5.5f, y - 4, x + 5.5f, y - 1); cubicTo(x + 5.5f, y + 2.5f, x + 3.7f, y + 5, x + 3, y + 7)
        lineTo(x - 3, y + 7); cubicTo(x - 3.7f, y + 5, x - 5.5f, y + 2.5f, x - 5.5f, y - 1); cubicTo(x - 5.5f, y - 4, x - 4, y - 7, x, y - 7); close()
    }
    group(op) {
        fill(p, fillCol)
        if (strokeCol != null) stroke(p, strokeCol, if (dashed) 1.1f else 1.2f, dash = if (dashed) floatArrayOf(1.6f, 2.2f) else null)
    }
}

private fun Sketch.bigLantern(cx: Float, cy: Float, s: Float, lit: Boolean, rot: Float = 0f, warm: Float = if (lit) 1f else 0f) {
    rotated(rot, cx, cy) {
        val ox = cx - 40 * s; val oy = cy - 54 * s
        if (warm > 0f) {
            val hb = Brush.radialGradient(0f to h1.copy(alpha = .45f), .45f to ac.copy(alpha = .16f), 1f to ac.copy(alpha = 0f), center = Offset(cx, cy), radius = 120 * s)
            circle(cx, cy, 120 * s, hb, warm)
        }
        val body = svg(LBODY).placed(ox, oy, s)
        if (warm > 0f) {
            val paper = Brush.radialGradient(
                0f to h2, .35f to h1, .7f to ac, 1f to dim,
                center = Offset(ox + 40 * s, oy + (4 + 86 * .84f) * s), radius = 88 * .88f * s,
            )
            fill(body, sf)
            fill(body, paper, warm)
        } else fill(body, sf)
        stroke(body, mix(ls, h2, warm), 1.5f)
        stroke(svg("M40 4C31 28 30 62 33 90M40 4C49 28 50 62 47 90").placed(ox, oy, s), mix(ls, dim, warm), 1f, .55f)
        line(ox + 22 * s, oy + 90 * s, ox + 58 * s, oy + 90 * s, mix(ls, dim2, warm), 2.4f)
        if (warm > .5f) fill(svg("M40 82C44.5 88 46 91.5 46 95 46 98.6 43.4 101 40 101 36.6 101 34 98.6 34 95 34 91.5 35.5 88 40 82Z").placed(ox, oy, s), h2, (warm - .5f) * 2)
        else { circle(ox + 40 * s, oy + 95 * s, 5 * s, ac, .25f); circle(ox + 40 * s, oy + 95 * s, 2.6f * s, ac) }
    }
}

fun Sketch.lantern(d: SceneData, f: RitualFrame) {
    val pat = d.past17 + "T"
    val X0 = 34f; val W = 19.4f; val BASE = 346f; val A = 122f
    fun lift(p: Int) = A * (.35f + .093f * min(p, 7))
    val pos = ArrayList<Offset>()
    var run = 0
    pat.forEachIndexed { k, ch ->
        val x = X0 + k * W
        var y = BASE
        when (ch) {
            'G' -> { y = BASE - lift(run); run++ }
            'T' -> y = BASE - lift(run)
            else -> run = 0
        }
        pos.add(Offset(x, y))
    }
    val sxy = pos[17]; val G = Offset(290f, 640f)
    val r = f.r
    val rising = f.logged && r < 1.6f
    val arrive = f.logged && r >= 1.6f && r < 2.5f
    val lit = f.logged && r >= 1.6f
    val done = f.logged && r >= 2.5f
    hdr(d.name, d.dayLine)
    badge(if (lit) d.badgeAfter else d.badgeBefore)
    if (lit) {
        val b = Brush.radialGradient(0f to h1.copy(alpha = .22f), 1f to ac.copy(alpha = 0f), center = Offset(195f, 290f), radius = 230f)
        scaledXY(1f, 150f / 230f, 195f, 290f) { circle(195f, 290f, 230f, b, seg(r, 2.2f, 2.8f)) }
    }
    // the thread: the heartbeat traced through the lanterns
    val th = poly((if (lit) 18 else 17) - 1) { k -> pos[k] }
    stroke(th, if (lit) dim else ln, if (lit) 1.3f else 1f)
    val waveAt = if (arrive) lerp(17f, -2f, seg(r, 1.6f, 2.5f)) else -99f
    pat.forEachIndexed { k, ch ->
        if (k == 17) return@forEachIndexed
        val p = pos[k]
        when (ch) {
            'R' -> lanSmall(p.x, p.y, bg, sk, .85f)
            'G' -> {
                val near = abs(k - waveAt) < 2.5f
                val bright = done || near
                if (bright) circle(p.x, p.y, if (near && abs(k - waveAt) < 1f) 13f else 9f, h1, .25f)
                lanSmall(p.x, p.y, if (bright) (if (near && abs(k - waveAt) < 1f) h2 else h1) else ac, null, if (bright) 1f else .82f)
            }
        }
    }
    if (!lit) lanSmall(sxy.x, sxy.y, bg, dim, .9f, dashed = true)
    fun flight(t: Float): Offset {
        val e = if (t < .5f) 2 * t * t else 1 - ((-2 * t + 2) * (-2 * t + 2)) / 2
        return Offset(G.x + (sxy.x - G.x) * t + sin(t * PI.toFloat() * 2) * 12, G.y + (sxy.y - G.y) * e)
    }
    if (!f.logged) {
        val h = ez(f.hold)
        if (f.hold > 0f) ellipse(G.x, G.y + 66, 70f, 13f, h1, .22f * h)
        val sway = sin(f.clock * 1.6f) * 3 * (1 - h)
        bigLantern(G.x, G.y - 26 * h, lerp(.8f, 1.05f, h), f.hold > 0f, lerp(-5f + sway, 0f, h), warm = min(1f, h * 1.4f))
        val label = when {
            f.hold >= 1f -> "Let it go"
            f.hold > 0f -> "Keep holding…"
            f.nudge < 1.6f -> "Hold a little longer"
            else -> "Hold to light"
        }
        text(G.x, G.y + 78, if (f.hold >= 1f) 14f else 13f, label, if (f.hold >= 1f) h2 else t2, if (f.hold >= 1f) 600 else 400, Anchor.MIDDLE)
    }
    if (rising) {
        val t = ez(seg(r, 0f, 1.6f))
        val p = flight(t)
        val trail = poly(20) { j -> flight(t * j / 20) }
        stroke(trail, h1, 1.6f, .5f, dash = floatArrayOf(2f, 6f))
        bigLantern(p.x, p.y, lerp(1.05f, .22f, t), true, sin(t * PI.toFloat() * 3) * 5)
        text(G.x, G.y + 78, 13f, "Rising", ac, 400, Anchor.MIDDLE)
    }
    if (lit) {
        circle(sxy.x, sxy.y, if (arrive) 18f else 12f, h1, .3f)
        lanSmall(sxy.x, sxy.y, h2, null, 1f)
        if (done) text(G.x, G.y + 78, 13f, "It's beating again", ac, 400, Anchor.MIDDLE)
    }
    countBlock(
        24f, 700f, "${d.before}", "${d.after}", rollU(r, 1.7f, 2.25f), kickK(r, 2.2f, 2.6f),
        when { done -> "It’s beating again"; arrive -> "A wave of light runs back"; rising -> "Finding its place"; f.holding -> "Keep holding… let it go"; else -> "A light is waiting for you" },
        if (lit) ac else null, 80f,
    )
}

// =====================================================================================================
// PACEMAKER: tap along with the heart
// =====================================================================================================
const val PACE_PERIOD = 1.12f
const val PACE_TX = 195f
const val PACE_TY = 650f

fun Sketch.pacemaker(d: SceneData, f: RitualFrame) {
    val B = f.times
    val done = B.size
    val c = f.clock
    val HX = 195f; val HY = 400f; val S = 9.5f
    var pulse = 0f
    B.forEach { pulse += bump(c, it + .07f, .126f) }
    if (f.logged) pulse += bump(f.r, .5f, .11f) + .7f * bump(f.r, .8f, .11f)
    if (done == 0) pulse += .35f * bump((c % PACE_PERIOD) / PACE_PERIOD, .15f, .07f)
    hdr(d.name, d.dayLine)
    badge(Badge.RECOVERING, "Recovering", w = 132f)
    val Y = 214f
    line(30f, Y, 360f, Y, ln, 1.6f)
    listOf(110f, 195f, 280f).forEachIndexed { j, x ->
        val at = B.getOrNull(j) ?: return@forEachIndexed
        val u = seg(c, at, at + .35f)
        if (u > 0f) { glow(x, Y - 20, 24f, h1, .25f * u); stroke(beatPath(x - 30, Y, 60f, 60f, u), h2, 3f) }
    }
    val fl = B.fold(0f) { acc, at -> acc + ez(seg(c, at, at + .35f)) / 3 }
    val sc = S * (1 + .07f * pulse)
    val top = HY - 12.6f * sc; val h = 24 * sc; val ly = top + h * (1 - fl * .92f) - 4
    val onBeatWarmth = B.fold(0f) { acc, at -> val off = abs(((at + PACE_PERIOD / 2) % PACE_PERIOD) - PACE_PERIOD / 2); acc + if (off < .16f) bump(c, at + .1f, .3f) else 0f }
    glow(HX, HY, 130 + 40 * pulse, h1, .12f + .3f * pulse + (if (f.logged) .15f else 0f) + .25f * onBeatWarmth)
    val hp = heartPath(HX, HY, sc)
    clipped(hp) { rect(60f, ly, 270f, 320f, 0f, ac, .85f) }
    stroke(hp, if (done > 0) h1 else ls, 3f)
    // the tap target with approach rings, like a metronome
    val TX = PACE_TX; val TY = PACE_TY
    circle(TX, TY, 38f, sf)
    ringStroke(TX, TY, 38f, ls, 2f)
    heartAt(TX, TY, 1.3f, fillCol = ac, op = .8f)
    if (!f.logged) {
        val lead = PACE_PERIOD - (c % PACE_PERIOD)
        if (lead < .84f) { val u = lead / .84f; ringStroke(TX, TY, 38 + u * 90, h1, 1.5f + 2 * (1 - u), 1 - u) }
    }
    B.forEach { at ->
        val aft = c - at
        if (aft >= 0f && aft < .42f) { val u = aft / .42f; circle(TX, TY, 38 + u * 30, white, .3f * (1 - u)); hapt(TX, TY, 40 + u * 20, .5f * (1 - u)) }
    }
    for (j in 0 until 3) {
        if (j < done) circle(TX - 18 + j * 18, TY + 66, 5f, h1) else ringStroke(TX - 18 + j * 18, TY + 66, 5f, h1, 1.6f)
    }
    text(TX, TY + 100, 14f, if (done == 0) "Tap when the ring meets the heart" else if (done < 3) "Keep with it…" else "In rhythm", if (done < 3) t2 else h1, if (done < 3) 400 else 700, Anchor.MIDDLE)
    countRoll(24f, 800f, 22f, "${d.before}", "${d.after}", rollU(f.r, .4f, .8f), kickK(f.r, .75f, 1.1f))
    text(24f + 14f * "${if (f.r >= .6f) d.after else d.before}".length, 800f, 13f, "beats logged", t2)
}

// =====================================================================================================
// EMBER: breathe a dim ember back into a heart
// =====================================================================================================
fun Sketch.ember(d: SceneData, f: RitualFrame) {
    val nb = f.count
    val r = f.r
    val c = f.clock
    val heat = ez(cl(nb / 3f * .7f + (if (f.logged) seg(r, 0f, .8f) * .3f else 0f)))
    val EX = 195f
    // Two endings, no heart symbol (decided 2026-12-04): the ember rises to 6 o'clock and two lights draw the new
    // ring, or it rises to the middle and bursts once into the thirty days. Which one varies from one Ember to the next.
    val burst = d.before % 2 == 1
    val CX = 195f; val CY = 419f; val RR = 130f
    val rise = ez(seg(r, .32f, 1.0f)); val EY = lerp(600f, if (burst) CY else CY + RR, rise)
    val tight = if (burst) seg(r, 1.0f, 1.25f) else 0f
    val er = lerp(14f, 7f, rise) * (1 - .45f * tight)
    hdr(d.name, d.dayLine)
    badge(if (r >= 2.5f) d.badgeAfter else d.badgeBefore)
    val oldOp = .25f * (1 - seg(c, .16f, 2.4f))
    if (oldOp > 0f) group(oldOp) { ring(d.ring, 195f, 419f, 130f, 54f) }
    // the live swipe
    if (!f.swipeFrom.isNaN() && !f.logged) {
        val y0 = f.swipeFrom; val y1 = min(f.swipeFrom, f.swipeAt)
        line(EX, y0, EX, y1, white, 10f, .18f)
        circle(EX, y1, 18f, white, .14f)
        ringStroke(EX, y1, 18f, white, 2f, .6f)
    }
    // sparks after each breath
    f.times.forEachIndexed { bi, x ->
        val v = c - x
        if (v >= 0f && v < 1.12f) for (i in 0 until 9) {
            val r1 = rnd(i + bi * 100f + 1); val r2 = rnd(i * 3 + bi * 50f + 2)
            val q = v / 1.12f
            circle(EX + (r1 - .5f) * 90 * q, 600 - (40 + r2 * 160) * q, 1.2f + r2 * 1.8f, h2, 1 - q)
        }
    }
    val hop = if (burst) (if (r >= 1.25f) 0f else 1f) else 1 - seg(r, 1.0f, 1.5f)
    if (hop > 0f) group(hop) {
        val fl = 1 + .08f * sin(c * 9) * heat
        val eg = Brush.radialGradient(0f to h2.copy(alpha = .9f), .35f to h1.copy(alpha = .5f), 1f to ac.copy(alpha = 0f), center = Offset(EX, EY), radius = (40 + heat * 120) * fl)
        circle(EX, EY, (40 + heat * 120) * fl, eg, .15f + heat * .85f)
        ellipse(EX, EY, er * 1.3f, er, if (heat > .2f) ac else dim2)
        ellipse(EX - 3, EY - 2, er * .6f, er * .45f, h2, heat)
    }
    val TWO_PI = 2 * PI.toFloat()
    fun slot(i: Int, rad: Float): Offset { val a = (i + .5f) / 30f * TWO_PI; return Offset(CX - rad * sin(a), CY + rad * cos(a)) }
    fun day(q: Offset, heat2: Float) {
        if (heat2 > .02f) glow(q.x, q.y, 6 + 14 * heat2, h1, .5f * heat2)
        circle(q.x, q.y, 2.6f + 2f * heat2, if (heat2 > .5f) h2 else if (heat2 > .12f) ac else ls)
    }
    fun backOut(v: Float): Float { val w = v - 1; return 1 + 2.9f * w * w * w + 1.9f * w * w }
    val m = max(bump(r, 2.5f, .13f), .8f * bump(r, 2.85f, .13f))
    val rg = seg(r, 3.1f, 3.7f)
    if (f.logged && rg < 1f) group(1 - rg) {
        if (!burst) {
            val p = ez(seg(r, 1.0f, 2.2f))
            if (p > 0f) {
                for (i in 0 until 30) {
                    val fr = (i + .5f) / 30f
                    val dd = min(fr, 1 - fr) * 2
                    if (dd > p) continue
                    day(slot(i, RR * (1 + .04f * m)), max(cl(1 - (p - dd) * 4) * (1 - seg(r, 2.2f, 2.5f)), m))
                }
                if (p < 1f) for (fr in listOf(p / 2, 1 - p / 2)) {
                    val a = fr * TWO_PI
                    val qx = CX - RR * sin(a); val qy = CY + RR * cos(a)
                    glow(qx, qy, 26f, h1, .8f)
                    circle(qx, qy, 6f, white)
                }
                val meet = seg(r, 2.2f, 2.6f)
                if (meet > 0f && meet < 1f) glow(CX, CY - RR, 40 + 60 * meet, h2, .8f * (1 - meet))
            }
        } else if (r >= 1.25f) {
            val v = r - 1.25f
            if (v < .35f) circle(CX, CY, 20 + 120 * ez(v / .35f), h2, .5f * (1 - v / .35f))
            val sw = v / .7f
            if (sw < 1f) ringStroke(CX, CY, 220 * (1 - (1 - sw) * (1 - sw)), h2, 3f * (1 - sw) + .5f, .55f * (1 - sw))
            for (i in 0 until 30) {
                val u2 = cl((v - rnd(i + 3f) * .15f) / .9f)
                val q = slot(i, RR * backOut(u2) * (1 + .04f * m))
                if (u2 > 0f && u2 < 1f) {
                    val q0 = slot(i, RR * backOut(max(0f, u2 - .12f)))
                    line(q0.x, q0.y, q.x, q.y, h1, 2f, .5f * (1 - u2))
                }
                day(q, max(1 - seg(v, .9f, 1.5f), m))
            }
            for (i in 0 until 26) {
                val a = rnd(i * 2.3f + 1) * TWO_PI
                val sp = 40 + 150 * rnd(i * 5.1f + 2)
                val life = .6f + .7f * rnd(i + 9f)
                if (v < life) circle(CX + cos(a) * sp * v, CY + sin(a) * sp * v + 120 * v * v, 1.2f + 1.6f * rnd(i + 4f), h2, 1 - v / life)
            }
        }
        if (m > .03f) ringStroke(CX, CY, RR * (1 + .04f * m), h1, 6f, .3f * m)
    }
    if (rg > 0f) group(rg) {
        ring(d.ring.replaceRange(d.todaySlot, d.todaySlot + 1, "L"), 195f, 419f, 130f, 54f)
        text(195f, 449f, 100f, "${d.after}", h2, 800, Anchor.MIDDLE)
        text(195f, 479f, 15f, "beats logged", tx, 600, Anchor.MIDDLE)
    }
    val msg = when {
        f.logged && r >= 3.1f -> "Welcome back. Your ${d.before} beats were waiting"
        f.logged -> "The fire is lit again"
        f.nudge < 1.6f -> "Swipe up, gently"
        nb > 0 -> "Again, gently…"
        else -> "Swipe up to breathe on it"
    }
    text(195f, 700f, 15f, msg, if (f.logged) h1 else t2, 600, Anchor.MIDDLE)
    if (!f.logged && f.swipeFrom.isNaN() && nb == 0) {
        val u = (c % 1.6f) / 1.6f
        group(.5f * sin(u * PI.toFloat())) { touch(EX, lerp(760f, 680f, ez(u)), 16f) }
    }
}

/** Scene dispatch. */
fun Sketch.ritualScene(ritual: app.heartbeat.core.Ritual, d: SceneData, f: RitualFrame) = when (ritual) {
    app.heartbeat.core.Ritual.PLUCK -> pluck(d, f)
    app.heartbeat.core.Ritual.LISTEN -> listen(d, f)
    app.heartbeat.core.Ritual.SHOCK -> shock(d, f)
    app.heartbeat.core.Ritual.DROP -> drop(d, f)
    app.heartbeat.core.Ritual.STITCH -> stitch(d, f)
    app.heartbeat.core.Ritual.BREATHE -> breathe(d, f)
    app.heartbeat.core.Ritual.LANTERN -> lantern(d, f)
    app.heartbeat.core.Ritual.PACEMAKER -> pacemaker(d, f)
    app.heartbeat.core.Ritual.EMBER -> ember(d, f)
}

