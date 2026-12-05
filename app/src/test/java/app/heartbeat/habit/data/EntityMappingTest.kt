package app.heartbeat.habit.data

import app.heartbeat.core.BeatLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class EntityMappingTest {
    @Test
    fun habitRoundTripsThroughEntity() {
        val habit = Habit("Read 10 pages", LocalDate.of(2026, 11, 14), LocalTime.of(20, 30))
        val entity = habit.toEntity()
        assertEquals(HabitEntity.SINGLE_ID, entity.id)
        assertEquals(LocalDate.of(2026, 11, 14).toEpochDay(), entity.startDate)
        assertEquals(20 * 60 + 30, entity.reminderMinutes)
        assertEquals(habit, entity.toHabit())
    }

    @Test
    fun habitWithoutReminder() {
        val habit = Habit("Walk", LocalDate.of(2026, 1, 1), null)
        assertNull(habit.toEntity().reminderMinutes)
        assertEquals(habit, habit.toEntity().toHabit())
    }

    @Test
    fun beatLogMapping() {
        val d = LocalDate.of(2026, 2, 3)
        assertEquals(BeatLog(d, fixedLater = true, source = "backfill"), BeatLogEntity(d.toEpochDay(), true, "backfill").toBeatLog())
        // Version-1 rows have no source: they read back as a plain tap.
        assertEquals(BeatLog(d, fixedLater = false), BeatLogEntity(d.toEpochDay(), false).toBeatLog())
    }
}
