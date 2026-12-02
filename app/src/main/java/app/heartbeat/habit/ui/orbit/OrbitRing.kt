package app.heartbeat.habit.ui.orbit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import app.heartbeat.core.BeatShape
import app.heartbeat.core.OrbitGeometry
import app.heartbeat.core.Tier
import app.heartbeat.habit.ui.theme.Accent
import kotlin.math.min

/** Compose paths for the parts of the ring that do not change frame to frame. Rebuilt when the geometry changes. */
internal class OrbitPaths(val geo: OrbitGeometry) {
    /** History line with skipped days erased (the "dim" line, and the fully relit line). */
    val history: Path = Path().apply {
        for (r in geo.historyVisible) addPolyline(geo.history.segment(r.start, r.end))
    }
    val skipped: Path = Path().apply { for (s in geo.skipped) addPolyline(s.line.points) }
    val pending: Path? = geo.today?.let { polylinePath(it.pendingSlot.points) }
    val todayLocal: Path? = geo.today?.let { polylinePath(it.localBeat.points) }

    /** Faint track over the days still to come (ring not closed yet). */
    val upcoming: Path = polylinePath(geo.upcoming.points)

    val full: Path = polylinePath(geo.full.points)

    /** Beats of the GLOW and ECHO tiers (30+), drawn brighter with a glow. */
    /** Revived (CPR) days: small beats drawn in the CPR colour. */
    val revived: Path = Path().apply { for (b in geo.revived) addPolyline(b.line.points) }

    /** Flat line from yesterday's miss into today's slot, for the FLATLINE heart. */
    val flatlineLead: Path? = geo.flatlineLead?.let { polylinePath(it.points) }

    val glowBeats: List<Pair<BeatShape, Path>> = geo.beats
        .filter { it.day.tier == Tier.GLOW || it.day.tier == Tier.ECHO }
        .map { it to polylinePath(it.line.points) }

    private var warm: Brush? = null
    private var warmRadius = 0f

    /** The warm glow brush at today's slot in its settled state, cached. */
    fun settledWarm(radius: Float): Brush {
        val today = geo.today
        val cached = warm
        if (cached != null && warmRadius == radius) return cached
        val b = warmBrush(if (today != null) Offset(today.base.x, today.base.y) else Offset.Zero, radius)
        warm = b
        warmRadius = radius
        return b
    }

    // Reused every frame (no per-frame allocation): scratch paths and point buffers.
    private val litScratch: Path = Path()
    private val segScratch: Path = Path()
    private val todayScratch: Path = Path()
    private val historyBuf = FloatArray(geo.history.points.size + 4)
    private val fullBuf = FloatArray(geo.full.points.size + 4)
    private val upcomingBuf = FloatArray(geo.upcoming.points.size + 4)
    private val todayBuf = FloatArray((geo.today?.localBeat?.points?.size ?: 0) + 4)

    /** Visible history from its start up to [upTo] (fraction of length). */
    fun lit(upTo: Float): Path {
        litScratch.reset()
        for (r in geo.historyVisible) {
            if (r.start >= upTo) break
            litScratch.addPolyline(historyBuf, geo.history.segmentInto(r.start, min(r.end, upTo), historyBuf))
        }
        return litScratch
    }

    /** [from]..[to] of the history line. */
    fun historySegment(from: Float, to: Float): Path {
        segScratch.reset()
        segScratch.addPolyline(historyBuf, geo.history.segmentInto(from, to, historyBuf))
        return segScratch
    }

    /** [from]..[to] of the upcoming track. */
    fun upcomingSegment(from: Float, to: Float): Path {
        segScratch.reset()
        segScratch.addPolyline(upcomingBuf, geo.upcoming.segmentInto(from, to, upcomingBuf))
        return segScratch
    }

    /** [from]..[to] of the full line. */
    fun fullSegment(from: Float, to: Float): Path {
        segScratch.reset()
        segScratch.addPolyline(fullBuf, geo.full.segmentInto(from, to, fullBuf))
        return segScratch
    }

    /** The first [upTo] of today's local beat. */
    fun todayPart(upTo: Float): Path {
        todayScratch.reset()
        val t = geo.today ?: return todayScratch
        todayScratch.addPolyline(todayBuf, t.localBeat.segmentInto(0f, upTo, todayBuf))
        return todayScratch
    }
}

