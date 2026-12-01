package app.heartbeat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class SetupDatesTest {
    private val today = LocalDate.of(2026, 12, 1)

    @Test fun futureDatesAreNotSelectable() {
        assertTrue(SetupDates.isSelectable(today, today))
        assertTrue(SetupDates.isSelectable(today.minusDays(10), today))
        assertFalse(SetupDates.isSelectable(today.plusDays(1), today))
    }

    @Test fun startMustLeaveTheLastJourneyDayAhead() {
        val earliest = SetupDates.earliestStart(today)
        assertEquals(today.minusDays(364), earliest)
        assertTrue(SetupDates.isSelectable(earliest, today))
        assertFalse(SetupDates.isSelectable(earliest.minusDays(1), today))
    }

    @Test fun pickerMillisRoundTripInUtc() {
        val millis = SetupDates.toPickerMillis(today)
        assertEquals(1_796_083_200_000L, millis)
        assertEquals(today, SetupDates.fromPickerMillis(millis))
        // Any time during that UTC day maps to the same date.
        assertEquals(today, SetupDates.fromPickerMillis(millis + 86_399_999L))
    }

    @Test fun labels() {
        assertEquals("Today", SetupDates.label(today, today))
        assertEquals("Yesterday", SetupDates.label(today.minusDays(1), today))
        assertEquals("Mon 23 Nov", SetupDates.label(LocalDate.of(2026, 11, 23), today, Locale.UK))
        assertEquals("20 Dec 2025", SetupDates.label(LocalDate.of(2025, 12, 20), today, Locale.UK))
    }
}
