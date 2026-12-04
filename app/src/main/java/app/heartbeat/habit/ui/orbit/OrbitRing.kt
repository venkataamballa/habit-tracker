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
import app.heartbeat.core.PulseCharacter
import app.heartbeat.core.PulseLanding
import app.heartbeat.core.PulseParams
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

/** What the ring needs beyond its geometry: today's pulse and the marks of past comebacks. */
internal class OrbitExtras(
    val pulse: PulseParams? = null,
    /** Slot -> CPR moment key, for revived days (stitches, or a gold seam after Kintsugi). */
    val revivedMarks: Map<Int, String> = emptyMap(),
    /** Slots of skipped days mended by the Stitch ritual. */
    val stitchedSlots: Set<Int> = emptySet(),
    /** Finished laps, oldest first; each a list of "missed" flags per slot (tree rings). */
    val laps: List<BooleanArray> = emptyList(),
    val fullCircle: Boolean = false,
    val pacemaker: Boolean = false,
)

/** The pulse character's warp of the run: Heartbeat hops moves in lub-dub jumps; the rest glide. */
internal fun pulseWarp(pulse: PulseParams?, x: Float): Float {
    if (pulse == null || x <= 0f || x >= 1f) return x
    return when (pulse.character) {
        PulseCharacter.HOPS -> {
            val n = 8
            val seg = kotlin.math.floor(x * n)
            val f = x * n - seg
            val e = Timeline.EASE_OUT.transform((f / 0.55f).coerceIn(0f, 1f))
            ((seg + e) / n).coerceIn(0f, 1f)
        }
        else -> {
            // ease: 0 = the base easing as is, 1 = a little more ease in and out.
            val k = 0.25f * pulse.ease
            (x * (1f - k) + k * Timeline.EASE_IN_OUT.transform(x)).coerceIn(0f, 1f)
        }
    }
}

