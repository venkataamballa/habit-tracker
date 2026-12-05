package app.heartbeat.habit.ui.ritual

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/*
 * A small drawing kit that mirrors the screen tree's mockup helpers (T, R, glow, ring, hline, heartAt...), so the
 * agreed animations port line by line. Everything is in the tree's 390 x 820 design frame; [Sketch.frame] maps it
 * onto the canvas. Colours are palette tokens only.
 */

const val FRAME_W = 390f
const val FRAME_H = 820f

// ---------------- maths, as in the tree ----------------
fun cl(x: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, x))
fun seg(t: Float, a: Float, b: Float) = cl((t - a) / (b - a))
fun ez(x: Float) = x * x * (3 - 2 * x)
fun lerp(a: Float, b: Float, u: Float) = a + (b - a) * u
fun bump(t: Float, c: Float, w: Float) = exp(-(((t - c) / w) * ((t - c) / w)))
fun rnd(i: Float): Float {
    val x = sin(i * 127.1 + 311.7) * 43758.5453
    return (x - floor(x)).toFloat()
}

/** Keyframes: piecewise linear through (ts[i], vs[i]). */
fun kf(u: Float, ts: FloatArray, vs: FloatArray): Float {
    if (u <= ts[0]) return vs[0]
    for (i in 1 until ts.size) if (u <= ts[i]) {
        val f = (u - ts[i - 1]) / (ts[i] - ts[i - 1])
        return lerp(vs[i - 1], vs[i], f)
    }
    return vs.last()
}

private val ECG_K = floatArrayOf(0f, .28f, .34f, .40f, .45f, .5f, .56f, .61f, .72f, .83f, 1f)
private val ECG_V = floatArrayOf(0f, 0f, .14f, 0f, -.14f, 1f, -.28f, 0f, .22f, 0f, 0f)

/** One heartbeat (P, QRS, T) over t in 0..1, peak 1 at t = 0.5. */
fun ecg(t: Float): Float = kf(t, ECG_K, ECG_V)

const val N_SLOTS = 30
private const val TAU = (2 * PI).toFloat()

/** Slots run clockwise from 6 o'clock, as on Orbit. */
fun ang(i: Float, t: Float = 0f, n: Int = N_SLOTS) = (i + t) * TAU / n
fun pt(cx: Float, cy: Float, r: Float, a: Float) = Offset(cx - r * sin(a), cy + r * cos(a))

/** The tree's heart glyph (24 x 24 box). */
const val HEART_D = "M12 21s-7.2-4.4-9.6-8.9C.6 8.6 2.6 4.2 6.6 4.2c2.2 0 3.6 1.2 5.4 3.1 1.8-1.9 3.2-3.1 5.4-3.1 4 0 6 4.4 4.2 7.9C19.2 16.6 12 21 12 21z"

private val pathCache = HashMap<String, Path>()

