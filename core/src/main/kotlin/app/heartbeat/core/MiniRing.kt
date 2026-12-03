package app.heartbeat.core

import kotlin.math.cos
import kotlin.math.sin

/**
 * Simplified ring geometry for small renderings (the home-screen widget bitmap).
 * Slots run CLOCKWISE from 6 o'clock in screen coordinates (y down), one slot per day,
 * [Heartbeat.RING_DAYS] slots in a full circle. Beats are spikes out of the ring,
 * skipped days are short arcs, today-pending is a gap with a dot, revived days are small beats ([Kind.REVIVED]).
 */
object MiniRing {
    /** Beat keypoints (fraction of slot, outward fraction of amplitude), from the brief. */
    val BEAT_K: List<Pair<Float, Float>> = listOf(
        0.28f to 0f, 0.34f to 0.14f, 0.40f to 0f, 0.45f to -0.14f, 0.50f to 1f,
        0.56f to -0.28f, 0.61f to 0f, 0.72f to 0.22f, 0.83f to 0f, 1f to 0f,
    )

    enum class Kind { BEAT, SKIPPED, PENDING_SLOT, REVIVED }

    /** A polyline in pixels: x0, y0, x1, y1, ... */
    data class Stroke(val kind: Kind, val dayIndex: Int, val points: FloatArray)

    data class Geometry(
        val strokes: List<Stroke>,
        /** Blinking-dot position for a pending today, or null. */
        val pendingDot: Pair<Float, Float>?,
    )

    /** Point at slot-angle [t] (radians, 0 = 6 o'clock, clockwise on screen) and radius [r]. */
    fun point(cx: Float, cy: Float, t: Double, r: Float): Pair<Float, Float> =
        Pair((cx - r * sin(t)).toFloat(), (cy + r * cos(t)).toFloat())

    /**
     * @param ring the most recent days, oldest first (see [Heartbeat.ring]); at most [slots] are used.
     * @param size bitmap side in px; ring centre is the middle.
     * @param radius ring radius in px; [amplitude] is the full spike height in px.
     */
    fun build(
        ring: List<Day>,
        size: Float,
        radius: Float,
        amplitude: Float,
        slots: Int = Heartbeat.RING_DAYS,
        arcSteps: Int = 4,
    ): Geometry {
        val cx = size / 2f
        val cy = size / 2f
        val sl = 2.0 * Math.PI / slots
        val days = ring.takeLast(slots)
        val strokes = ArrayList<Stroke>()
        var dot: Pair<Float, Float>? = null

        fun arcPoints(out: MutableList<Float>, k: Int, from: Float, to: Float, includeFirst: Boolean) {
            for (i in (if (includeFirst) 0 else 1)..arcSteps) {
                val f = from + (to - from) * i / arcSteps
                val p = point(cx, cy, (k + f) * sl, radius)
                out += p.first; out += p.second
            }
        }

        days.forEachIndexed { k, day ->
            when (day.kind) {
                DayKind.BEAT, DayKind.REVIVED -> {
                    val a = amplitude * day.height
                    val pts = ArrayList<Float>()
                    val start = point(cx, cy, k * sl, radius)
                    pts += start.first; pts += start.second
                    var prevF = 0f
                    var prevV = 0f
                    for ((f, v) in BEAT_K) {
                        if (prevV == 0f && v == 0f) {
                            arcPoints(pts, k, prevF, f, includeFirst = false)
                        } else {
                            val p = point(cx, cy, (k + f) * sl, radius + v * a)
                            pts += p.first; pts += p.second
                        }
                        prevF = f
                        prevV = v
                    }
                    val kind = if (day.kind == DayKind.REVIVED) Kind.REVIVED else Kind.BEAT
                    strokes += Stroke(kind, k, pts.toFloatArray())
                }
                DayKind.SKIPPED -> {
                    val pts = ArrayList<Float>()
                    arcPoints(pts, k, 0.27f, 0.73f, includeFirst = true)
                    strokes += Stroke(Kind.SKIPPED, k, pts.toFloatArray())
                }
                DayKind.PAUSED -> Unit
                DayKind.PENDING -> {
                    val pts = ArrayList<Float>()
                    arcPoints(pts, k, 0.1f, 0.9f, includeFirst = true)
                    strokes += Stroke(Kind.PENDING_SLOT, k, pts.toFloatArray())
                    dot = point(cx, cy, (k + 0.5) * sl, radius)
                }
            }
        }
        return Geometry(strokes, dot)
    }
}