/**
 * Draws stem, ring and every check-in effect: Relay A trimmed (decided 3 Dec 2026) with the daily pulse
 * character on the run and its landing accent at today's slot.
 *
 * @param t seconds into the check-in timeline (ignored unless RUNNING; SETTLED draws its end state).
 * @param clock seconds since the current phase started (idle / settled loops).
 * @param pens strokes for the current scale (pens.u = pixels per reference unit of the 390-wide frame).
 * @param stemFromY y of the button top, where the thread starts.
 * @param bright the whole ring glows brighter (streak of 30+).
 * @param flatlined yesterday missed and today waiting: yesterday's miss runs flat into today.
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
    extras: OrbitExtras = OrbitExtras(),
) {
    val u = pens.u
    val geo = paths.geo
    val pulse = extras.pulse
    val idle = phase == CheckInPhase.IDLE
    val run = !idle
    val settled = phase == CheckInPhase.SETTLED
    val tt = if (settled) Timeline.END else t
    val ringCentre = Offset(geo.cx, geo.cy)
    val today = geo.today

    // ---- tree rings: finished laps shrink inside the ring, newest outside; missed days are ice-blue nicks ----
    if (extras.laps.isNotEmpty()) {
        val years = extras.laps.size / 12
        val thin = if (years > 0) extras.laps.takeLast(extras.laps.size % 12) else extras.laps
        val outer = geo.radius * 0.84f
        val step = (6f * u).coerceAtMost(geo.radius * 0.34f / 13f)
        var r = outer
        // Year rings (12 laps folded): thick, outermost.
        repeat(years.coerceAtMost(3)) {
            drawCircle(Accent.dim2, radius = r, center = ringCentre, alpha = 0.55f, style = Stroke(width = 3f * u))
            r -= step * 1.4f
        }
        val newestFirst = thin.reversed()
        for ((i, lap) in newestFirst.withIndex()) {
            val a = (0.5f - i * 0.03f).coerceAtLeast(0.15f)
            drawCircle(Accent.dim, radius = r, center = ringCentre, alpha = a, style = Stroke(width = 1.2f * u))
            val n = lap.size.coerceAtLeast(1)
            for (k in lap.indices) {
                if (!lap[k]) continue
                val ang = (k + 0.5) * 2.0 * Math.PI / n
                val sx = (geo.cx - r * kotlin.math.sin(ang)).toFloat()
                val sy = (geo.cy + r * kotlin.math.cos(ang)).toFloat()
                drawCircle(Accent.skipped, radius = 1.6f * u, center = Offset(sx, sy), alpha = 0.9f)
            }
            r -= step
        }
    }

    // ---- warm radial glow at today's slot, and the bloom behind the count ----
    if (run && today != null && tt > Timeline.WARM_AT) {
        val p = Timeline.progress(tt, Timeline.WARM_AT, Timeline.WARM_DUR)
        val radius = 90f * u * Timeline.warmScale.at(p)
        val base = Offset(today.base.x, today.base.y)
        drawCircle(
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
                0f to Accent.highlight2.copy(alpha = if (Accent.isLight) 0.25f else 0.5f),
                0.55f to Accent.accent.copy(alpha = 0.2f),
                1f to Accent.accent.copy(alpha = 0f),
                center = c,
                radius = radius,
            ),
            radius = radius,
            center = c,
            alpha = Timeline.bloomAlpha.at(p).coerceIn(0f, 1f),
        )
    }

    // ---- the thread: a 1 dp hairline from the button up to 6 o'clock ----
    val stemTop = Offset(geo.cx, geo.stemTop.y)
    val stemBottom = Offset(geo.cx, stemFromY)
    val hair = 1f * density
    if (stemFromY > stemTop.y) {
        val lit = when {
            idle -> 0f
            settled -> 1f
            else -> Timeline.EASE.transform(Timeline.progress(tt, Timeline.STEM_AT + Timeline.STEM_DUR * 0.6f, 0.4f))
        }
        drawLine(lerp(Accent.line, Accent.accent, lit), stemBottom, stemTop, strokeWidth = hair * (1f + 0.4f * lit), cap = StrokeCap.Round)
        if (run && Timeline.active(tt, Timeline.STEM_AT, Timeline.STEM_DUR + 0.05f)) {
            val e = Timeline.CHARGE_STEM.transform(Timeline.progress(tt, Timeline.STEM_AT, Timeline.STEM_DUR))
            val w0 = (-0.2f + 1.2f * e).coerceIn(0f, 1f)
            val w1 = (-0.2f + 1.2f * e + 0.2f).coerceIn(0f, 1f)
            if (w1 > w0) {
                val a = Offset(geo.cx, stemBottom.y + (stemTop.y - stemBottom.y) * w0)
                val b = Offset(geo.cx, stemBottom.y + (stemTop.y - stemBottom.y) * w1)
                drawLine(Accent.highlight, a, b, strokeWidth = 10f * u, cap = StrokeCap.Round, alpha = 0.1f)
                drawLine(Accent.highlight, a, b, strokeWidth = 6f * u, cap = StrokeCap.Round, alpha = 0.25f)
                drawLine(Accent.highlight3, a, b, strokeWidth = 2.6f * u, cap = StrokeCap.Round)
            }
        }
        // Pacemaker: a gentle tempo guide pulses on the thread (any tap logs).
        if (idle && extras.pacemaker && !reduced) {
            val p = Timeline.loop(clock, 1.0f)
            val y = stemBottom.y + (stemTop.y - stemBottom.y) * 0.5f
            drawCircle(Accent.accent, radius = (4f + 10f * p) * u, center = Offset(geo.cx, y), alpha = 0.5f * (1f - p), style = pens.give2)
        }
    }

    // ---- the ring, which gives one heartbeat squeeze during the check-in ----
    val swell = 0.7f + 0.6f * (pulse?.swell ?: 0.5f)
    val heartRaw = if (run) Timeline.heart.at(Timeline.progress(tt, Timeline.HEART_AT, Timeline.HEART_DUR)) else 1f
    val heart = 1f + (heartRaw - 1f) * swell
    val lapRaw = if (run) Timeline.LAP.transform(Timeline.progress(tt, Timeline.LAP_AT, Timeline.LAP_DUR)) else 0f
    val lap = pulseWarp(pulse, lapRaw)
    val landed = run && tt >= Timeline.TODAY_AT + Timeline.TODAY_DRAW_DUR

    withTransform({ scale(heart, heart, ringCentre) }) {
        val lit: Path? = when {
            lap >= 1f -> paths.history
            lap > 0f -> paths.lit(lap)
            else -> null
        }

        if (bright) {
            drawPath(paths.history, Accent.accent, alpha = 0.06f, style = pens.brightBase)
            if (lit != null) {
                drawPath(lit, Accent.accent, alpha = 0.12f, style = pens.brightWide)
                drawPath(lit, Accent.highlight, alpha = 0.18f, style = pens.brightMid)
            }
        }

        // Days still to come: a faint flat track with a dot per day, so the ring is there from day 1.
        if (!geo.upcoming.isEmpty) {
            drawPath(paths.upcoming, Accent.line, style = pens.track)
            for (d in geo.upcomingDots) {
                drawCircle(Accent.lineStrong, radius = 1.6f * u, center = Offset(d.x, d.y), alpha = 0.8f)
            }
        }

        // Resting pulse: a soft light travels back along the upcoming days to today's slot.
        if (idle && !reduced && geo.resting != null && !geo.upcoming.isEmpty) {
            val p = Timeline.loop(clock, Timeline.RESTING_LOOP)
            val a = Timeline.RESTING_ALPHA * Timeline.restingAlpha.at(p)
            val head = 1f - p
            val window = (18f * u / geo.upcoming.length).coerceAtMost(0.5f)
            glowPath(paths.upcomingSegment(head, head + window), Accent.accent, Accent.accent, pens.glow20, alpha = a)
        }

        // History: dim (50%) until the charge relights it in the accent colour.
        drawPath(paths.history, Accent.dim2, style = pens.history)
        if (lit != null) drawPath(lit, Accent.accent, style = pens.lit)

        // Past beats answer as the light passes.
        if (run && lap > 0f && lap < 1f && pulse != null && !geo.history.isEmpty) {
            val a = 0.25f + 0.45f * pulse.answer
            glowPath(paths.historySegment((lap - 0.08f).coerceAtLeast(0f), lap), Accent.highlight2, Accent.highlight, pens.glow24, alpha = a)
        }

        for ((beat, path) in paths.glowBeats) {
            if (beat.endFraction <= lap + 1e-4f) {
                glowPath(path, Accent.highlight, Accent.accent, pens.glow24, glowStrength = 1.4f)
            } else {
                drawPath(path, Accent.dim, alpha = 0.18f, style = pens.glowTierDim)
            }
        }

        val lead = paths.flatlineLead
        if (flatlined && idle && lead != null) {
            drawPath(lead, Accent.skipped, alpha = 0.45f, style = pens.flatline)
        }

        // CPR-saved days: a small beat with stitches, or a thin gold seam after Kintsugi.
        if (geo.revived.isNotEmpty()) {
            for (b in geo.revived) {
                val gold = extras.revivedMarks[b.slot] == "kintsugi"
                glowPath(polylinePath(b.line.points), if (gold) Accent.gold else Accent.highlight, if (gold) Accent.gold else Accent.highlight, pens.glow24, alpha = 0.9f, glowStrength = 0.8f)
                if (!gold) drawStitches(geo, b.slot, u, Accent.highlight2)
            }
        }

        // Skipped beats: short ice-blue arcs. Stitch-mended ones keep their stitch marks.
        drawPath(paths.skipped, Accent.skipped, style = pens.skipped)
        for (s in geo.skipped) if (s.slot in extras.stitchedSlots) drawKnot(geo, s.slot, u, heart = (s.slot + 1) !in extras.stitchedSlots)

        // Paused days: a quiet grey arc (a pause is not a miss).
        for (pz in geo.paused) drawPath(polylinePath(pz.line.points), Accent.lineStrong, style = pens.pending)

        for (dot in geo.fixedDots) {
            if (today != null && dot.slot == today.slot && !landed) continue
            drawCircle(Accent.skipped, radius = 2.2f * u, center = Offset(dot.at.x, dot.at.y), alpha = 0.9f)
        }

        for (m in geo.milestones) {
            val isToday = today != null && m.slot == today.slot
            if (isToday && !landed) continue
            val litMark = isToday || run && geo.beats.firstOrNull { it.slot == m.slot }?.let { it.endFraction <= lap + 1e-4f } == true
            val c = Offset(m.at.x, m.at.y)
            if (litMark) drawCircle(Accent.accent, radius = 6f * u, center = c, alpha = 0.18f)
            drawCircle(color = if (litMark) Accent.highlight2 else Accent.dim, radius = 3f * u, center = c, style = pens.marker)
        }

        val pending = paths.pending
        if (idle && pending != null) drawPath(pending, Accent.lineStrong, style = pens.pending)

        // Today's beat: drawn at 6 o'clock and rotated into its slot so the landing stretches radially.
        if (run && today != null && tt > Timeline.TODAY_AT) {
            val drawP = Timeline.DRAW_TODAY.transform(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_DRAW_DUR))
            var scaleY = Timeline.land.at(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_LAND_DUR))
            if (pulse?.landing == PulseLanding.SPRING) scaleY = 1f + (scaleY - 1f) * (1f + 0.5f * pulse.bounce)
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

        // The charge running clockwise round the ring, in today's character.
        if (run && !geo.history.isEmpty && Timeline.active(tt, Timeline.LAP_AT, Timeline.LAP_DUR)) {
            drawPulseHead(paths, pulse, lap, u, pens, tt)
        }

        if (run && Timeline.active(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR)) {
            val a = Timeline.flash.at(Timeline.progress(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR))
            glowPath(paths.full, Accent.highlight3, Accent.highlight, pens.glow30, alpha = a, glowStrength = 1.4f)
        }

        // Full circle: a wave of light runs once round every slot.
        if (run && extras.fullCircle && Timeline.active(tt, Timeline.WAVE_AT, Timeline.WAVE_DUR)) {
            val x = Timeline.EASE_IN_OUT.transform(Timeline.progress(tt, Timeline.WAVE_AT, Timeline.WAVE_DUR))
            glowPath(paths.fullSegment(x - 0.12f, x), Accent.highlight2, Accent.highlight, pens.glow34, alpha = 0.9f, glowStrength = 1.8f)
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

    // ---- today's landing accent (small, at today's slot only) ----
    if (run && today != null && pulse != null && !settled) {
        drawLandingAccent(pulse, Offset(today.peak.x, today.peak.y), ringCentre, tt, u, pens)
    }

    // ---- idle: blinking dot in today's gap ----
    if (idle && today != null) {
        val dot = Offset(today.pendingDot.x, today.pendingDot.y)
        drawCircle(Accent.accent, radius = 11f * u, center = dot, alpha = 0.08f)
        if (!reduced && geo.resting != null) {
            val c = Timeline.restingPing(clock)
            if (c != null) {
                val p = c / Timeline.RESTING_PING
                drawCircle(Accent.accent, radius = Timeline.pingRadius.at(p) * u, center = dot, alpha = Timeline.pingAlpha.at(p), style = pens.give2)
            }
        }
        val a = if (reduced) 1f else Timeline.blink.at(Timeline.loop(clock, Timeline.BLINK_LOOP))
        drawCircle(Accent.text, radius = 4f * u, center = dot, alpha = a)
    }

    // ---- settled: a small lub-dub beacon on today's peak for 50 s, then it fades ----
    if (settled && today != null) {
        val fade = if (reduced) 0f else Timeline.beaconAlpha(clock)
        if (fade > 0f) {
            val p = Timeline.loop(clock, Timeline.PEAK_LOOP)
            val sc = Timeline.peakScale.at(p)
            val a = Timeline.peakAlpha.at(p).coerceIn(0f, 1f) * fade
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
}

/** Three small cross stitches over a slot. */
/**
 * A Stitch-mended day (decided 2026-12-03): a small gold knot on the missed arc; the last day of the gap,
 * next to the day you came back, is a tiny heart.
 */
