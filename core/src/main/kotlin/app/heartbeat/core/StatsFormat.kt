package app.heartbeat.core

import java.time.DayOfWeek
import kotlin.math.max

/** One bar of the "done by weekday" chart. */
data class WeekdayBar(
    val day: DayOfWeek,
    /** One-letter label, Mon..Sun = M T W T F S S. */
    val label: String,
    /** done / total for that weekday, 0..1. */
    val rate: Float,
    /** Bar height as a fraction of the chart height, 0..1. Weekdays with data never go below [StatsFormat.MIN_BAR]. */
    val height: Float,
    /** False until that weekday has been counted at least once (drawn as an empty stub). */
    val hasData: Boolean,
    /** True for the weekday(s) with the best rate (drawn in the accent colour). */
    val best: Boolean,
)

/** Formatting and chart normalisation for the Stats screen and the widget. Pure. */
object StatsFormat {
    /** Smallest visible bar for a weekday that has data, so 0% still reads as "counted". */
    const val MIN_BAR = 0.06f

    private val LETTERS = mapOf(
        DayOfWeek.MONDAY to "M", DayOfWeek.TUESDAY to "T", DayOfWeek.WEDNESDAY to "W",
        DayOfWeek.THURSDAY to "T", DayOfWeek.FRIDAY to "F", DayOfWeek.SATURDAY to "S", DayOfWeek.SUNDAY to "S",
    )

    /**
     * Whole percent, computed from integers so float error can never round 29/100 to 28%.
     * Rounds down, except that anything above 0 shows at least 1% and only a perfect record shows 100%.
     * Returns "–" when nothing has been counted yet.
     */
    fun percent(done: Int, total: Int): String {
        if (total <= 0) return "–"
        val d = done.coerceIn(0, total)
        val p = when {
            d == 0 -> 0
            d == total -> 100
            else -> ((d * 100L) / total).toInt().coerceIn(1, 99)
        }
        return "$p%"
    }

    /** Hit rate of [stats] as "87%" (see [percent]). */
    fun hitRate(stats: Stats): String = percent(stats.totalBeats, stats.countedDays)

    /** "1 day", "0 days", "12 days". */
    fun days(n: Int): String = if (n == 1) "1 day" else "$n days"

    /** "1 beat", "12 beats". */
    fun beats(n: Int): String = if (n == 1) "1 beat" else "$n beats"

    /**
     * Seven bars, Monday first. Heights are the weekday's own rate (honest, 100% = full height),
     * floored at [MIN_BAR] for weekdays with data; weekdays without data have height 0.
     */
    fun weekdayBars(byWeekday: Map<DayOfWeek, WeekdayStat>): List<WeekdayBar> {
        val bestRate = DayOfWeek.values()
            .mapNotNull { byWeekday[it]?.takeIf { s -> s.total > 0 }?.rate }
            .maxOrNull()
        return DayOfWeek.values().map { dow ->
            val s = byWeekday[dow] ?: WeekdayStat(0, 0)
            val has = s.total > 0
            val rate = s.rate.coerceIn(0f, 1f)
            WeekdayBar(
                day = dow,
                label = LETTERS.getValue(dow),
                rate = rate,
                height = if (has) max(MIN_BAR, rate) else 0f,
                hasData = has,
                best = has && bestRate != null && bestRate > 0f && rate == bestRate,
            )
        }
    }
}
