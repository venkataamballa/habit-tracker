package app.heartbeat.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A point in pixels (screen coordinates, y down). */
data class Pt(val x: Float, val y: Float)

/** A range of fractions (0..1) along a [Polyline]'s length. */
data class FracRange(val start: Float, val end: Float)

/**
 * An open polyline in pixels, stored as x0, y0, x1, y1, ...
 * Knows its length so a fraction of it can be cut out (the port of SVG `pathLength="1"` + dash tricks).
 */
class Polyline(val points: FloatArray) {
    init {
        require(points.size % 2 == 0) { "points must be x,y pairs" }
    }

    /** Number of points. */
    val count: Int get() = points.size / 2

    /** Cumulative length at each point. */
    private val cumulative: FloatArray = FloatArray(count).also { c ->
        for (i in 1 until count) {
            c[i] = c[i - 1] + hypot(points[2 * i] - points[2 * i - 2], points[2 * i + 1] - points[2 * i - 1])
        }
    }

    val length: Float get() = if (count == 0) 0f else cumulative[count - 1]

    val isEmpty: Boolean get() = count < 2

    fun x(i: Int): Float = points[2 * i]
    fun y(i: Int): Float = points[2 * i + 1]

    /** Fraction (0..1) of the total length at point [i]. */
    fun fractionAt(i: Int): Float = if (length <= 0f) 0f else cumulative[i] / length

    /** The point at [fraction] (clamped to 0..1) of the length. */
    fun pointAt(fraction: Float): Pt {
        if (count == 0) return Pt(0f, 0f)
        if (count == 1 || length <= 0f) return Pt(x(0), y(0))
        val d = fraction.coerceIn(0f, 1f) * length
        val i = indexAt(d)
        return lerpPoint(i, d)
    }

    /**
     * The part of the line between [from] and [to] (fractions of the length, clamped to 0..1),
     * as x,y pairs. Empty when the clamped range is empty.
     */
    fun segment(from: Float, to: Float): FloatArray {
        val buf = FloatArray(points.size + 4)
        val n = segmentInto(from, to, buf)
        return if (n == buf.size) buf else buf.copyOf(n)
    }

    /**
     * Like [segment] but writes into [out] (which must hold at least `points.size + 4` floats) and
     * returns how many floats were written (0 when the range is empty). Allocates nothing, for per-frame use.
     */
    fun segmentInto(from: Float, to: Float, out: FloatArray): Int {
        if (count < 2 || length <= 0f) return 0
        val a = from.coerceIn(0f, 1f) * length
        val b = to.coerceIn(0f, 1f) * length
        if (b <= a) return 0
        require(out.size >= points.size + 4) { "buffer too small" }
        val ia = indexAt(a)
        val ib = indexAt(b)
        var n = 0
        val ax = lerpX(ia, a)
        val ay = lerpY(ia, a)
        out[n++] = ax; out[n++] = ay
        for (i in ia + 1..ib) {
            // Skip a point identical to the cut start (cut exactly on a vertex).
            if (cumulative[i] <= a) continue
            out[n++] = x(i); out[n++] = y(i)
        }
        val bx = lerpX(ib, b)
        val by = lerpY(ib, b)
        if (cumulative[ib] < b) {
            out[n++] = bx; out[n++] = by
        }
        if (n < 4) {
            // Degenerate but non-empty range: a zero-length 2-point line so round caps still draw.
            out[0] = ax; out[1] = ay; out[2] = bx; out[3] = by
            n = 4
        }
        return n
    }