private fun DrawScope.drawKnot(geo: OrbitGeometry, slot: Int, u: Float, heart: Boolean) {
    val c = geo.point((slot + 0.5) * geo.slotAngle, geo.radius)
    if (!heart) {
        drawCircle(Accent.gold, radius = 2.3f * u, center = Offset(c.x, c.y), alpha = 0.9f)
        return
    }
    val k = 0.5f * u
    val x = c.x
    val y = c.y
    drawCircle(Accent.gold, radius = 9f * u, center = Offset(x, y), alpha = 0.14f)
    val p = Path().apply {
        moveTo(x, y + 6 * k)
        cubicTo(x - 10 * k, y - 1 * k, x - 5 * k, y - 9 * k, x, y - 3 * k)
        cubicTo(x + 5 * k, y - 9 * k, x + 10 * k, y - 1 * k, x, y + 6 * k)
        close()
    }
    drawPath(p, Accent.gold)
}

private fun DrawScope.drawStitches(geo: OrbitGeometry, slot: Int, u: Float, color: Color) {
    for (i in 0 until 3) {
        val f = 0.3 + 0.2 * i
        val a = geo.point((slot + f) * geo.slotAngle, geo.radius - 4f * u)
        val b = geo.point((slot + f + 0.08) * geo.slotAngle, geo.radius + 4f * u)
        drawLine(color, Offset(a.x, a.y), Offset(b.x, b.y), strokeWidth = 1.3f * u, cap = StrokeCap.Round, alpha = 0.9f)
    }
}

