package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class OrbitGeometryTest {
    private val start = LocalDate.of(2026, 11, 1)
    private val cx = 195f
    private val cy = 404f
    private val r = 130f
    private val a = 54f
    private val slot = 2 * PI / Heartbeat.RING_DAYS

    /** Builds a ring from a pattern: G = done, R = skipped; today is pending unless [todayLogged]. */
    private fun ring(pattern: String, todayLogged: Boolean = false, fixed: Set<Int> = emptySet()): List<Day> {
        val logs = ArrayList<BeatLog>()
        pattern.forEachIndexed { i, c -> if (c == 'G') logs += BeatLog(start.plusDays(i.toLong()), i in fixed) }
        val today = start.plusDays(pattern.length.toLong())
        if (todayLogged) logs += BeatLog(today)
        return Heartbeat.ring(Heartbeat.days(start, logs, today))
    }

    private fun geo(days: List<Day>) = OrbitGeometry(days, cx, cy, r, a)

    private fun dist(x: Float, y: Float) = hypot(x - cx, y - cy)

    /** Slot-angle of a point (0 = 6 o'clock, clockwise on screen). */
    private fun angle(x: Float, y: Float): Double {
        var t = atan2(-(x - cx).toDouble(), (y - cy).toDouble())
        if (t < -1e-9) t += 2 * PI
        return t
    }

    private fun maxRadius(p: Polyline): Float = (0 until p.count).maxOf { dist(p.x(it), p.y(it)) }

    @Test fun pointStartsAtSixOClockAndRunsClockwise() {
        val g = geo(ring(""))
        val p0 = g.point(0.0, r)
        assertEquals(cx, p0.x, 1e-3f)
        assertEquals(cy + r, p0.y, 1e-3f)
        val q = g.point(PI / 2, r)
        assertEquals(cx - r, q.x, 1e-3f) // 9 o'clock next: clockwise on screen
        assertEquals(cy, q.y, 1e-3f)
        assertEquals(g.stemTop, p0)
    }

    @Test fun emptyRingHasNothing() {
        val g = geo(emptyList())
        assertTrue(g.history.isEmpty)
        assertNull(g.today)
        assertTrue(g.full.isEmpty)
        assertNull(g.slotAt(cx, cy + r))
    }

    @Test fun dayOneIsOnlyTodaysPendingSlot() {
        val g = geo(ring(""))
        assertTrue(g.history.isEmpty)
        assertTrue(g.historyVisible.isEmpty())
        val t = g.today!!
        assertEquals(0, t.slot)
        assertFalse(t.logged)
        assertEquals(1, t.streakPosition)
        assertEquals(0.35f, t.height, 1e-4f)
        assertEquals(cx - r * sin(0.5 * slot).toFloat(), t.pendingDot.x, 1e-3f)
        assertEquals(cy + r * cos(0.5 * slot).toFloat(), t.pendingDot.y, 1e-3f)
        // Pending slot is a flat arc over 0.1..0.9 of the slot.
        val ps = t.pendingSlot
        assertEquals(0.1 * slot, angle(ps.x(0), ps.y(0)), 1e-4)
        assertEquals(0.9 * slot, angle(ps.x(ps.count - 1), ps.y(ps.count - 1)), 1e-4)
        for (i in 0 until ps.count) assertEquals(r, dist(ps.x(i), ps.y(i)), 1e-3f)
    }

    @Test fun historyIsContinuousAndCoversAllDaysButToday() {
        val g = geo(ring("GGRG"))
        val h = g.history
        assertEquals(cx, h.x(0), 1e-3f)
        assertEquals(cy + r, h.y(0), 1e-3f)
        val end = Pt(h.x(h.count - 1), h.y(h.count - 1))
        assertEquals(4 * slot, angle(end.x, end.y), 1e-4)
        assertEquals(r, dist(end.x, end.y), 1e-3f)
        // Today's beat starts exactly where history ends.
        val tb = g.today!!.beat
        assertEquals(end.x, tb.x(0), 1e-3f)
        assertEquals(end.y, tb.y(0), 1e-3f)
        // No jumps in the line: consecutive points are close (max one keypoint step).
        for (i in 1 until h.count) {
            assertTrue(hypot(h.x(i) - h.x(i - 1), h.y(i) - h.y(i - 1)) < a * 1.5f)
        }
    }

    @Test fun fullRingClosesAtThirtyDays() {
        val g = geo(ring("G".repeat(29), todayLogged = true))
        val f = g.full
        assertEquals(f.x(0), f.x(f.count - 1), 1e-2f)
        assertEquals(f.y(0), f.y(f.count - 1), 1e-2f)
        assertTrue(g.today!!.logged)
    }

    @Test fun ringUsesOnlyTheNewestThirtyDays() {
        val days = ring("G".repeat(40))
        val g = OrbitGeometry(Heartbeat.days(start, (0 until 40).map { BeatLog(start.plusDays(it.toLong())) }, start.plusDays(40)), cx, cy, r, a)
        assertEquals(30, g.days.size)
        assertEquals(29, g.today!!.slot)
        assertEquals(days.last().date, g.days.last().date)
    }

    @Test fun spikePeakIsRadiusPlusScaledAmplitude() {
        val g = geo(ring("GGGGGGGGG"))
        g.beats.forEach { b ->
            val expected = r + a * OrbitGeometry.visualHeight(b.day.height)
            assertEquals(expected, maxRadius(b.line), 1e-2f)
            assertEquals(expected, dist(b.peak.x, b.peak.y), 1e-2f)
            assertEquals((b.slot + 0.5) * slot, angle(b.peak.x, b.peak.y), 1e-4)
        }
        assertEquals(r + a * OrbitGeometry.visualHeight(0.35f), maxRadius(g.beats[0].line), 1e-2f)
        // The first beat of a streak is clearly a beat (more than half the full spike), growth still visible.
        assertTrue(OrbitGeometry.visualHeight(0.35f) > 0.6f && OrbitGeometry.visualHeight(0.35f) < OrbitGeometry.visualHeight(0.5f))
        assertEquals(r + a, maxRadius(g.beats[8].line), 1e-2f)
        // Today (pending) projects the 10th beat: full height.
        assertEquals(10, g.today!!.streakPosition)
        assertEquals(1f, g.today!!.height, 1e-4f)
    }

    @Test fun streakRestartsAfterMissForTodaysProjection() {
        val g = geo(ring("GGGGGR"))
        assertEquals(1, g.today!!.streakPosition)
        assertEquals(0.35f, g.today!!.height, 1e-4f)
        val g2 = geo(ring("GGRGG"))
        assertEquals(3, g2.today!!.streakPosition)
    }

    @Test fun skippedDaysAreShortArcsAndHiddenInHistory() {
        val g = geo(ring("GRG"))
        assertEquals(1, g.skipped.size)
        val s = g.skipped.single()
        assertEquals(1, s.slot)
        val l = s.line
        assertEquals((1 + 0.27) * slot, angle(l.x(0), l.y(0)), 1e-4)
        assertEquals((1 + 0.73) * slot, angle(l.x(l.count - 1), l.y(l.count - 1)), 1e-4)
        for (i in 0 until l.count) assertEquals(r, dist(l.x(i), l.y(i)), 1e-3f)

        assertEquals(2, g.historyVisible.size)
        val gapStart = g.history.pointAt(g.historyVisible[0].end)
        val gapEnd = g.history.pointAt(g.historyVisible[1].start)
        assertEquals((1 + 0.02) * slot, angle(gapStart.x, gapStart.y), 1e-3)
        assertEquals((1 + 0.98) * slot, angle(gapEnd.x, gapEnd.y), 1e-3)
        assertEquals(0f, g.historyVisible[0].start, 0f)
        assertEquals(1f, g.historyVisible[1].end, 0f)
    }

    @Test fun beatsKnowTheirPlaceAlongHistory() {
        val g = geo(ring("GGRG"))
        assertEquals(listOf(0, 1, 3), g.beats.map { it.slot })
        assertEquals(0f, g.beats[0].startFraction, 1e-6f)
        assertEquals(1f, g.beats.last().endFraction, 1e-6f)
        g.beats.zipWithNext().forEach { (p, n) -> assertTrue(p.endFraction <= n.startFraction) }
    }

    @Test fun echoTierUsesEchoShape() {
        val logs = (0 until 105).map { BeatLog(start.plusDays(it.toLong())) }
        val days = Heartbeat.ring(Heartbeat.days(start, logs, start.plusDays(105)))
        val g = geo(days)
        assertTrue(g.echoBeats.isNotEmpty())
        assertTrue(g.echoBeats.all { it.day.tier == Tier.ECHO })
        val e = g.echoBeats.first()
        // Two outward spikes above 0.5 amplitude: main (1.0) at 0.41 and echo (0.6) at 0.55.
        val l = e.line
        var spikes = 0
        for (i in 1 until l.count - 1) {
            val d0 = dist(l.x(i - 1), l.y(i - 1)); val d1 = dist(l.x(i), l.y(i)); val d2 = dist(l.x(i + 1), l.y(i + 1))
            if (d1 > d0 && d1 > d2 && d1 > r + a * 0.5f) spikes++
        }
        assertEquals(2, spikes)
        assertEquals((e.slot + 0.41) * slot, angle(e.peak.x, e.peak.y), 1e-4)
        // A building-tier beat has one.
        val g2 = geo(ring("GG"))
        assertTrue(g2.echoBeats.isEmpty())
        assertEquals(Tier.ECHO, g.today!!.tier)
    }

    @Test fun milestoneMarkersAndFixedDots() {
        val g = geo(ring("GGGGGGGGGR", fixed = setOf(2)))
        assertEquals(1, g.milestones.size)
        val m = g.milestones.single()
        assertEquals(7, m.value)
        assertEquals(6, m.slot)
        assertTrue(dist(m.at.x, m.at.y) > r + a * OrbitGeometry.visualHeight(g.beats[6].day.height))
        assertEquals(1, g.fixedDots.size)
        val d = g.fixedDots.single()
        assertEquals(2, d.slot)
        assertTrue(dist(d.at.x, d.at.y) < r)
    }

    @Test fun todaysLocalBeatRotatesIntoPlace() {
        val g = geo(ring("GGGRGG", todayLogged = true))
        val t = g.today!!
        assertEquals(t.beat.count, t.localBeat.count)
        val rad = Math.toRadians(t.rotationDegrees.toDouble())
        for (i in 0 until t.beat.count) {
            // Clockwise on screen (y down) = standard rotation matrix with positive angle.
            val dx = t.localBeat.x(i) - cx; val dy = t.localBeat.y(i) - cy
            val x = cx + dx * cos(rad) - dy * sin(rad)
            val y = cy + dx * sin(rad) + dy * cos(rad)
            assertEquals(t.beat.x(i).toDouble(), x, 1e-2)
            assertEquals(t.beat.y(i).toDouble(), y, 1e-2)
        }
        // Local beat is centred on 6 o'clock: its peak points straight down.
        val peakLocal = (0 until t.localBeat.count).maxBy { t.localBeat.y(it) }
        assertEquals(cx, t.localBeat.x(peakLocal), 1e-3f)
        assertEquals(cx, t.landingPivot.x, 0f)
        assertEquals(r + a * OrbitGeometry.visualHeight(t.height), dist(t.peak.x, t.peak.y), 1e-2f)
    }

    @Test fun slotAtHitsGenerouslyAndOnlyRealSlots() {
        val g = geo(ring("GRGG"))
        val mid = g.skipped.single().mid
        assertEquals(1, g.slotAt(mid.x, mid.y))
        // 20 px inside the ring still hits.
        val inside = g.point(1.5 * slot, r - 20f)
        assertEquals(1, g.slotAt(inside.x, inside.y))
        // Centre and far outside miss.
        assertNull(g.slotAt(cx, cy))
        val far = g.point(1.5 * slot, r + a + 60f)
        assertNull(g.slotAt(far.x, far.y))
        // A slot with no day yet misses.
        val empty = g.point(10.5 * slot, r)
        assertNull(g.slotAt(empty.x, empty.y))
        // Today is slot 4.
        val t = g.today!!.pendingDot
        assertEquals(4, g.slotAt(t.x, t.y))
    }

    @Test fun skippedSlotAtForgivesNeighbours() {
        val g = geo(ring("GRGG"))
        val nearPrev = g.point(0.8 * slot, r)
        assertEquals(1, g.skippedSlotAt(nearPrev.x, nearPrev.y))
        val nearNext = g.point(2.2 * slot, r)
        assertEquals(1, g.skippedSlotAt(nearNext.x, nearNext.y))
        val beatMid = g.point(2.5 * slot, r)
        assertNull(g.skippedSlotAt(beatMid.x, beatMid.y))
    }

    @Test fun polylineLengthSegmentAndPointAt() {
        val p = Polyline(floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f))
        assertEquals(20f, p.length, 1e-5f)
        assertEquals(Pt(5f, 0f), p.pointAt(0.25f))
        assertEquals(Pt(10f, 5f), p.pointAt(0.75f))
        assertEquals(Pt(10f, 10f), p.pointAt(2f))
        val s = p.segment(0.25f, 0.75f)
        assertTrue(s.contentEquals(floatArrayOf(5f, 0f, 10f, 0f, 10f, 5f)))
        assertEquals(0, p.segment(0.6f, 0.6f).size)
        assertEquals(0, p.segment(1.1f, 1.5f).size)
        assertTrue(p.segment(-1f, 2f).contentEquals(p.points))
        assertEquals(0.5f, p.fractionAt(1), 1e-6f)
        val c = Polyline.concat(Polyline(floatArrayOf(0f, 0f, 1f, 0f)), Polyline(floatArrayOf(1f, 0f, 1f, 1f)))
        assertEquals(3, c.count)
        // segmentInto matches segment and allocates into the caller's buffer.
        val buf = FloatArray(p.points.size + 4)
        val n = p.segmentInto(0.25f, 0.75f, buf)
        assertTrue(buf.copyOf(n).contentEquals(s))
        assertEquals(0, p.segmentInto(0.5f, 0.4f, buf))
        assertEquals(4, p.segmentInto(0.5f, 0.5f + 1e-7f, buf))
    }

    @Test fun skippedSlotAtDoesNotWrapOnAPartialRing() {
        // Slot 0 skipped, ring of 5 days: a tap late in slot 4 (today) must not reach slot 0.
        val g = geo(ring("RGGG"))
        val late = g.point(4.9 * slot, r)
        assertNull(g.skippedSlotAt(late.x, late.y))
        val early = g.point(0.1 * slot, r)
        assertEquals(0, g.skippedSlotAt(early.x, early.y))
    }

    @Test fun keypointsMatchBrief() {
        assertEquals(10, OrbitGeometry.BEAT_K.size)
        assertEquals(13, OrbitGeometry.ECHO_K.size)
        assertEquals(1f to 0f, OrbitGeometry.BEAT_K.last())
        assertEquals(1f to 0f, OrbitGeometry.ECHO_K.last())
        assertNotNull(OrbitGeometry.BEAT_K.find { it == 0.5f to 1f })
        assertNotNull(OrbitGeometry.ECHO_K.find { it == 0.41f to 1f })
    }

    // ---- beatScale ----

    @Test fun beatScaleShrinksSpikesButKeepsThemVisibleAndGrowing() {
        val days = ring("GGGGGGGGG")
        val g = OrbitGeometry(days, cx, cy, r, a, beatScale = 0.25f)
        assertEquals(0.25f, g.beatScale, 0f)
        val peaks = g.beats.map { dist(it.peak.x, it.peak.y) - r }
        // Never below the floor, never above the scaled full height, and non-decreasing along the streak.
        peaks.forEach { assertTrue(it >= a * OrbitGeometry.MIN_SPIKE - 1e-3f && it <= a * 0.25f + 1e-3f) }
        peaks.zipWithNext().forEach { (p, n) -> assertTrue(n >= p - 1e-3f) }
        assertEquals(a * 0.25f, peaks.last(), 1e-2f)
        // Line peaks match the reported peaks.
        g.beats.forEach { assertEquals(dist(it.peak.x, it.peak.y), maxRadius(it.line), 1e-2f) }
    }

    @Test fun lowBeatScaleDropsTheWigglesSoSpikesReadCleanly() {
        val g = OrbitGeometry(ring("GGGGGGGGG"), cx, cy, r, a, beatScale = 0.25f)
        for (b in g.beats) {
            val l = b.line
            for (i in 0 until l.count) {
                val d = dist(l.x(i), l.y(i))
                // Either on the ring or on the way up to the single spike: no dips inside the ring.
                assertTrue(d >= r - 1e-2f)
            }
        }
        // At full scale the dips are there.
        val full = geo(ring("GGGGGGGGG"))
        assertTrue((0 until full.beats[8].line.count).any { dist(full.beats[8].line.x(it), full.beats[8].line.y(it)) < r - 1f })
    }

    @Test fun beatScaleIsClampedAndAppliesToTodayAndEcho() {
        assertEquals(0.25f, OrbitGeometry(ring("G"), cx, cy, r, a, beatScale = 0.01f).beatScale, 0f)
        assertEquals(1f, OrbitGeometry(ring("G"), cx, cy, r, a, beatScale = 3f).beatScale, 0f)
        assertEquals(1f, OrbitGeometry(ring("G"), cx, cy, r, a, beatScale = Float.NaN).beatScale, 0f)
        val g = OrbitGeometry(ring("G".repeat(20)), cx, cy, r, a, beatScale = 0.5f)
        val t = g.today!!
        assertEquals(r + a * 0.5f, dist(t.peak.x, t.peak.y), 1e-2f)
        assertEquals(r + a * 0.5f, maxRadius(t.beat), 1e-2f)
        val logs = (0 until 105).map { BeatLog(start.plusDays(it.toLong())) }
        val echo = OrbitGeometry(Heartbeat.ring(Heartbeat.days(start, logs, start.plusDays(105))), cx, cy, r, a, beatScale = 0.5f)
        assertEquals(r + a * 0.5f, maxRadius(echo.echoBeats.first().line), 1e-2f)
    }

    @Test fun hitTestStaysGenerousAtLowBeatScale() {
        val g = OrbitGeometry(ring("GRGG"), cx, cy, r, a, beatScale = 0.25f)
        val inside = g.point(1.5 * slot, r - 20f)
        assertEquals(1, g.slotAt(inside.x, inside.y))
        val justOut = g.point(1.5 * slot, r + a * 0.25f + 15f)
        assertEquals(1, g.slotAt(justOut.x, justOut.y))
        assertEquals(1, g.skippedSlotAt(justOut.x, justOut.y))
        val far = g.point(1.5 * slot, r + a + 10f)
        assertNull(g.slotAt(far.x, far.y))
    }

    // ---- day 1: upcoming track and resting pulse ----

    @Test fun dayOneShowsTheWholeRingTrackAndARestingPulse() {
        val g = geo(ring(""))
        val up = g.upcoming
        assertFalse(up.isEmpty)
        assertEquals(1 * slot, angle(up.x(0), up.y(0)), 1e-4)
        // Ends back at 6 o'clock (angle 2π, which reads as 0).
        val endAngle = angle(up.x(up.count - 1), up.y(up.count - 1))
        assertTrue(endAngle < 1e-3 || endAngle > 2 * PI - 1e-3)
        for (i in 0 until up.count) assertEquals(r, dist(up.x(i), up.y(i)), 1e-3f)
        assertEquals(29, g.upcomingDots.size)
        assertEquals(1.5 * slot, angle(g.upcomingDots.first().x, g.upcomingDots.first().y), 1e-4)
        // Upcoming slots are not days: no hit, no skipped arcs.
        assertTrue(g.skipped.isEmpty())
        val p = g.upcomingDots[5]
        assertNull(g.slotAt(p.x, p.y))

        val rp = g.resting!!
        assertEquals(Math.toDegrees(29.5 * slot), rp.fromDegrees.toDouble(), 1e-3)
        assertEquals(g.today!!.rotationDegrees, rp.toDegrees, 0f)
        assertTrue(rp.fromDegrees > rp.toDegrees)
        // A small, low blip centred on 6 o'clock.
        val l = rp.localBlip
        val top = (0 until l.count).maxBy { l.y(it) }
        assertEquals(cx, l.x(top), 1e-3f)
        assertEquals(r + rp.height, dist(l.x(top), l.y(top)), 1e-2f)
        assertTrue(rp.height < a * 0.2f)
    }

    @Test fun upcomingTrackShrinksAndDisappearsWhenTheRingCloses() {
        val g = geo(ring("GGGG"))
        assertEquals(25, g.upcomingDots.size)
        assertEquals(5 * slot, angle(g.upcoming.x(0), g.upcoming.y(0)), 1e-4)
        assertNotNull(g.resting)
        val full = geo(ring("G".repeat(29)))
        assertTrue(full.upcoming.isEmpty)
        assertTrue(full.upcomingDots.isEmpty())
        assertNull(full.resting)
    }

    @Test fun noRestingPulseOnceTodayIsLogged() {
        val g = geo(ring("", todayLogged = true))
        assertNull(g.resting)
        assertEquals(29, g.upcomingDots.size) // the track stays
        assertNull(geo(emptyList()).resting)
        assertTrue(geo(emptyList()).upcoming.isEmpty)
    }

    // ---- the heart: revived days and flatline ----

    /** 7 beats earn a CPR; day 7 is missed and revived; [rest] follows; today pending unless [todayLogged]. */
    private fun revivedRing(rest: String = "", todayLogged: Boolean = false): List<Day> {
        val pattern = "GGGGGGGR$rest"
        val logs = ArrayList<BeatLog>()
        pattern.forEachIndexed { i, c -> if (c == 'G') logs += BeatLog(start.plusDays(i.toLong())) }
        val today = start.plusDays(pattern.length.toLong())
        if (todayLogged) logs += BeatLog(today)
        return Heartbeat.ring(Heartbeat.days(start, logs, today, revived = setOf(start.plusDays(7))))
    }

    @Test fun revivedDayIsASmallBeatOnAContinuousLine() {
        val days = revivedRing("G")
        assertEquals(DayKind.REVIVED, days[7].kind)
        val g = geo(days)
        assertTrue(g.beats.none { it.slot == 7 })
        assertTrue(g.skipped.isEmpty())
        val rv = g.revived.single()
        assertEquals(7, rv.slot)
        assertEquals(r + a * OrbitGeometry.visualHeight(Heartbeat.REVIVED_HEIGHT), maxRadius(rv.line), 1e-2f)
        assertEquals(r + a * OrbitGeometry.visualHeight(Heartbeat.REVIVED_HEIGHT), dist(rv.peak.x, rv.peak.y), 1e-2f)
        // No gap in the history line: one visible range covers it all.
        assertEquals(listOf(FracRange(0f, 1f)), g.historyVisible)
        assertTrue(rv.startFraction > 0f && rv.endFraction > rv.startFraction)
        // The shock mark sits just beyond the peak.
        val m = g.shockMarks.single()
        assertEquals(7, m.slot)
        assertTrue(dist(m.at.x, m.at.y) > dist(rv.peak.x, rv.peak.y))
    }

    @Test fun revivedDayBridgesTodaysProjectedBeat() {
        // Directly after a revived day, and one beat later: projection matches the beat after logging.
        for (rest in listOf("", "G", "GG")) {
            val g = geo(revivedRing(rest))
            val after = revivedRing(rest, todayLogged = true).last()
            assertEquals(after.streakPosition, g.today!!.streakPosition)
            assertEquals(after.height, g.today!!.height, 0f)
        }
        assertEquals(8, geo(revivedRing()).today!!.streakPosition)
    }

    @Test fun flatlineLeadRunsFromYesterdaysMissIntoTodaysSlot() {
        val g = geo(ring("GGR"))
        val fl = g.flatlineLead!!
        assertEquals((2 + 0.27) * slot, angle(fl.x(0), fl.y(0)), 1e-4)
        assertEquals((3 + 0.1) * slot, angle(fl.x(fl.count - 1), fl.y(fl.count - 1)), 1e-4)
        for (i in 0 until fl.count) assertEquals(r, dist(fl.x(i), fl.y(i)), 1e-3f)
        assertNull(geo(ring("GGR", todayLogged = true)).flatlineLead)
        assertNull(geo(ring("GRG")).flatlineLead)
        assertNull(geo(ring("")).flatlineLead)
        assertNull(geo(revivedRing()).flatlineLead) // revived yesterday: waiting, not flatlined
    }
}