    /** Index i such that cumulative[i] <= d < cumulative[i + 1] (clamped to a valid segment start). */
    private fun indexAt(d: Float): Int {
        var lo = 0
        var hi = count - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= d) lo = mid else hi = mid
        }
        return lo
    }

    private fun lerpPoint(i: Int, d: Float): Pt = Pt(lerpX(i, d), lerpY(i, d))

    private fun lerpT(i: Int, d: Float): Float {
        val seg = cumulative[i + 1] - cumulative[i]
        return if (seg <= 0f) 0f else ((d - cumulative[i]) / seg).coerceIn(0f, 1f)
    }

    private fun lerpX(i: Int, d: Float): Float =
        if (i >= count - 1) x(count - 1) else x(i) + (x(i + 1) - x(i)) * lerpT(i, d)

    private fun lerpY(i: Int, d: Float): Float =
        if (i >= count - 1) y(count - 1) else y(i) + (y(i + 1) - y(i)) * lerpT(i, d)

    companion object {
        val EMPTY = Polyline(FloatArray(0))

        /** Joins lines end to end (a shared end/start point is kept once). */
        fun concat(vararg lines: Polyline): Polyline {
            val out = ArrayList<Float>()
            for (l in lines) {
                for (i in 0 until l.count) {
                    val n = out.size
                    if (i == 0 && n >= 2 && out[n - 2] == l.x(0) && out[n - 1] == l.y(0)) continue
                    out += l.x(i); out += l.y(i)
                }
            }
            return Polyline(out.toFloatArray())
        }
    }
}

/** A done day on the history line (every day of the ring except today). */
data class BeatShape(
    /** Slot index in the ring (0 = oldest, at 6 o'clock). */
    val slot: Int,
    val day: Day,
    /** This beat alone, in place (beat or echo shape, by [Day.tier]). */
    val line: Polyline,
    /** Tip of the main spike. */
    val peak: Pt,
    /** Where this beat starts and ends along [OrbitGeometry.history], as fractions of its length. */
    val startFraction: Float,
    val endFraction: Float,
)

/** A skipped past day: the short flat arc that is drawn, plus its slot. */
data class SkippedArc(val slot: Int, val day: Day, val line: Polyline, val mid: Pt)

/** A small mark at a position (milestone marker, fixed-later dot). */
data class RingMark(val slot: Int, val day: Day, val at: Pt, val value: Int = 0)

/**
 * Today's slot (the last day of the ring). Both the pending look and the beat are always available,
 * so the check-in can animate the beat in before the new state arrives.
 */
data class TodayShape(
    val slot: Int,
    /** True when today is already a beat in the ring data. */
    val logged: Boolean,
    /** Streak position today's beat has (or will have once logged). */
    val streakPosition: Int,
    val height: Float,
    val tier: Tier,
    /** Dotted gap shown while pending: flat arc over 0.1..0.9 of the slot. */
    val pendingSlot: Polyline,
    /** Blinking dot position while pending (middle of the slot, on the ring). */
    val pendingDot: Pt,
    /** Today's beat in place. Starts exactly where [OrbitGeometry.history] ends. */
    val beat: Polyline,
    /** Today's beat drawn centred on 6 o'clock; rotate by [rotationDegrees] about the ring centre to place it. */
    val localBeat: Polyline,
    /** Clockwise screen rotation (degrees) that moves [localBeat] into place. */
    val rotationDegrees: Float,
    /** Pivot for the landing stretch (scaleY) of [localBeat]: base of the slot at 6 o'clock. */
    val landingPivot: Pt,
    /** Base of the slot in place (warm glow centre). */
    val base: Pt,
    /** Tip of the main spike in place (lub-dub pulse). */
    val peak: Pt,
)

/**
 * The resting pulse: a small blip drawn centred on 6 o'clock ([localBlip]); rotate it (clockwise, about
 * the ring centre) by an angle going from [fromDegrees] (the last slot) DOWN to [toDegrees] (today's slot),
 * so it travels counter-clockwise over the upcoming days and arrives where today's beat will land.
 */
data class RestingPulse(
    val localBlip: Polyline,
    /** Height of the blip in px. */
    val height: Float,
    val fromDegrees: Float,
    val toDegrees: Float,
)

/**
 * Pure geometry of the Orbit ring. Port of `docs/orbit-prototype.html`.
 *
 * Slots run CLOCKWISE (on screen, y down) from 6 o'clock, one per day, [slots] (= [Heartbeat.RING_DAYS])
 * in a full circle; day 1 is a short arc, day 30 closes the ring. The last day of [ring] is today.
 * Spikes point OUT of the ring.
 *
 * @param ring the most recent days, oldest first (at most [slots] are used, the newest ones).
 * @param radius ring radius in px; [amplitude] the full spike height in px.
 * @param beatScale how pronounced the spikes are (Settings), clamped to [MIN_BEAT_SCALE]..1. Spikes are
 *   [amplitude] x [beatScale] x [visualHeight] of [Day.height], never below [MIN_SPIKE] x [amplitude].
 *   Below ~0.75 the small P/T wiggles fade out (to nothing at 0.25), so a low setting reads as clean,
 *   deliberate spikes instead of noise. Hit-testing and marker gaps keep using the full [amplitude].
 * @param maxArcStep longest flat-arc step in radians (arcs are sampled as short lines).
 */