/**
 * Strokes and path effects for one scale unit [u] (px per reference unit), built once and reused
 * every frame. Widths are the prototype's, in reference px.
 */
internal class OrbitPens(val u: Float) {
    class Glow(width: Float, u: Float) {
        val core = line(width * u)
        val mid = line((width + 5f) * u)
        val wide = line((width + 11f) * u)
    }

    val history = line(2.2f * u)
    val lit = line(2.4f * u)
    val skipped = line(2.8f * u)
    val glowTierDim = line(6f * u)
    val brightBase = line(14f * u)
    val brightWide = line(16f * u)
    val brightMid = line(7f * u)
    val glow24 = Glow(2.4f, u)
    val glow30 = Glow(3f, u)
    val glow34 = Glow(3.4f, u)
    val glow20 = Glow(2f, u)
    val track = line(2f * u)
    val flatline = line(2f * u)
    val shockWidth = 1.4f * u
    val marker = Stroke(width = 1.4f * u)
    val giveGlow = Stroke(width = 16f * u)
    val give1 = Stroke(width = 2.5f * u)
    val give2 = Stroke(width = 1.5f * u)
    val peak = Stroke(width = 2f * u)
    val pending = Stroke(
        width = 2f * u,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * u, 4f * u), 0f),
    )

    /** Marching stem dash (3 7) at [MARCH_STEPS] phases of its 10-unit period. */
    val march: Array<PathEffect> = Array(MARCH_STEPS) { i ->
        PathEffect.dashPathEffect(floatArrayOf(3f * u, 7f * u), 10f * u * i / MARCH_STEPS)
    }

    companion object {
        const val MARCH_STEPS = 24
    }
}

internal fun warmBrush(centre: Offset, radius: Float): Brush = Brush.radialGradient(
    0f to Accent.highlight.copy(alpha = 0.42f),
    0.5f to Accent.accent.copy(alpha = 0.16f),
    1f to Accent.accent.copy(alpha = 0f),
    center = centre,
    radius = radius,
)

internal fun polylinePath(pts: FloatArray): Path = Path().apply { addPolyline(pts) }

internal fun Path.addPolyline(pts: FloatArray, n: Int = pts.size) {
    if (n < 4) return
    moveTo(pts[0], pts[1])
    var i = 2
    while (i + 1 < n) {
        lineTo(pts[i], pts[i + 1])
        i += 2
    }
}

