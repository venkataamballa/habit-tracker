package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PulseEngineTest {
    private val start = LocalDate.of(2026, 1, 1)

    @Test fun sameDaySamePulse() {
        val a = PulseEngine.forDay(7L, start.plusDays(40))
        val b = PulseEngine.forDay(7L, start.plusDays(40))
        assertEquals(a, b)
    }

    @Test fun neverTheSameCharacterTwoDaysRunning() {
        for (habit in 1L..20L) {
            var prev: PulseCharacter? = null
            for (i in 0 until 400) {
                val p = PulseEngine.forDay(habit, start.plusDays(i.toLong()))
                assertNotEquals("habit $habit day $i", prev, p.character)
                prev = p.character
            }
        }
    }

    @Test fun samePairNeverWithinSevenDays() {
        for (habit in 1L..20L) {
            val list = (0 until 400).map { PulseEngine.forDay(habit, start.plusDays(it.toLong())) }
            for (i in list.indices) for (j in i + 1 until minOf(list.size, i + 7)) {
                val a = list[i]; val b = list[j]
                assertTrue("habit $habit days $i,$j", a.character != b.character || a.landing != b.landing)
            }
        }
    }

    @Test fun everyCharacterAndLandingShowsUp() {
        val list = (0 until 60).map { PulseEngine.forDay(3L, start.plusDays(it.toLong())) }
        assertEquals(PulseCharacter.entries.toSet(), list.map { it.character }.toSet())
        assertEquals(PulseLanding.entries.toSet(), list.map { it.landing }.toSet())
    }

    @Test fun slidingValuesStayInLimitsAndDriftSlowly() {
        var prev: PulseParams? = null
        for (i in 0 until 300) {
            val p = PulseEngine.forDay(11L, start.plusDays(i.toLong()))
            assertTrue(p.speed in 0.88f..1.12f)
            assertTrue(p.hueShift in -10f..10f)
            for (v in listOf(p.ease, p.swell, p.shiver, p.trail, p.sparks, p.bounce, p.answer)) assertTrue(v in 0f..1f)
            if (prev != null) assertTrue("day $i", kotlin.math.abs(p.trail - prev.trail) < 0.5f)
            prev = p
        }
    }

    @Test fun differentHabitsDiffer() {
        val a = (0 until 12).map { PulseEngine.forDay(1L, start.plusDays(it.toLong())).character }
        val b = (0 until 12).map { PulseEngine.forDay(2L, start.plusDays(it.toLong())).character }
        assertNotEquals(a, b)
    }
}
