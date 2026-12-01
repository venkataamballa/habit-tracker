package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/**
 * Tester 2 (Orbit review). [fuzz] is a passing robustness check of OrbitGeometry; the other test documents
 * a finding and is expected to FAIL until it is fixed.
 */
class Tester2OrbitFindingsTest {
    private val start = LocalDate.of(2026, 1, 1)

    /** 3000 random journeys: no crash, ordered ranges, today's projected beat equals the beat after logging. */
    @Test fun fuzz() {
        val rnd = Random(7)
        repeat(3000) {
            val len = rnd.nextInt(0, 140)
            val today = start.plusDays(len.toLong())
            val logs = ArrayList<BeatLog>()
            for (i in 0..len) if (rnd.nextDouble() < 0.8) logs += BeatLog(start.plusDays(i.toLong()), rnd.nextDouble() < 0.1 && i < len)
            val g = OrbitGeometry(Heartbeat.ring(Heartbeat.days(start, logs, today)), 195f, 404f, 130f, 54f)
            var prev = 0f
            for (r in g.historyVisible) {
                assertTrue(r.start >= prev - 1e-6f && r.end > r.start && r.end <= 1f)
                prev = r.end
            }
            for (b in g.beats) assertTrue("$b", b.endFraction > b.startFraction)
            val t = g.today!!
            if (!g.history.isEmpty) {
                val n = g.history.count - 1
                assertEquals(g.history.x(n), t.beat.x(0), 1e-3f)
                assertEquals(g.history.y(n), t.beat.y(0), 1e-3f)
            }
            if (!t.logged) {
                val after = Heartbeat.days(start, logs + BeatLog(today), today)
                assertEquals(after.last().streakPosition, t.streakPosition)
                assertEquals(after.last().height, t.height, 0f)
                assertEquals(after.last().tier, t.tier)
                val g2 = OrbitGeometry(Heartbeat.ring(after), 195f, 404f, 130f, 54f)
                assertEquals(g2.today!!.peak, t.peak)
            }
            repeat(50) {
                val x = rnd.nextFloat() * 390
                val y = rnd.nextFloat() * 844
                g.slotAt(x, y)
                g.skippedSlotAt(x, y)
                val a = rnd.nextFloat() * 1.4f - 0.2f
                assertTrue(g.full.segment(a, a + rnd.nextFloat() * 0.1f).size % 2 == 0)
                g.history.segment(a, a + 0.02f)
            }
        }
    }

    /**
     * FINDING (nit): skippedSlotAt's doc says a tap in the outer third of a neighbouring slot also hits the
     * skipped day next to it. On a full ring slot 29 (today) and slot 0 meet at 6 o'clock, but the
     * neighbour check does not wrap (k + 1 == 30 is dropped), so slot 0 loses that forgiveness on one side.
     */
    @Test fun skippedSlotAt_wrapsAcrossSixOClockOnAFullRing() {
        val logs = (1 until 29).map { BeatLog(start.plusDays(it.toLong())) }
        val ring = Heartbeat.ring(Heartbeat.days(start, logs, start.plusDays(29)))
        assertEquals(30, ring.size)
        assertEquals(DayKind.SKIPPED, ring[0].kind)
        val g = OrbitGeometry(ring, 195f, 404f, 130f, 54f)
        val inSlot0 = g.point(0.1 * g.slotAngle, 130f)
        assertEquals(0, g.skippedSlotAt(inSlot0.x, inSlot0.y))
        val inSlot29 = g.point(29.9 * g.slotAngle, 130f) // same distance from the 6 o'clock seam
        assertEquals(0, g.skippedSlotAt(inSlot29.x, inSlot29.y))
    }
}
