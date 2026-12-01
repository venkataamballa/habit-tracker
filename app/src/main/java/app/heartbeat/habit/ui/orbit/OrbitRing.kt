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
    val full: Path = polylinePath(geo.full.points)

    /** Beats of the GLOW and ECHO tiers (30+), drawn brighter with a glow. */
    val glowBeats: List<Pair<BeatShape, Path>> = geo.beats
        .filter { it.day.tier == Tier.GLOW || it.day.tier == Tier.ECHO }
        .map { it to polylinePath(it.line.points) }
}

internal fun polylinePath(pts: FloatArray): Path = Path().apply { addPolyline(pts) }

internal fun Path.addPolyline(pts: FloatArray) {
    if (pts.size < 4) return
    moveTo(pts[0], pts[1])
    var i = 2
    while (i + 1 < pts.size) {
        lineTo(pts[i], pts[i + 1])
        i += 2
    }
}

private fun line(width: Float): Stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** A line with a soft glow: wider, low-alpha strokes underneath (the prototype's drop-shadow). */
private fun DrawScope.glowPath(
    path: Path,
    core: Color,
    glow: Color,
    width: Float,
    u: Float,
    alpha: Float = 1f,
    glowStrength: Float = 1f,
) {
    if (alpha <= 0f) return
    drawPath(path, glow, alpha = (0.09f * alpha * glowStrength).coerceIn(0f, 1f), style = line(width + 11f * u))
    drawPath(path, glow, alpha = (0.2f * alpha * glowStrength).coerceIn(0f, 1f), style = line(width + 5f * u))
    drawPath(path, core, alpha = alpha.coerceIn(0f, 1f), style = line(width))
}

/** The part of the visible history from its start up to [upTo] (fraction of length). */
private fun litHistory(geo: OrbitGeometry, upTo: Float): Path = Path().apply {
    for (r in geo.historyVisible) {
        if (r.start >= upTo) break
        addPolyline(geo.history.segment(r.start, min(r.end, upTo)))
    }
}

/**
 * Draws stem, ring and every check-in effect. Port of the prototype's SVG + absolutely placed glows.
 *
 * @param t seconds into the check-in timeline (ignored unless RUNNING; SETTLED draws its end state).
 * @param clock seconds since the current phase started (idle / settled loops).
 * @param u pixels per reference unit (the 390-wide prototype frame).
 * @param stemFromY y of the button top, where the stem starts.
 * @param bright the whole ring glows brighter (streak of 30+).
 */
internal fun DrawScope.drawOrbit(
    paths: OrbitPaths,
    phase: CheckInPhase,
    t: Float,
    clock: Float,
    reduced: Boolean,
    u: Float,
    stemFromY: Float,
    bright: Boolean,
) {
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
            brush = Brush.radialGradient(
                0f to Accent.highlight.copy(alpha = 0.42f),
                0.5f to Accent.accent.copy(alpha = 0.16f),
                1f to Accent.accent.copy(alpha = 0f),
                center = base,
                radius = radius,
            ),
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
            val period = 10f * u
            val phaseOffset = (period - (2f * period * march) % period) % period
            drawLine(
                color = Accent.lineStrong,
                start = stemBottom,
                end = stemTop,
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * u, 7f * u), phaseOffset),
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
            lap > 0f -> litHistory(geo, lap)
            else -> null
        }

        // Whole ring glows brighter on a 30+ streak.
        if (bright) {
            drawPath(paths.history, Accent.accent, alpha = 0.06f, style = line(14f * u))
            if (lit != null) {
                drawPath(lit, Accent.accent, alpha = 0.12f, style = line(16f * u))
                drawPath(lit, Accent.highlight, alpha = 0.18f, style = line(7f * u))
            }
        }

        // History: dim until the charge relights it in the accent colour.
        drawPath(paths.history, Accent.dim2, style = line(2.2f * u))
        if (lit != null) drawPath(lit, Accent.accent, style = line(2.4f * u))

        // GLOW / ECHO tier beats: brighter, with a glow once lit.
        for ((beat, path) in paths.glowBeats) {
            if (beat.endFraction <= lap + 1e-4f) {
                glowPath(path, Accent.highlight, Accent.accent, 2.4f * u, u, glowStrength = 1.4f)
            } else {
                drawPath(path, Accent.dim, alpha = 0.18f, style = line(6f * u))
            }
        }

        // Skipped beats: short ice-blue arcs.
        drawPath(paths.skipped, Accent.skipped, style = line(2.8f * u))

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
                style = Stroke(width = 1.4f * u),
            )
        }

        // Today, waiting: a dotted gap.
        val pending = paths.pending
        if (idle && pending != null) {
            drawPath(
                pending,
                Accent.lineStrong,
                style = Stroke(
                    width = 2f * u,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * u, 4f * u), 0f),
                ),
            )
        }

        // Today's beat: drawn at 6 o'clock and rotated into its slot so the landing stretches radially.
        if (run && today != null && tt > Timeline.TODAY_AT) {
            val drawP = Timeline.DRAW_TODAY.transform(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_DRAW_DUR))
            val scaleY = Timeline.land.at(Timeline.progress(tt, Timeline.TODAY_AT, Timeline.TODAY_LAND_DUR))
            val local = paths.todayLocal
            val path = if (drawP >= 1f && local != null) {
                local
            } else {
                polylinePath(today.localBeat.segment(0f, drawP))
            }
            val pivot = Offset(today.landingPivot.x, today.landingPivot.y)
            withTransform({
                rotate(today.rotationDegrees, ringCentre)
                scale(1f, scaleY, pivot)
            }) {
                glowPath(path, Accent.highlight3, Accent.highlight, 3f * u, u, glowStrength = 1.6f)
            }
        }

        // The charge lapping the history line.
        if (run && !geo.history.isEmpty && Timeline.active(tt, Timeline.LAP_AT, Timeline.LAP_DUR)) {
            val x = Timeline.LAP.transform(Timeline.progress(tt, Timeline.LAP_AT, Timeline.LAP_DUR))
            val seg = geo.history.segment(x, x + 0.02f)
            if (seg.size >= 4) glowPath(polylinePath(seg), Accent.highlight3, Accent.highlight, 3.4f * u, u, glowStrength = 1.8f)
        }

        // Flash of the whole ring as the beat lands.
        if (run && Timeline.active(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR)) {
            val a = Timeline.flash.at(Timeline.progress(tt, Timeline.FLASH_AT, Timeline.FLASH_DUR))
            glowPath(paths.full, Accent.highlight3, Accent.highlight, 3f * u, u, alpha = a, glowStrength = 1.4f)
        }

        // Settled: a soft light patrols the ring (7 s loop).
        if (settled && !reduced && !geo.full.isEmpty) {
            val pc = clock - Timeline.PATROL_DELAY
            if (pc >= 0f) {
                val x = -0.03f + Timeline.loop(pc, Timeline.PATROL_LOOP)
                val seg = geo.full.segment(x, x + 0.03f)
                if (seg.size >= 4) glowPath(polylinePath(seg), Accent.highlight2, Accent.highlight, 3f * u, u, alpha = 0.5f)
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
            drawCircle(Accent.highlight, radius = radius, center = ringCentre, alpha = 0.22f * a, style = Stroke(width = 16f * u))
            drawCircle(Accent.highlight2, radius = radius, center = ringCentre, alpha = a, style = Stroke(width = 2.5f * u))
        }
        if (Timeline.active(tt, Timeline.GIVE2_AT, Timeline.GIVE_DUR)) {
            val p = Timeline.progress(tt, Timeline.GIVE2_AT, Timeline.GIVE_DUR)
            val radius = (r - 0.75f * u) * Timeline.giveScale.at(p)
            val a = Timeline.giveAlpha.at(p).coerceIn(0f, 1f)
            drawCircle(Accent.accent, radius = radius, center = ringCentre, alpha = a, style = Stroke(width = 1.5f * u))
        }
    }

    // ---- idle: blinking dot in today's gap ----
    if (idle && today != null) {
        val a = if (reduced) 1f else Timeline.blink.at(Timeline.loop(clock, Timeline.BLINK_LOOP))
        drawCircle(Accent.text, radius = 4f * u, center = Offset(today.pendingDot.x, today.pendingDot.y), alpha = a)
    }

    // ---- settled: today's peak pulses lub-dub ----
    if (settled && today != null) {
        val p = if (reduced) 0.5f else Timeline.loop(clock, Timeline.PEAK_LOOP)
        val sc = Timeline.peakScale.at(p)
        val a = Timeline.peakAlpha.at(p).coerceIn(0f, 1f)
        drawCircle(
            Accent.highlight2,
            radius = 7f * u * sc,
            center = Offset(today.peak.x, today.peak.y),
            alpha = a,
            style = Stroke(width = 2f * u * sc),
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