/** The head of the running light, drawn by today's character. Clockwise from 6 o'clock always. */
private fun DrawScope.drawPulseHead(paths: OrbitPaths, pulse: PulseParams?, x: Float, u: Float, pens: OrbitPens, tt: Float) {
    val geo = paths.geo
    val c = pulse?.character ?: PulseCharacter.COMET
    val shiver = (pulse?.shiver ?: 0f) * 1.2f * u * kotlin.math.sin(tt * 90f)
    val headPt = geo.history.pointAt(x)
    val dx = headPt.x - geo.cx
    val dy = headPt.y - geo.cy
    val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = dx / len
    val ny = dy / len
    val head = Offset(headPt.x + nx * shiver, headPt.y + ny * shiver)
    val trail = 0.03f + 0.07f * (pulse?.trail ?: 0.4f)
    when (c) {
        PulseCharacter.COMET -> {
            glowPath(paths.historySegment(x - trail, x), Accent.highlight, Accent.highlight, pens.glow24, alpha = 0.55f)
            glowPath(paths.historySegment(x, x + 0.02f), Accent.highlight3, Accent.highlight, pens.glow34, glowStrength = 1.8f)
        }
        PulseCharacter.HOPS -> {
            glowPath(paths.historySegment(x, x + 0.015f), Accent.highlight3, Accent.highlight, pens.glow34, glowStrength = 1.8f)
            drawCircle(Accent.highlight2, radius = 3.2f * u, center = head, alpha = 0.9f)
        }
        PulseCharacter.MONITOR -> {
            glowPath(paths.historySegment(x - trail * 1.5f, x), Accent.highlight2, Accent.highlight, pens.glow30, alpha = 0.8f)
            drawLine(Accent.highlight3, Offset(head.x - nx * 8f * u, head.y - ny * 8f * u), Offset(head.x + nx * 22f * u, head.y + ny * 22f * u), strokeWidth = 1.6f * u, cap = StrokeCap.Round, alpha = 0.85f)
        }
        PulseCharacter.ECG_WAVE -> {
            // A small travelling spike rides the ring.
            val tx = -ny
            val ty = nx
            val w = 5f * u
            val h = 16f * u
            val path = Path().apply {
                moveTo(head.x - tx * w * 1.6f, head.y - ty * w * 1.6f)
                lineTo(head.x - tx * w * 0.4f - nx * h * 0.2f, head.y - ty * w * 0.4f - ny * h * 0.2f)
                lineTo(head.x + nx * h, head.y + ny * h)
                lineTo(head.x + tx * w * 0.5f - nx * h * 0.3f, head.y + ty * w * 0.5f - ny * h * 0.3f)
                lineTo(head.x + tx * w * 1.6f, head.y + ty * w * 1.6f)
            }
            glowPath(path, Accent.highlight3, Accent.highlight, pens.glow24, glowStrength = 1.6f)
            glowPath(paths.historySegment(x - trail * 0.6f, x), Accent.highlight, Accent.highlight, pens.glow24, alpha = 0.4f)
        }
        PulseCharacter.FUSE -> {
            glowPath(paths.historySegment(x - 0.01f, x + 0.01f), Accent.highlight3, Accent.highlight, pens.glow34, glowStrength = 2f)
            val count = 3 + ((pulse?.sparks ?: 0.5f) * 3f).toInt()
            val frame = (tt * 24f).toInt()
            val seed = (pulse?.seed ?: 0L) + frame
            for (i in 0 until count) {
                val ang = app.heartbeat.core.Seed.unit(seed, i) * 2.0 * Math.PI
                val l = (5f + 7f * app.heartbeat.core.Seed.unit(seed, i + 50).toFloat()) * u
                val ex = head.x + (kotlin.math.cos(ang) * l).toFloat()
                val ey = head.y + (kotlin.math.sin(ang) * l).toFloat()
                drawLine(Accent.highlight2, head, Offset(ex, ey), strokeWidth = 1.2f * u, cap = StrokeCap.Round, alpha = 0.8f)
            }
        }
        PulseCharacter.BLOODSTREAM -> {
            for (k in 0 until 5) {
                val px = x - k * 0.025f
                if (px <= 0f) break
                val pt = geo.history.pointAt(px)
                val beat = 0.5f + 0.5f * kotlin.math.sin((tt * 7f - k) * 2f)
                drawCircle(Accent.highlight2, radius = (1.8f + 1.4f * beat) * u, center = Offset(pt.x, pt.y), alpha = 0.95f - k * 0.15f)
            }
        }
    }
}