class OrbitGeometry(
    ring: List<Day>,
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val amplitude: Float,
    beatScale: Float = 1f,
    val slots: Int = Heartbeat.RING_DAYS,
    private val maxArcStep: Double = PI / 90.0,
) {
    val days: List<Day> = ring.takeLast(slots)

    /** [beatScale] as used (clamped; NaN means 1). */
    val beatScale: Float = if (beatScale.isNaN()) 1f else beatScale.coerceIn(MIN_BEAT_SCALE, 1f)

    /** Height of a full-height spike after [beatScale]. */
    val spikeAmplitude: Float = amplitude * this.beatScale

    /** Scale of the small wiggles around a spike (|v| < 0.5): 1 at beatScale >= 0.75, 0 at 0.25. */
    private val wiggle: Float = ((this.beatScale - MIN_BEAT_SCALE) / 0.5f).coerceIn(0f, 1f)

    /**
     * On rings with fewer than [NARROW_BELOW] slots a beat keeps its normal width, centred in its slot
     * (otherwise one beat of a 7-day ring would span a seventh of the circle).
     */
    // Declared before init so it is set when the lines are built.
    private val beatWidth: Double = if (slots < NARROW_BELOW) slots.toDouble() / NARROW_BELOW else 1.0

    /** Spike height in px for a beat of relative [height] (0 for no beat); see [visualHeight]. */
    fun spikeFor(height: Float): Float =
        if (height <= 0f) 0f else max(spikeAmplitude * visualHeight(height), amplitude * MIN_SPIKE)

    /** Angle of one slot in radians. */
    val slotAngle: Double = 2.0 * PI / slots

    /** Bottom of the ring (6 o'clock), where the stem meets it. */
    val stemTop: Pt = point(0.0, radius)

    /** One continuous line through every day before today: beats plus flat arcs (skipped days are flat). */
    val history: Polyline

    /** The parts of [history] that are drawn (skipped days are erased to leave a gap for their short arc). */
    val historyVisible: List<FracRange>

    /** Every done day before today, with its own line. */
    val beats: List<BeatShape>

    /**
     * Days saved with a CPR ([DayKind.REVIVED]): a small beat (part of [history], so the line is continuous)
     * that is drawn in the CPR colour. Not done days, so not in [beats].
     */
    val revived: List<BeatShape>

    /** Where the tiny "+" shock mark of each revived day goes: just beyond its peak. */
    val shockMarks: List<RingMark>

    /**
     * When today is waiting and yesterday was skipped (the heart has flatlined): a flat line on the ring from
     * the start of yesterday's skipped arc into today's slot (up to where today's dotted gap starts).
     * Null otherwise.
     */
    val flatlineLead: Polyline?

    /** Done days in the ECHO tier (100+), drawn with the echo shape. Subset of [beats]. */
    val echoBeats: List<BeatShape>

    val skipped: List<SkippedArc>

    /** Paused days: a short, quiet arc (not ice blue: a pause is not a miss). */
    val paused: List<SkippedArc>

    /** Null only when the ring is empty. */
    val today: TodayShape?

    /** [history] plus today's beat: the whole ring as one line (flash, patrol light). */
    val full: Polyline

    /** Small markers just outside the peak of the 7th / 30th / every 100th beat (today's included). */
    val milestones: List<RingMark>

    /** Small dots just inside the ring under beats that were fixed later. */
    val fixedDots: List<RingMark>

    /**
     * The days still to come on a ring that has not closed yet (fewer than [slots] days): one flat arc
     * from the end of today's slot round to 6 o'clock. Empty on a full ring. Drawn faintly, never like a
     * skipped day, so the ring is visible from day 1.
     */
    val upcoming: Polyline

    /** Centre of each upcoming slot (faint dots on [upcoming]). */
    val upcomingDots: List<Pt>

    /** The "resting pulse" that travels to today's slot while it waits; null when today is logged or the ring is full. */
    val resting: RestingPulse?

    init {
        val n = days.size
        val histCount = max(0, n - 1)

        // ---- history line ----
        val pts = ArrayList<Float>()
        val start = point(0.0, radius)
        if (histCount > 0) {
            pts += start.x; pts += start.y
        }
        val beatIdx = ArrayList<IntArray>() // slot, startIndex, endIndex
        val revivedIdx = ArrayList<IntArray>() // slot, startIndex, endIndex
        val gapIdx = ArrayList<IntArray>() // startIndex, endIndex of hidden parts
        for (k in 0 until histCount) {
            val day = days[k]
            val startIndex = pts.size / 2 - 1
            if (day.kind == DayKind.BEAT) {
                appendBeat(pts, k.toDouble(), spikeFor(day.height), keypoints(day.tier))
                beatIdx += intArrayOf(k, startIndex, pts.size / 2 - 1)
            } else if (day.kind == DayKind.REVIVED) {
                // A small beat; the history line runs straight through it (not erased).
                appendBeat(pts, k.toDouble(), spikeFor(revivedHeight(day)), BEAT_K)
                revivedIdx += intArrayOf(k, startIndex, pts.size / 2 - 1)
            } else {
                // Flat through the whole slot; the middle part is hidden (prototype "erase": 0.02..0.98).
                appendArc(pts, k.toDouble(), 0.0, ERASE_FROM)
                val g0 = pts.size / 2 - 1
                appendArc(pts, k.toDouble(), ERASE_FROM, ERASE_TO)
                val g1 = pts.size / 2 - 1
                appendArc(pts, k.toDouble(), ERASE_TO, 1.0)
                gapIdx += intArrayOf(g0, g1)
            }
        }
        history = if (pts.size >= 4) Polyline(pts.toFloatArray()) else Polyline.EMPTY

        // ---- visible ranges ----
        historyVisible = if (history.isEmpty) {
            emptyList()
        } else {
            val out = ArrayList<FracRange>()
            var from = 0f
            for (g in gapIdx) {
                val a = history.fractionAt(g[0])
                val b = history.fractionAt(g[1])
                if (a > from) out += FracRange(from, a)
                from = b
            }
            if (from < 1f) out += FracRange(from, 1f)
            out
        }

        // ---- beats ----
        beats = beatIdx.map { (k, si, ei) ->
            val day = days[k]
            val line = Polyline(pts.subList(2 * si, 2 * ei + 2).toFloatArray())
            BeatShape(
                slot = k,
                day = day,
                line = line,
                peak = peakOf(k.toDouble(), spikeFor(day.height), keypoints(day.tier)),
                startFraction = history.fractionAt(si),
                endFraction = history.fractionAt(ei),
            )
        }
        echoBeats = beats.filter { it.day.tier == Tier.ECHO }

        // ---- revived days (CPR) ----
        revived = revivedIdx.map { (k, si, ei) ->
            val day = days[k]
            BeatShape(
                slot = k,
                day = day,
                line = Polyline(pts.subList(2 * si, 2 * ei + 2).toFloatArray()),
                peak = peakOf(k.toDouble(), spikeFor(revivedHeight(day)), BEAT_K),
                startFraction = history.fractionAt(si),
                endFraction = history.fractionAt(ei),
            )
        }
        shockMarks = revived.map { RingMark(it.slot, it.day, markerAt(it.slot, revivedHeight(it.day), null)) }

        // ---- skipped arcs ----
        skipped = (0 until histCount).filter { days[it].kind == DayKind.SKIPPED }.map { k ->
            val p = ArrayList<Float>()
            val s = point((k + MISS_FROM) * slotAngle, radius)
            p += s.x; p += s.y
            appendArc(p, k.toDouble(), MISS_FROM, MISS_TO)
            SkippedArc(k, days[k], Polyline(p.toFloatArray()), point((k + 0.5) * slotAngle, radius))
        }

        paused = (0 until histCount).filter { days[it].kind == DayKind.PAUSED }.map { k ->
            val p = ArrayList<Float>()
            val s = point((k + MISS_FROM) * slotAngle, radius)
            p += s.x; p += s.y
            appendArc(p, k.toDouble(), MISS_FROM, MISS_TO)
            SkippedArc(k, days[k], Polyline(p.toFloatArray()), point((k + 0.5) * slotAngle, radius))
        }

        // ---- today ----
        today = if (n == 0) null else buildToday(n - 1)

        full = if (today == null) history else Polyline.concat(history, today.beat)

        // ---- markers ----
        val marks = ArrayList<RingMark>()
        val dots = ArrayList<RingMark>()
        for (b in beats) {
            b.day.milestone?.let { marks += RingMark(b.slot, b.day, markerAt(b.slot, b.day.height, b.day.tier), it) }
            if (b.day.fixedLater) dots += RingMark(b.slot, b.day, point((b.slot + 0.5) * slotAngle, radius - amplitude * DOT_INSET))
        }
        if (today != null) {
            val td = days[today.slot]
            if (td.kind == DayKind.BEAT) {
                td.milestone?.let { marks += RingMark(today.slot, td, markerAt(today.slot, td.height, td.tier), it) }
                if (td.fixedLater) dots += RingMark(today.slot, td, point((today.slot + 0.5) * slotAngle, radius - amplitude * DOT_INSET))
            }
        }
        milestones = marks
        fixedDots = dots

        // ---- flatline lead-in ----
        flatlineLead = if (n >= 2 && today != null && !today.logged && days[n - 2].kind == DayKind.SKIPPED) {
            val fl = ArrayList<Float>()
            val fs = point((n - 2 + MISS_FROM) * slotAngle, radius)
            fl += fs.x; fl += fs.y
            appendArc(fl, 0.0, n - 2 + MISS_FROM, n - 1 + 0.1)
            Polyline(fl.toFloatArray())
        } else {
            null
        }

        // ---- upcoming days and the resting pulse ----
        if (n in 1 until slots) {
            val up = ArrayList<Float>()
            val us = point(n * slotAngle, radius)
            up += us.x; up += us.y
            appendArc(up, 0.0, n.toDouble(), slots.toDouble())
            upcoming = Polyline(up.toFloatArray())
            upcomingDots = (n until slots).map { point((it + 0.5) * slotAngle, radius) }
        } else {
            upcoming = Polyline.EMPTY
            upcomingDots = emptyList()
        }
        resting = if (today != null && !today.logged && n < slots) {
            val local = ArrayList<Float>()
            val ls = point(-0.5 * slotAngle, radius)
            local += ls.x; local += ls.y
            val a = amplitude * RESTING_HEIGHT * (0.5f + 0.5f * this.beatScale)
            appendBeat(local, -0.5, a, RESTING_K)
            RestingPulse(
                localBlip = Polyline(local.toFloatArray()),
                height = a,
                fromDegrees = Math.toDegrees((slots - 0.5) * slotAngle).toFloat(),
                toDegrees = today.rotationDegrees,
            )
        } else {
            null
        }
    }

    private fun buildToday(k: Int): TodayShape {
        val day = days[k]
        val logged = day.kind == DayKind.BEAT
        val pos = if (logged) {
            day.streakPosition
        } else {
            // Revived days bridge the streak without adding to it: look past them to the last beat or miss.
            var j = k - 1
            while (j >= 0 && days[j].kind == DayKind.REVIVED) j--
            val prev = days.getOrNull(j)
            (if (prev != null && prev.kind == DayKind.BEAT) prev.streakPosition else 0) + 1
        }
        val height = if (logged) day.height else Heartbeat.beatHeight(pos)
        val tier = (if (logged) day.tier else null) ?: Heartbeat.tier(pos) ?: Tier.BUILDING
        val kp = keypoints(tier)
        val a = spikeFor(height)

        val pending = ArrayList<Float>()
        val ps = point((k + 0.1) * slotAngle, radius)
        pending += ps.x; pending += ps.y
        appendArc(pending, k.toDouble(), 0.1, 0.9)

        val beat = ArrayList<Float>()
        val bs = point(k * slotAngle, radius)
        beat += bs.x; beat += bs.y
        appendBeat(beat, k.toDouble(), a, kp)

        val local = ArrayList<Float>()
        val ls = point(-0.5 * slotAngle, radius)
        local += ls.x; local += ls.y
        appendBeat(local, -0.5, a, kp)

        return TodayShape(
            slot = k,
            logged = logged,
            streakPosition = pos,
            height = height,
            tier = tier,
            pendingSlot = Polyline(pending.toFloatArray()),
            pendingDot = point((k + 0.5) * slotAngle, radius),
            beat = Polyline(beat.toFloatArray()),
            localBeat = Polyline(local.toFloatArray()),
            rotationDegrees = Math.toDegrees((k + 0.5) * slotAngle).toFloat(),
            landingPivot = Pt(cx, (cy + radius * cos(slotAngle / 2)).toFloat()),
            base = point((k + 0.5) * slotAngle, radius),
            peak = peakOf(k.toDouble(), a, kp),
        )
    }

    /** Point at slot-angle [t] (radians, 0 = 6 o'clock, clockwise on screen) and distance [r] from the centre. */
    fun point(t: Double, r: Float): Pt =
        Pt((cx - r * sin(t)).toFloat(), (cy + r * cos(t)).toFloat())

    /**
     * The ring slot (index into [days]) under (x, y), or null. Generous: anywhere in the band from
     * [inner] px inside the ring to [outer] px beyond full (scaled) spike height counts. The tolerances
     * come from the full [amplitude], so a low [beatScale] does not make taps harder.
     */
    fun slotAt(
        x: Float,
        y: Float,
        inner: Float = amplitude * 0.5f,
        outer: Float = amplitude * 0.4f,
    ): Int? {
        val pos = slotPosition(x, y, inner, outer) ?: return null
        val k = floor(pos).toInt()
        return if (k in days.indices) k else null
    }

    /**
     * Like [slotAt] but only for skipped days, and extra forgiving: a tap in the outer third of a
     * neighbouring slot also hits a skipped day next to it (wrapping across 6 o'clock on a full ring).
     */
    fun skippedSlotAt(
        x: Float,
        y: Float,
        inner: Float = amplitude * 0.5f,
        outer: Float = amplitude * 0.4f,
    ): Int? {
        val pos = slotPosition(x, y, inner, outer) ?: return null
        val k = floor(pos).toInt()
        val f = pos - k
        // On a full ring slot 0 and the last slot meet at 6 o'clock, so neighbours wrap around.
        val full = days.size == slots
        fun neighbour(i: Int): Int = if (full) Math.floorMod(i, slots) else i
        val candidates = when {
            f < 0.35 -> intArrayOf(k, neighbour(k - 1))
            f > 0.65 -> intArrayOf(k, neighbour(k + 1))
            else -> intArrayOf(k)
        }
        return candidates.firstOrNull { it in days.indices && days[it].kind == DayKind.SKIPPED }
    }

    /** Continuous slot position (e.g. 3.4 = 40% into slot 3), or null outside the band. */
    private fun slotPosition(x: Float, y: Float, inner: Float, outer: Float): Double? {
        val dx = (x - cx).toDouble()
        val dy = (y - cy).toDouble()
        val r = hypot(dx, dy)
        if (r < radius - inner || r > radius + spikeAmplitude + outer) return null
        // x - cx = -r sin t, y - cy = r cos t
        var t = atan2(-dx, dy)
        if (t < 0) t += 2 * PI
        return min(t / slotAngle, slots - 1e-6)
    }

    private fun revivedHeight(day: Day): Float = if (day.height > 0f) day.height else Heartbeat.REVIVED_HEIGHT

    private fun markerAt(slot: Int, height: Float, tier: Tier?): Pt {
        val kp = keypoints(tier)
        val peakF = narrow(kp.maxByOrNull { it.second }!!.first).toFloat()
        return point((slot + peakF) * slotAngle, radius + spikeFor(height) + amplitude * MARKER_GAP)
    }

    private fun peakOf(k: Double, a: Float, kp: List<Pair<Float, Float>>): Pt {
        val (f, v) = kp.maxByOrNull { it.second }!!
        return point((k + narrow(f)) * slotAngle, radius + v * a)
    }


    private fun narrow(f: Float): Double = 0.5 + (f - 0.5) * beatWidth

    /** Flat arc on the ring within slot [k], from fraction [f0] to [f1] (start point not added). */
    private fun appendArc(out: MutableList<Float>, k: Double, f0: Double, f1: Double) {
        val span = (f1 - f0) * slotAngle
        val steps = max(1, ceil(span / maxArcStep).toInt())
        for (i in 1..steps) {
            val f = f0 + (f1 - f0) * i / steps
            val p = point((k + f) * slotAngle, radius)
            out += p.x; out += p.y
        }
    }

    /** A beat over slot [k] (start point at fraction 0 not added), port of the prototype's `beat(k, a)`. */
    private fun appendBeat(out: MutableList<Float>, k: Double, a: Float, kp: List<Pair<Float, Float>>) {
        var pf = 0.0
        var pv = 0f
        for ((f0, v) in kp) {
            val f = if (f0 >= 1f) 1.0 else narrow(f0)
            if (pv == 0f && v == 0f) {
                appendArc(out, k, pf, f)
            } else {
                // Spikes (|v| >= 0.5) use the full beat height; the small wiggles fade with a low beatScale.
                val h = if (abs(v) >= 0.5f) v * a else v * a * wiggle
                val p = point((k + f) * slotAngle, radius + h)
                out += p.x; out += p.y
            }
            pf = f
            pv = v
        }
    }

    companion object {
        /** Beat keypoints (fraction of slot, outward fraction of amplitude), from the brief. */
        val BEAT_K: List<Pair<Float, Float>> = listOf(
            0.28f to 0f, 0.34f to 0.14f, 0.40f to 0f, 0.45f to -0.14f, 0.50f to 1f,
            0.56f to -0.28f, 0.61f to 0f, 0.72f to 0.22f, 0.83f to 0f, 1f to 0f,
        )

        /** Echo beat keypoints for the ECHO tier (100+): main spike plus a smaller echo spike. */
        val ECHO_K: List<Pair<Float, Float>> = listOf(
            0.22f to 0f, 0.28f to 0.12f, 0.33f to 0f, 0.37f to -0.12f, 0.41f to 1f,
            0.46f to -0.25f, 0.50f to 0f, 0.55f to 0.6f, 0.59f to -0.14f, 0.63f to 0f,
            0.74f to 0.2f, 0.85f to 0f, 1f to 0f,
        )

        /** A calm "resting pulse" blip: one soft low bump, no dips. */
        val RESTING_K: List<Pair<Float, Float>> = listOf(
            0.3f to 0f, 0.42f to 0.3f, 0.5f to 1f, 0.58f to 0.3f, 0.7f to 0f, 1f to 0f,
        )

        /** Resting blip height as a fraction of amplitude (at beatScale 1; a bit lower at 0.25). */
        const val RESTING_HEIGHT = 0.14f

        /** Lowest beatScale; see the class doc. */
        const val MIN_BEAT_SCALE = 0.25f

        /** Rings with fewer slots than this draw each beat at normal width in the middle of its slot. */
        const val NARROW_BELOW = 12

        /**
         * Day.height (0.35..1 over a streak's first 7 beats) is drawn compressed into [VISUAL_FLOOR]..1, so the
         * first beat of a streak is clearly a heartbeat while the growth stays visible.
         */
        const val VISUAL_FLOOR = 0.45f

        /** Drawn fraction of the full spike for a beat of relative [height] (0 stays 0). */
        fun visualHeight(height: Float): Float =
            if (height <= 0f) 0f else VISUAL_FLOOR + (1f - VISUAL_FLOOR) * height.coerceAtMost(1f)

        /** Smallest spike as a fraction of the full amplitude, whatever the beatScale. */
        const val MIN_SPIKE = 0.1f

        /** Part of a skipped slot hidden from the history line. */
        const val ERASE_FROM = 0.02
        const val ERASE_TO = 0.98

        /** The visible ice-blue arc of a skipped day. */
        const val MISS_FROM = 0.27
        const val MISS_TO = 0.73

        /** Gap between a beat's peak and its milestone marker, as a fraction of amplitude. */
        const val MARKER_GAP = 0.2f

        /** How far inside the ring a fixed-later dot sits, as a fraction of amplitude. */
        const val DOT_INSET = 0.2f

        fun keypoints(tier: Tier?): List<Pair<Float, Float>> = if (tier == Tier.ECHO) ECHO_K else BEAT_K
    }
}