/** An SVG path string as a Compose path (cached). */
fun svg(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

/** This path scaled (then rotated) about the origin and moved to (tx, ty). */
fun Path.placed(tx: Float, ty: Float, sx: Float, sy: Float = sx, rotDeg: Float = 0f): Path {
    val m = android.graphics.Matrix()
    m.postScale(sx, sy)
    if (rotDeg != 0f) m.postRotate(rotDeg)
    m.postTranslate(tx, ty)
    val out = android.graphics.Path(this.asAndroidPath())
    out.transform(m)
    return out.asComposePath()
}

fun poly(n: Int, f: (Int) -> Offset): Path = Path().apply {
    for (k in 0..n) {
        val o = f(k)
        if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
    }
}

enum class Anchor { START, MIDDLE, END }

/** Heart badge states from the tree (HS). */
enum class Badge { STRONG, STEADY, FAINT, QUIET, RECOVERING }

class Sketch(
    val ds: DrawScope,
    val c: HeartbeatPalette,
    private val tm: TextMeasurer,
) {
    /** Group opacity: multiplied into every draw (close to SVG group opacity for these sketches). */
    var alpha = 1f

    val bg get() = c.background
    val sf get() = c.surface
    val ln get() = c.line
    val ls get() = c.lineStrong
    val tx get() = c.text
    val ink get() = c.text
    val t2 get() = c.textSecondary
    val ac get() = c.accent
    val h1 get() = c.highlight
    val h2 get() = c.highlight2
    val dim get() = c.dim
    val dim2 get() = c.dim2
    val on get() = c.onAccent
    val sk get() = c.skipped
    val gold get() = c.gold

    /** White in the dark palettes; the text colour on paper (glows never flare white in light mode). */
    val white get() = if (c.isLight) c.text else Color.White
    val black get() = if (c.isLight) c.lineStrong else Color.Black

    // ---------------- primitives ----------------
    fun stroke(
        p: Path, col: Color, w: Float, op: Float = 1f,
        cap: StrokeCap = StrokeCap.Round, join: StrokeJoin = StrokeJoin.Round, dash: FloatArray? = null, phase: Float = 0f,
    ) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawPath(p, col, alpha = a, style = Stroke(w, cap = cap, join = join, pathEffect = dash?.let { PathEffect.dashPathEffect(it, phase) }))
    }

    fun fill(p: Path, col: Color, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawPath(p, col, alpha = a, style = Fill)
    }

    fun fill(p: Path, brush: Brush, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawPath(p, brush, alpha = a, style = Fill)
    }

    fun line(x0: Float, y0: Float, x1: Float, y1: Float, col: Color, w: Float, op: Float = 1f, cap: StrokeCap = StrokeCap.Round, dash: FloatArray? = null) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawLine(col, Offset(x0, y0), Offset(x1, y1), w, cap, dash?.let { PathEffect.dashPathEffect(it) }, a)
    }

    fun circle(x: Float, y: Float, r: Float, col: Color, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f || r <= 0f) return
        ds.drawCircle(col, r, Offset(x, y), a)
    }

    fun circle(x: Float, y: Float, r: Float, brush: Brush, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f || r <= 0f) return
        ds.drawCircle(brush, r, Offset(x, y), a)
    }

    fun ringStroke(x: Float, y: Float, r: Float, col: Color, w: Float, op: Float = 1f, dash: FloatArray? = null) {
        val a = cl(op * alpha)
        if (a <= 0.003f || r <= 0f) return
        ds.drawCircle(col, r, Offset(x, y), a, Stroke(w, pathEffect = dash?.let { PathEffect.dashPathEffect(it) }))
    }

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, col: Color, op: Float = 1f, strokeW: Float = 0f) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawOval(col, Offset(cx - rx, cy - ry), androidx.compose.ui.geometry.Size(rx * 2, ry * 2), a, if (strokeW > 0f) Stroke(strokeW) else Fill)
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float, col: Color, op: Float = 1f, strokeCol: Color? = null, strokeW: Float = 0f) {
        val a = cl(op * alpha)
        if (a > 0.003f) ds.drawRoundRect(col, Offset(x, y), androidx.compose.ui.geometry.Size(w, h), CornerRadius(r, r), Fill, a)
        if (strokeCol != null && strokeW > 0f) {
            ds.drawRoundRect(strokeCol, Offset(x, y), androidx.compose.ui.geometry.Size(w, h), CornerRadius(r, r), Stroke(strokeW), cl(alpha))
        }
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, brush: Brush, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f) return
        ds.drawRect(brush, Offset(x, y), androidx.compose.ui.geometry.Size(w, h), a)
    }

    /** SVG text: (x, y) is the baseline point. */
    fun text(x: Float, y: Float, size: Float, s: String, col: Color = tx, weight: Int = 400, anchor: Anchor = Anchor.START, op: Float = 1f) {
        val a = cl(op * alpha)
        if (a <= 0.003f || s.isEmpty()) return
        val fs = with(ds) { size.toSp() }
        val layout = tm.measure(s, TextStyle(fontSize = fs, fontWeight = FontWeight(weight), color = col), softWrap = false)
        val dx = when (anchor) {
            Anchor.START -> 0f
            Anchor.MIDDLE -> layout.size.width / 2f
            Anchor.END -> layout.size.width.toFloat()
        }
        ds.drawText(layout, color = col, topLeft = Offset(x - dx, y - layout.firstBaseline), alpha = a)
    }

    /** The tree's glow(): two soft discs. */
    fun glow(x: Float, y: Float, r: Float, col: Color, op: Float = .35f) {
        circle(x, y, r, col, op * .4f)
        circle(x, y, r * .6f, col, op * .6f)
    }

    /** Soft radial halo (the tree's radial gradients). */
    fun halo(x: Float, y: Float, r: Float, inner: Color, outer: Color, op: Float = 1f, innerA: Float = .55f, midA: Float = .18f) {
        if (r <= 0f) return
        val b = Brush.radialGradient(
            0f to inner.copy(alpha = innerA), .6f to outer.copy(alpha = midA), 1f to outer.copy(alpha = 0f),
            center = Offset(x, y), radius = r,
        )
        circle(x, y, r, b, op)
    }

    // ---------------- transforms ----------------
    inline fun translate(x: Float, y: Float, block: () -> Unit) = ds.withTransform({ translate(x, y) }) { block() }
    inline fun scaled(s: Float, px: Float, py: Float, block: () -> Unit) = ds.withTransform({ scale(s, s, Offset(px, py)) }) { block() }
    inline fun scaledXY(sx: Float, sy: Float, px: Float, py: Float, block: () -> Unit) = ds.withTransform({ scale(sx, sy, Offset(px, py)) }) { block() }
    inline fun rotated(deg: Float, px: Float, py: Float, block: () -> Unit) = ds.withTransform({ rotate(deg, Offset(px, py)) }) { block() }

    /** skewY(deg) about (px, py). */
    inline fun skewedY(deg: Float, px: Float, py: Float, block: () -> Unit) {
        val canvas = ds.drawContext.canvas
        canvas.save()
        canvas.translate(px, py)
        canvas.skew(0f, tan(deg * PI.toFloat() / 180f))
        canvas.translate(-px, -py)
        block()
        canvas.restore()
    }

    inline fun clipped(p: Path, block: () -> Unit) = ds.clipPath(p) { block() }

    inline fun group(op: Float, block: () -> Unit) {
        val save = alpha
        alpha *= op
        if (alpha > 0.003f) block()
        alpha = save
    }

    // ---------------- the heartbeat line and ring ----------------
    fun slotPath(cx: Float, cy: Float, r: Float, amp: Float, i: Int, beat: Boolean, from: Float = 0f, to: Float = 1f, n: Int = N_SLOTS): Path {
        val steps = if (beat) 40 else 8
        return poly(steps) { k ->
            val t = from + (to - from) * k / steps
            pt(cx, cy, r + (if (beat) amp * ecg(t) else 0f), ang(i.toFloat(), t, n))
        }
    }

    /**
     * The ring of a pattern string, as the tree's ring(): G beat, F beat with a CPR dot, R skipped, L today
     * logged (glowing), T today waiting, H today waiting with warmth, U upcoming, P paused, space nothing.
     */
    fun ring(pattern: String, cx: Float, cy: Float, r: Float, amp: Float, track: Boolean = false, todayCol: Color? = null) {
        val s = r / 130f
        val n = max(N_SLOTS, pattern.length)
        if (track) ringStroke(cx, cy, r, ln, 1.4f * s)
        var run = 0
        pattern.forEachIndexed { i, ch ->
            run = if (ch in "GFL") run + 1 else 0
            val h = min(1f, .3f + .1f * run)
            val a2 = amp * h
            fun p(col: Color, w: Float, op: Float = 1f, f: Float = 0f, t: Float = 1f, dash: FloatArray? = null) =
                stroke(slotPath(cx, cy, r, a2, i, ch in "GFL", f, t, n), col, w * s, op, dash = dash)
            val mid = pt(cx, cy, r, ang(i.toFloat(), .5f, n))
            when (ch) {
                'G' -> p(ac, 3.4f)
                'F' -> {
                    p(ac, 3.4f); val d = pt(cx, cy, r - 11 * s, ang(i.toFloat(), .5f, n)); circle(d.x, d.y, 3.4f * s, h1)
                }
                'R' -> p(sk, 4f, f = .27f, t = .73f)
                'L' -> { p(h1, 11f, .28f); p(todayCol ?: h2, 3.8f) }
                'T', 'H' -> {
                    if (ch == 'H') { circle(mid.x, mid.y, 22 * s, ac, .10f); circle(mid.x, mid.y, 13 * s, ac, .16f) }
                    p(ls, 2.2f, dash = floatArrayOf(4 * s, 5 * s)); circle(mid.x, mid.y, 5.5f * s, h1)
                }
                'U' -> { p(ln, 2.2f); circle(mid.x, mid.y, 2.4f * s, ls) }
                'P' -> p(dim2, 2.2f, .6f, .2f, .8f)
            }
        }
    }

    fun slotEcho(i: Int, amp: Float, col: Color, w: Float, op: Float, cx: Float = 195f, cy: Float = 419f, r: Float = 130f) =
        stroke(slotPath(cx, cy, r, amp, i, true), col, w, op)

    /** A horizontal beat over [x, x + w]. */
    fun beatPath(x: Float, y: Float, w: Float, a: Float, upTo: Float = 1f): Path {
        val n = kotlin.math.ceil(24 * upTo).toInt().coerceAtLeast(1)
        return poly(n) { j -> val t = min(upTo, j / 24f); Offset(x + t * w, y - ecg(t) * a) }
    }

    fun todayBeat(x: Float, y: Float, w: Float, a: Float, col: Color, sw: Float = 3f, op: Float = 1f) = stroke(beatPath(x, y, w, a), col, sw, op)

    /** Past beats only (no baseline), heights grow with the run like the tree's beatsOnly(). */
    fun beatsOnly(pat: String, x0: Float, y: Float, w: Float, amp: Float, col: Color, sw: Float, op: Float) {
        var run = 0
        pat.forEachIndexed { k, ch ->
            if (ch == 'G') {
                run++
                stroke(beatPath(x0 + k * w, y, w, amp * min(1f, .35f + .093f * run)), col, sw, op)
            } else run = 0
        }
    }

    /** Ice-blue dashes for skipped days on a straight line. */
    fun skippedMarks(pat: String, x0: Float, y: Float, w: Float, col: Color = sk) {
        pat.forEachIndexed { k, ch -> if (ch == 'R') { val x = x0 + k * w; line(x + w * .14f, y, x + w * .86f, y, col, 2.8f) } }
    }

    // ---------------- hearts ----------------
    /** The heart centred at (cx, cy), [s] times its 24-unit glyph. Stroke width does not scale. */
    fun heartPath(cx: Float, cy: Float, s: Float): Path = svg(HEART_D).placed(cx - 12 * s, cy - 12.6f * s, s)

    fun heartAt(cx: Float, cy: Float, s: Float, fillCol: Color? = null, fillOp: Float = 1f, strokeCol: Color? = null, strokeW: Float = 2f, op: Float = 1f, drawn: Float = 1f) {
        val p = heartPath(cx, cy, s)
        group(op) {
            if (fillCol != null) fill(p, fillCol, fillOp)
            if (strokeCol != null) {
                if (drawn >= 1f) stroke(p, strokeCol, strokeW) else if (drawn > 0f) stroke(partOf(p, 0f, drawn), strokeCol, strokeW)
            }
        }
    }

    /** The [from]..[to] fraction of a path's length. */
    fun partOf(p: Path, from: Float, to: Float): Path {
        val m = PathMeasure()
        m.setPath(p, false)
        val len = m.length
        val out = Path()
        if (to > from) m.getSegment(len * cl(from), len * cl(to), out, true)
        return out
    }

    // ---------------- shared chrome ----------------
    /** Habit name and "Day N of L": the ritual host draws them in its top bar, so the scene leaves room. */
    @Suppress("UNUSED_PARAMETER")
    fun hdr(name: String, dayLine: String) = Unit

    fun badge(st: Badge, label: String? = null, x: Float = 24f, y: Float = 118f, w: Float = 150f, beat: Float = 0f) {
        val (t, col) = when (st) {
            Badge.STRONG -> "Heart strong" to ac
            Badge.STEADY -> "Heart steady" to ac
            Badge.FAINT -> "Heart faint" to dim
            Badge.QUIET -> "Heart quiet" to ls
            Badge.RECOVERING -> "Recovering" to h1
        }
        rect(x, y, w, 30f, 15f, sf)
        val solid = st == Badge.STRONG || st == Badge.RECOVERING
        val k = .75f * (1f + .12f * beat)
        val hp = svg(HEART_D).placed(x + 10 + 9 * .75f - 9 * k, y + 6 + 9 * .75f - 9 * k, k)
        group(if (st == Badge.FAINT) .7f else 1f) {
            if (solid) fill(hp, col)
            stroke(hp, col, 1.6f)
        }
        text(x + 36, y + 20, 13f, label ?: t, if (st == Badge.QUIET) t2 else col, 600)
    }

    fun holdArc(x: Float, y: Float, r: Float, f: Float, col: Color = h1) {
        ringStroke(x, y, r, ln, 3f)
        if (f <= 0f) return
        val a = cl(alpha)
        ds.drawArc(col, -90f, 360f * cl(f), false, Offset(x - r, y - r), androidx.compose.ui.geometry.Size(2 * r, 2 * r), a, Stroke(3f, cap = StrokeCap.Round))
    }

    fun hapt(x: Float, y: Float, r: Float, op: Float = .5f) {
        ringStroke(x, y, r, h1, 1.6f, op)
        ringStroke(x, y, r * 1.5f, h1, 1f, op * .5f)
    }

    /** The touch mark the mockups show under a thumb. */
    fun touch(x: Float, y: Float, r: Float = 22f, op: Float = 1f) {
        circle(x, y, r, white, .12f * op)
        ringStroke(x, y, r, white, 2f, .55f * op)
    }

    fun pill(x: Float, y: Float, w: Float, h: Float, col: Color, label: String, tc: Color, strokeCol: Color? = null, fs: Float = 16f) {
        rect(x, y, w, h, h / 2, col, strokeCol = strokeCol, strokeW = if (strokeCol != null) 2f else 0f)
        text(x + w / 2, y + h / 2 + 6, fs, label, tc, 600, Anchor.MIDDLE)
    }

    /**
     * The count rolling from [from] to [to]: the old number slides up and out of a mask while the new one
     * comes up from below, then a small kick. [u] 0..1 is the roll, [kick] the scale (1 = none).
     */
    fun countRoll(x: Float, y: Float, size: Float, from: String, to: String, u: Float, kick: Float = 1f, anchor: Anchor = Anchor.START, newCol: Color = h2, op: Float = 1f) {
        val h = size * 0.95f
        val clip = Path().apply { addRect(Rect(0f, y - size * .82f, FRAME_W, y + size * .16f)) }
        group(op) {
            clipped(clip) {
                val px = if (anchor == Anchor.MIDDLE) x else x
                scaled(kick, px, y - size * .3f) {
                    if (u <= 0f) text(x, y, size, from, tx, 800, anchor)
                    else {
                        text(x, y - u * h, size, from, tx, 800, anchor)
                        text(x, y + (1 - u) * h, size, to, if (u < 1f) newCol else newCol, 800, anchor)
                    }
                }
            }
        }
    }

    /** The tree's countBlock: number, "beats logged", and a status line. */
    fun countBlock(x: Float, y: Float, from: String, to: String, u: Float, kick: Float, status: String, statusCol: Color?, size: Float = 96f, anchor: Anchor = Anchor.START) {
        countRoll(x, y, size, from, to, u, kick, anchor)
        text(x, y + 28, 15f, "beats logged", tx, 600, anchor)
        text(x, y + 50, 13f, status, statusCol ?: t2, 400, anchor)
    }

    fun mix(a: Color, b: Color, u: Float) = lerpColor(a, b, cl(u))
}

