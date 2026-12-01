package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.hypot

class MiniRingTest {
    private val start = LocalDate.of(2026, 11, 1)

    @Test fun firstSlotStartsAtSixOClockAndRunsClockwise() {
        val p0 = MiniRing.point(100f, 100f, 0.0, 50f)
        assertEquals(100f, p0.first, 1e-3f)
        assertEquals(150f, p0.second, 1e-3f) // bottom (y down)
        val quarter = MiniRing.point(100f, 100f, Math.PI / 2, 50f)
        assertEquals(50f, quarter.first, 1e-3f) // then 9 o'clock: clockwise on screen
    }

    @Test fun kindsMapToStrokesAndPendingDot() {
        // day0 beat, day1 skipped, day2 beat, day3 today pending
        val logs = listOf(BeatLog(start), BeatLog(start.plusDays(2)))
        val ring = Heartbeat.ring(Heartbeat.days(start, logs, start.plusDays(3)))
        val g = MiniRing.build(ring, size = 200f, radius = 60f, amplitude = 30f)
        assertEquals(
            listOf(MiniRing.Kind.BEAT, MiniRing.Kind.SKIPPED, MiniRing.Kind.BEAT, MiniRing.Kind.PENDING_SLOT),
            g.strokes.map { it.kind },
        )
        assertNotNull(g.pendingDot)
        g.strokes.forEach { assertTrue(it.points.size >= 4 && it.points.size % 2 == 0) }
    }

    @Test fun spikePeakReachesRadiusPlusScaledAmplitude() {
        val ring = Heartbeat.ring(Heartbeat.days(start, listOf(BeatLog(start)), start))
        val g = MiniRing.build(ring, size = 200f, radius = 60f, amplitude = 30f)
        assertNull(g.pendingDot)
        val pts = g.strokes.single().points
        var maxR = 0f
        for (i in pts.indices step 2) maxR = maxOf(maxR, hypot(pts[i] - 100f, pts[i + 1] - 100f))
        assertEquals(60f + 30f * Heartbeat.beatHeight(1), maxR, 1e-2f)
        assertTrue(maxR <= 100f) // stays inside the bitmap
    }

    @Test fun onlyTheLastSlotsAreUsed() {
        val today = start.plusDays(44)
        val logs = (0..44).map { BeatLog(start.plusDays(it.toLong())) }
        val g = MiniRing.build(Heartbeat.days(start, logs, today), 200f, 60f, 30f)
        assertEquals(Heartbeat.RING_DAYS, g.strokes.size)
        assertEquals(Heartbeat.RING_DAYS - 1, g.strokes.last().dayIndex)
    }
}
