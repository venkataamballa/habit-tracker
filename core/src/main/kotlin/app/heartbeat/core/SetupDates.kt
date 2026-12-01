package app.heartbeat.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Start-date rules and conversions for the first-run date picker. Pure.
 * Material3's DatePicker works in UTC-midnight milliseconds; everything else uses [LocalDate].
 */
object SetupDates {
    /** Earliest start offered: the journey must still have at least its last day ahead of it. */
    fun earliestStart(today: LocalDate, journeyLength: Int = StatsCalculator.JOURNEY_DAYS): LocalDate =
        today.minusDays((journeyLength - 1).toLong())

    /** A start date may be any day from [earliestStart] up to today; never in the future. */
    fun isSelectable(date: LocalDate, today: LocalDate, journeyLength: Int = StatsCalculator.JOURNEY_DAYS): Boolean =
        !date.isAfter(today) && !date.isBefore(earliestStart(today, journeyLength))

    /** [date] as the picker's UTC-midnight milliseconds. */
    fun toPickerMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** The picker's UTC milliseconds back to a calendar date. */
    fun fromPickerMillis(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

    /** "Today", "Yesterday", or e.g. "Mon 23 Nov" (with the year when it differs from today's). */
    fun label(date: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> {
            val pattern = if (date.year == today.year) "EEE d MMM" else "d MMM yyyy"
            DateTimeFormatter.ofPattern(pattern, locale).format(date)
        }
    }
}
