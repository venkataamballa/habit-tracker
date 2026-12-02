package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatScaleTest {
    @Test fun clampsIntoRangeAndRecoversFromCorruptValues() {
        assertEquals(0.25f, BeatScale.clamp(0f), 0f)
        assertEquals(1f, BeatScale.clamp(3f), 0f)
        assertEquals(0.6f, BeatScale.clamp(0.6f), 0f)
        assertEquals(BeatScale.DEFAULT, BeatScale.clamp(Float.NaN), 0f)
        assertEquals(BeatScale.DEFAULT, BeatScale.clamp(Float.POSITIVE_INFINITY), 0f)
    }

    @Test fun labels() {
        assertEquals("100%", BeatScale.label(1f))
        assertEquals("25%", BeatScale.label(0.1f))
        assertEquals("60%", BeatScale.label(0.6f))
    }

    @Test fun previewPeakScalesWithStrength() {
        val full = BeatScale.previewPoints(100f, 50f, 1f)
        val soft = BeatScale.previewPoints(100f, 50f, 0.5f)
        assertEquals(22, full.size)
        // Starts and ends on the baseline at the box edges.
        assertEquals(0f, full[0], 0f); assertEquals(35f, full[1], 1e-4f)
        assertEquals(100f, full[full.size - 2], 1e-4f); assertEquals(35f, full[full.size - 1], 1e-4f)
        val peakFull = (1 until full.size step 2).minOf { full[it] }
        val peakSoft = (1 until soft.size step 2).minOf { soft[it] }
        assertEquals(0f, peakFull, 1e-4f) // full strength reaches the top
        assertEquals(17.5f, peakSoft, 1e-4f)
        // Dips stay inside the box.
        assertTrue((1 until full.size step 2).all { full[it] in 0f..50f })
    }
}