internal fun line(width: Float): Stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** A line with a soft glow: wider, low-alpha strokes underneath (the prototype's drop-shadow). */
private fun DrawScope.glowPath(
    path: Path,
    core: Color,
    glow: Color,
    pen: OrbitPens.Glow,
    alpha: Float = 1f,
    glowStrength: Float = 1f,
) {
    if (alpha <= 0f) return
    drawPath(path, glow, alpha = (0.09f * alpha * glowStrength).coerceIn(0f, 1f), style = pen.wide)
    drawPath(path, glow, alpha = (0.2f * alpha * glowStrength).coerceIn(0f, 1f), style = pen.mid)
    drawPath(path, core, alpha = alpha.coerceIn(0f, 1f), style = pen.core)
}

/**
 * Draws stem, ring and every check-in effect. Port of the prototype's SVG + absolutely placed glows.
 *
 * @param t seconds into the check-in timeline (ignored unless RUNNING; SETTLED draws its end state).
 * @param clock seconds since the current phase started (idle / settled loops).
 * @param pens strokes for the current scale (pens.u = pixels per reference unit of the 390-wide frame).
 * @param stemFromY y of the button top, where the stem starts.
 * @param bright the whole ring glows brighter (streak of 30+).
 * @param flatlined the heart has flatlined (yesterday missed, today waiting): yesterday's miss runs flat into today.
 */
internal fun DrawScope.drawOrbit(
    paths: OrbitPaths,
    phase: CheckInPhase,
    t: Float,
    clock: Float,
    reduced: Boolean,
    pens: OrbitPens,
    stemFromY: Float,
    bright: Boolean,
    flatlined: Boolean = false,
) {
    val u = pens.u
    val geo = paths.geo
    val idle = phase == CheckInPhase.IDLE
    val run = !idle
    val settled = phase == CheckInPhase.SETTLED
    val tt = if (settled) Timeline.END else t
    val ringCentre = Offset(geo.cx, geo.cy)
    val today = geo.today

    // ---- warm radial glow at today's slot, and the bloom behind the count ----
    if (run && today != null && tt > Timeline.WARM_AT) {
        val p = Timeline.progress(tt, Timeline.WARM_AT, Timeline.WARM_DUR)
        val radius = 90f * u * Timeline.warmScale.at(p)
        val base = Offset(today.base.x, today.base.y)
        drawCircle(
            // Settled (drawn every frame for the patrol light): reuse one brush.
            brush = if (p >= 1f) paths.settledWarm(radius) else warmBrush(base, radius),
            radius = radius,
            center = base,
            alpha = Timeline.warmAlpha.at(p).coerceIn(0f, 1f),
        )
    }
    if (run && Timeline.active(tt, Timeline.BLOOM_AT, Timeline.BLOOM_DUR)) {
        val p = Timeline.progress(tt, Timeline.BLOOM_AT, Timeline.BLOOM_DUR)
        val radius = 110f * u * Timeline.bloomScale.at(p)
        val c = Offset(geo.cx, geo.cy - 26f * u)
        drawCircle(
            brush = Brush.radialGradient(
                0f to Accent.highlight2.copy(alpha = 0.5f),
                0.55f to Accent.accent.copy(alpha = 0.26f),
                1f to Accent.accent.copy(alpha = 0f),
                center = c,
                radius = radius,
            ),
            radius = radius,
            center = c,
            alpha = Timeline.bloomAlpha.at(p).coerceIn(0f, 1f),
        )
    }

    // ---- stem: button -> bottom of the ring ----
    val stemTop = Offset(geo.cx, geo.stemTop.y)
    val stemBottom = Offset(geo.cx, stemFromY)
    if (stemFromY > stemTop.y) {
        if (idle) {
            // Marching dots (dash 3 7, 1.6 s loop) towards the ring.
            val march = if (reduced) 0f else Timeline.loop(clock, Timeline.MARCH_LOOP)
            // Two dash periods per loop, moving towards the ring (CSS dashoffset 0 -> -20).
            val steps = OrbitPens.MARCH_STEPS
            val step = (steps - ((2f * march * steps).toInt() % steps)) % steps
            drawLine(
                color = Accent.lineStrong,
                start = stemBottom,
                end = stemTop,
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
                pathEffect = pens.march[step],
            )
        } else {
            val lit = Timeline.EASE.transform(Timeline.progress(tt, Timeline.LANDED, Timeline.STEM_LIT_DUR))
            drawLine(
                color = lerp(Accent.line, Accent.dim, lit),
                start = stemBottom,
                end = stemTop,
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
            )
            if (Timeline.active(tt, Timeline.STEM_AT, Timeline.STEM_DUR)) {
                val e = Timeline.CHARGE_STEM.transform(Timeline.progress(tt, Timeline.STEM_AT, Timeline.STEM_DUR))
                val w0 = (-0.2f + 1.2f * e).coerceIn(0f, 1f)
                val w1 = (-0.2f + 1.2f * e + 0.2f).coerceIn(0f, 1f)
                if (w1 > w0) {
                    val a = Offset(geo.cx, stemBottom.y + (stemTop.y - stemBottom.y) * w0)
                    val b = Offset(geo.cx, stemBottom.y + (stemTop.y - stemBottom.y) * w1)
                    drawLine(Accent.highlight, a, b, strokeWidth = 14f * u, cap = StrokeCap.Round, alpha = 0.1f)
                    drawLine(Accent.highlight, a, b, strokeWidth = 8f * u, cap = StrokeCap.Round, alpha = 0.25f)
                    drawLine(Accent.highlight3, a, b, strokeWidth = 3.4f * u, cap = StrokeCap.Round)
                }
            }
        }
    }

    // ---- the ring, which "breathes" during the check-in ----
    val heart = if (run) Timeline.heart.at(Timeline.progress(tt, Timeline.HEART_AT, Timeline.HEART_DUR)) else 1f
    val lap = if (run) Timeline.LAP.transform(Timeline.progress(tt, Timeline.LAP_AT, Timeline.LAP_DUR)) else 0f
    val landed = run && tt >= Timeline.TODAY_AT + Timeline.TODAY_DRAW_DUR

    withTransform({ scale(heart, heart, ringCentre) }) {
        val lit: Path? = when {
            lap >= 1f -> paths.history
            lap > 0f -> paths.lit(lap)
            else -> null
        }

        // Whole ring glows brighter on a 30+ streak.
        if (bright) {
            drawPath(paths.history, Accent.accent, alpha = 0.06f, style = pens.brightBase)
            if (lit != null) {
                drawPath(lit, Accent.accent, alpha = 0.12f, style = pens.brightWide)
                drawPath(lit, Accent.highlight, alpha = 0.18f, style = pens.brightMid)
            }
        }

        // Days still to come: a faint flat track with a dot per day, so the ring is there from day 1.
        // Grey (Accent.line / lineStrong), never ice-blue, so they never read as missed days.
        if (!geo.upcoming.isEmpty) {
            drawPath(paths.upcoming, Accent.line, style = pens.track)
            for (d in geo.upcomingDots) {
                drawCircle(Accent.lineStrong, radius = 1.6f * u, center = Offset(d.x, d.y), alpha = 0.8f)
            }
        }

        // Resting pulse: a soft light travels back along the upcoming days to today's slot, with a tiny
        // upright (radial) tick at its head, like a mini beat: "your beat goes here".
        if (idle && !reduced && geo.resting != null && !geo.upcoming.isEmpty) {
            val c = Timeline.loop(clock, Timeline.RESTING_LOOP) * Timeline.RESTING_LOOP
            if (c < Timeline.RESTING_TRAVEL) {
                val p = c / Timeline.RESTING_TRAVEL
                val a = Timeline.RESTING_ALPHA * Timeline.restingAlpha.at(p)
                // Head goes from the far end of the track (fraction 1) to today's slot (fraction 0).
                val head = 1f - Timeline.EASE_IN_OUT.transform(p)
                val window = (18f * u / geo.upcoming.length).coerceAtMost(0.5f)
                glowPath(paths.upcomingSegment(head, head + window), Accent.accent, Accent.accent, pens.glow20, alpha = a)
                val startAngle = geo.days.size * geo.slotAngle
                val t = startAngle + head * (2.0 * Math.PI - startAngle)
                val sinT = kotlin.math.sin(t).toFloat()
                val cosT = kotlin.math.cos(t).toFloat()
                val r0 = geo.radius
                val r1 = geo.radius + 6f * u
                drawLine(
                    Accent.highlight,
                    start = Offset(geo.cx - r0 * sinT, geo.cy + r0 * cosT),
                    end = Offset(geo.cx - r1 * sinT, geo.cy + r1 * cosT),
                    strokeWidth = 2f * u,
                    cap = StrokeCap.Round,
                    alpha = a,
                )
            }
        }

        // History: dim until the charge relights it in the accent colour.
        drawPath(paths.history, Accent.dim2, style = pens.history)
        if (lit != null) drawPath(lit, Accent.accent, style = pens.lit)

        // GLOW / ECHO tier beats: brighter, with a glow once lit.
        for ((beat, path) in paths.glowBeats) {
            if (beat.endFraction <= lap + 1e-4f) {
                glowPath(path, Accent.highlight, Accent.accent, pens.glow24, glowStrength = 1.4f)
            } else {
                drawPath(path, Accent.dim, alpha = 0.18f, style = pens.glowTierDim)
            }
        }

        // Flatlined heart: yesterday's miss continues as a calm flat line into today's slot.
        val lead = paths.flatlineLead
        if (flatlined && idle && lead != null) {
            drawPath(lead, Accent.skipped, alpha = 0.45f, style = pens.flatline)
        }

        // Revived (CPR) days: a small beat in the CPR colour with a tiny "+" shock mark.
        if (geo.revived.isNotEmpty()) {
            glowPath(paths.revived, Accent.highlight, Accent.highlight, pens.glow24, alpha = 0.9f, glowStrength = 0.8f)
            val arm = 2.6f * u
            for (m in geo.shockMarks) {
                val c = Offset(m.at.x, m.at.y)
                drawLine(Accent.highlight2, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), strokeWidth = pens.shockWidth, cap = StrokeCap.Round)
                drawLine(Accent.highlight2, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = pens.shockWidth, cap = StrokeCap.Round)
            }
        }

        // Skipped beats: short ice-blue arcs.
        drawPath(paths.skipped, Accent.skipped, style = pens.skipped)

        // Fixed-later beats: a small dot inside the ring.
        for (dot in geo.fixedDots) {
            if (today != null && dot.slot == today.slot && !landed) continue
            drawCircle(Accent.skipped, radius = 2.2f * u, center = Offset(dot.at.x, dot.at.y), alpha = 0.9f)
        }

        // Milestone markers (7th, 30th, every 100th beat): a small ring just beyond the peak.
        for (m in geo.milestones) {
            val isToday = today != null && m.slot == today.slot
            if (isToday && !landed) continue
            val litMark = isToday || run && geo.beats.firstOrNull { it.slot == m.slot }?.let { it.endFraction <= lap + 1e-4f } == true
            val c = Offset(m.at.x, m.at.y)
            if (litMark) drawCircle(Accent.accent, radius = 6f * u, center = c, alpha = 0.18f)
            drawCircle(
                color = if (litMark) Accent.highlight2 else Accent.dim,
                radius = 3f * u,
                center = c,
                style = pens.marker,
            )
        }

        // Today, waiting: a dotted gap.
        val pending = paths.pending
        if (idle && pending != null) {
            drawPath(pending, Accent.lineStrong, style = pens.pending)
        }

        // Today's beat: drawn at 6 o'clock and rotated into its slot so the landing stretches radially.
        if (run && today != null && tt > Timeline.TODAY_AT) {
            val drawP = Timeline.DRAW_TODAY.transform(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_DRAW_DUR))
            val scaleY = Timeline.land.at(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_LAND_DUR))
            val local = paths.todayLocal
            val path = if (drawP >= 1f && local != null) local else paths.todayPart(drawP)
            val pivot = Offset(today.landingPivot.x, today.landingPivot.y)
            withTransform({
                rotate(today.rotationDegrees, ringCentre)
                scale(1f, scaleY, pivot)
            }) {
                glowPath(path, Accent.highlight3, Accent.highlight, pens.glow30, glowStrength = 1.6f)
            }
        }

        // The charge lapping the history line.
        if (run && !geo.history.isEmpty && Timeline.active(tt, Timeline.LAP_AT, Timeline.LAP_DUR)) {
            val x = Timeline.LAP.transform(Timeline.progress(tt, Timeline.LAP_AT, Timeline.LAP_DUR))
            glowPath(paths.historySegment(x, x + 0.02f), Accent.highlight3, Accent.highlight, pens.glow34, glowStrength = 1.8f)
        }

        // Flash of the whole ring as the beat lands.
        if (run && Timeline.active(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR)) {
            val a = Timeline.flash.at(Timeline.progress(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR))
            glowPath(paths.full, Accent.highlight3, Accent.highlight, pens.glow30, alpha = a, glowStrength = 1.4f)
        }

        // Settled: a soft light patrols the ring (7 s loop).
        if (settled && !reduced && !geo.full.isEmpty) {
            val pc = clock - Timeline.PATROL_DELAY
            if (pc >= 0f) {
                val x = -0.03f + Timeline.loop(pc, Timeline.PATROL_LOOP)
                glowPath(paths.fullSegment(x, x + 0.03f), Accent.highlight2, Accent.highlight, pens.glow30, alpha = 0.5f)
            }
        }
    }

    // ---- two light rings fall into the centre ----
    if (run) {
        val r = geo.radius
        if (Timeline.active(tt, Timeline.GIVE1_AT, Timeline.GIVE_DUR)) {
            val p = Timeline.progress(tt, Timeline.GIVE1_AT, Timeline.GIVE_DUR)
            val radius = (r - 1.25f * u) * Timeline.giveScale.at(p)
            val a = Timeline.giveAlpha.at(p).coerceIn(0f, 1f)
            drawCircle(Accent.highlight, radius = radius, center = ringCentre, alpha = 0.22f * a, style = pens.giveGlow)
            drawCircle(Accent.highlight2, radius = radius, center = ringCentre, alpha = a, style = pens.give1)
        }
        if (Timeline.active(tt, Timeline.GIVE2_AT, Timeline.GIVE_DUR)) {
            val p = Timeline.progress(tt, Timeline.GIVE2_AT, Timeline.GIVE_DUR)
            val radius = (r - 0.75f * u) * Timeline.giveScale.at(p)
            val a = Timeline.giveAlpha.at(p).coerceIn(0f, 1f)
            drawCircle(Accent.accent, radius = radius, center = ringCentre, alpha = a, style = pens.give2)
        }
    }

    // ---- idle: blinking dot in today's gap, with a soft halo and a ping when the resting pulse arrives ----
    if (idle && today != null) {
        val dot = Offset(today.pendingDot.x, today.pendingDot.y)
        drawCircle(Accent.accent, radius = 11f * u, center = dot, alpha = 0.08f)
        if (!reduced && geo.resting != null) {
            val c = Timeline.loop(clock, Timeline.RESTING_LOOP) * Timeline.RESTING_LOOP - Timeline.RESTING_TRAVEL
            if (c in 0f..Timeline.RESTING_PING) {
                val p = c / Timeline.RESTING_PING
                drawCircle(
                    Accent.accent,
                    radius = Timeline.pingRadius.at(p) * u,
                    center = dot,
                    alpha = Timeline.pingAlpha.at(p),
                    style = pens.give2,
                )
            }
        }
        val a = if (reduced) 1f else Timeline.blink.at(Timeline.loop(clock, Timeline.BLINK_LOOP))
        drawCircle(Accent.text, radius = 4f * u, center = dot, alpha = a)
    }

    // ---- settled: today's peak pulses lub-dub ----
    if (settled && today != null) {
        val p = if (reduced) 0.5f else Timeline.loop(clock, Timeline.PEAK_LOOP)
        val sc = Timeline.peakScale.at(p)
        val a = Timeline.peakAlpha.at(p).coerceIn(0f, 1f)
        // A halo just beyond the tip (not on it), so the beat itself stays readable.
        val dx = today.peak.x - geo.cx
        val dy = today.peak.y - geo.cy
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val gap = 8f * u
        drawCircle(
            Accent.highlight2,
            radius = 5f * u * sc,
            center = Offset(today.peak.x + dx / len * gap, today.peak.y + dy / len * gap),
            alpha = a,
            style = pens.peak,
        )
    }
}