/** Runs [block] with the 390 x 820 frame fitted to the canvas: width-fitted, top-aligned from frame y [top]. */
inline fun DrawScope.frame(c: HeartbeatPalette, tm: TextMeasurer, top: Float = 60f, pin: FramePin? = null, block: Sketch.() -> Unit) {
    val visibleH = FRAME_H - top
    val k = pin?.k ?: min(size.width / FRAME_W, size.height / visibleH)
    val ox = pin?.let { it.cx - FRAME_RING_X * k } ?: ((size.width - FRAME_W * k) / 2f)
    val oy = pin?.let { it.cy - FRAME_RING_Y * k } ?: (-top * k)
    withTransform({
        translate(ox, oy)
        scale(k, k, Offset.Zero)
    }) {
        Sketch(this, c, tm).block()
    }
}

/** Frame point for a canvas point (for touch input). */
fun toFrame(x: Float, y: Float, w: Float, h: Float, top: Float = 60f, pin: FramePin? = null): Offset {
    if (pin != null) return Offset((x - pin.cx) / pin.k + FRAME_RING_X, (y - pin.cy) / pin.k + FRAME_RING_Y)
    val k = min(w / FRAME_W, h / (FRAME_H - top))
    val ox = (w - FRAME_W * k) / 2f
    return Offset((x - ox) / k, y / k + top)
}

/** The ring every revival sketch draws: frame centre and radius. */
const val FRAME_RING_X = 195f
const val FRAME_RING_Y = 419f
const val FRAME_RING_R = 130f

/**
 * Pins the frame so its ring sits on a given circle of the canvas (the home ring's own place), so the ring
 * never moves between home and a revival (decided 2026-12-05).
 */
class FramePin(val cx: Float, val cy: Float, radius: Float) {
    val k: Float = radius / FRAME_RING_R
}