/** The landing accent: a springier bounce, a second beat, one tiny ring, a few sparks or a little warmth. */
private fun DrawScope.drawLandingAccent(pulse: PulseParams, peak: Offset, centre: Offset, tt: Float, u: Float, pens: OrbitPens) {
    val start = Timeline.TODAY_AT + Timeline.TODAY_DRAW_DUR
    if (tt < start) return
    val dt = tt - start
    val dx = peak.x - centre.x
    val dy = peak.y - centre.y
    val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = dx / len
    val ny = dy / len
    when (pulse.landing) {
        PulseLanding.SPRING -> Unit // applied to today's beat stretch
        PulseLanding.DOUBLE_BEAT -> {
            for (k in 0 until 2) {
                val p = ((dt - 0.28f * k) / 0.45f)
                if (p in 0f..1f) drawCircle(Accent.highlight2, radius = (4f + 10f * p) * u, center = peak, alpha = 0.7f * (1f - p), style = pens.peak)
            }
        }
        PulseLanding.RINGS -> {
            val p = dt / 0.6f
            if (p in 0f..1f) drawCircle(Accent.highlight, radius = (4f + 14f * p) * u, center = peak, alpha = 0.8f * (1f - p), style = pens.give2)
        }
        PulseLanding.BURST -> {
            val p = dt / 0.5f
            if (p in 0f..1f) {
                val n = 3 + (pulse.sparks * 2f).toInt()
                for (i in 0 until n) {
                    val ang = kotlin.math.atan2(ny, nx) + (i - (n - 1) / 2f) * 0.5f
                    val r0 = (6f + 6f * p) * u
                    val r1 = (10f + 8f * p) * u
                    val cx = kotlin.math.cos(ang)
                    val sy = kotlin.math.sin(ang)
                    drawLine(Accent.highlight2, Offset(peak.x + cx * r0, peak.y + sy * r0), Offset(peak.x + cx * r1, peak.y + sy * r1), strokeWidth = 1.4f * u, cap = StrokeCap.Round, alpha = 1f - p)
                }
            }
        }
        PulseLanding.BLOOM -> {
            val p = dt / 0.8f
            if (p in 0f..1f) {
                val radius = 26f * u
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Accent.highlight.copy(alpha = 0.35f * (1f - p)),
                        1f to Accent.highlight.copy(alpha = 0f),
                        center = peak,
                        radius = radius,
                    ),
                    radius = radius,
                    center = peak,
                )
            }
        }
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