/** Settings gear for the header (drawn, so no icon library is needed). */
internal fun DrawScope.drawGear(color: Color) {
    val c = center
    val s = size.minDimension / 24f
    val teeth = 8
    for (i in 0 until teeth) {
        val a = Math.toRadians(i * 360.0 / teeth)
        val dx = kotlin.math.cos(a).toFloat()
        val dy = kotlin.math.sin(a).toFloat()
        drawLine(
            color,
            start = Offset(c.x + dx * 7.5f * s, c.y + dy * 7.5f * s),
            end = Offset(c.x + dx * 10.5f * s, c.y + dy * 10.5f * s),
            strokeWidth = 3f * s,
            cap = StrokeCap.Round,
        )
    }
    drawCircle(color, radius = 7f * s, center = c, style = Stroke(width = 2.2f * s))
    drawCircle(color, radius = 2.8f * s, center = c, style = Stroke(width = 1.8f * s))
}

/** Stats entry for the header: a tiny 3-bar chart. */
internal fun DrawScope.drawStatsBars(color: Color) {
    val s = size.minDimension / 24f
    val bottom = center.y + 8f * s
    val bars = floatArrayOf(7f, 12f, 16f)
    for (i in bars.indices) {
        val x = center.x + (i - 1) * 6.5f * s
        drawLine(
            color,
            start = Offset(x, bottom),
            end = Offset(x, bottom - bars[i] * s),
            strokeWidth = 3.2f * s,
            cap = StrokeCap.Round,
        )
    }
}
