package app.heartbeat.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

/** Tester 3: failing tests that pin user-visible bugs found in review. */
class Tester3FindingsTest {

    /**
     * First run lets the user pick SetupDates.earliestStart (today - 364). That is "Day 365 of 365" on
     * the very first day, and from the next day on the Orbit/Stats header reads "Day 366 of 365",
     * "Day 400 of 365", ... because dayNumber is never capped at journeyLength.
     */
    @Test
    fun dayNumberNeverExceedsJourneyLength_afterPickingEarliestStart() {
        val firstRunDay = LocalDate.of(2026, 12, 1)
        val start = SetupDates.earliestStart(firstRunDay)
        val tomorrow = firstRunDay.plusDays(1)
        val stats = Journey.snapshot(start, emptyList(), tomorrow).stats
        assertTrue(
            stats.dayNumber <= stats.journeyLength,
            "Header would read \"Day ${stats.dayNumber} of ${stats.journeyLength}\"",
        )
    }
}
