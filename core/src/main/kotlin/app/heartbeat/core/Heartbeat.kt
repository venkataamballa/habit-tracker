package app.heartbeat.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

/**
 * One logged day. [fixedLater] is true when a missed day was marked done afterwards.
 * [source] says how it was logged: "tap", a ritual key ("pluck", "breathe", ...), "notification", "widget",
 * "backfill" or "dev". Rituals read it (Recovering starts after a Breathe or Lantern beat).
 */
data class BeatLog(val date: LocalDate, val fixedLater: Boolean = false, val source: String = SOURCE_TAP) {
    companion object {
        const val SOURCE_TAP = "tap"
        const val SOURCE_BACKFILL = "backfill"
        const val SOURCE_NOTIFICATION = "notification"
        const val SOURCE_WIDGET = "widget"

        /** "I did the small version": counts like any beat, drawn shorter. */
        const val SOURCE_SMALL = "small"
    }
}

/** How a single day is drawn. */
enum class DayKind {
    /** Logged: a spike pointing out of the ring. */
    BEAT,

    /** A past day with no log: a short flat ice-blue arc. */
    SKIPPED,

    /** Today, not logged yet: a dotted gap with a blinking dot. */
    PENDING,

    /**
     * A missed past day saved with a CPR (see [HeartRules]). NOT a done day: excluded from total beats and
     * from the hit-rate numerator, but counted as a day. It BRIDGES the streak: the streak continues through
     * it without adding to it, so the next beat's position (and height) is the previous beat's + 1.
     * Drawn as a small beat ([Heartbeat.REVIVED_HEIGHT]) in the CPR colour.
     */
    REVIVED,

    /**
     * A paused day (Paused days / "I was unwell"): not a miss. Like [REVIVED] it bridges the streak without
     * adding to it, and it is left out of the hit rate.
     */
    PAUSED,
}

/** Long-streak stage of a single beat, by its position in its streak. */
enum class Tier {
    /** Positions 1..7: the beat grows taller each day. */
    BUILDING,

    /** Positions 8..29: full height. */
    FULL,

    /** Positions 30..99: brighter, glowing. */
    GLOW,

    /** Position 100+: a second, smaller echo spike. */
    ECHO,
}

data class Day(
    val date: LocalDate,
    val kind: DayKind,
    /** 1-based position of this beat inside its streak; 0 for skipped / pending / revived days. */
    val streakPosition: Int,
    /** Spike height as a fraction of full height (0 for skipped / pending; [Heartbeat.REVIVED_HEIGHT] for revived). */
    val height: Float,
    val tier: Tier?,
    val fixedLater: Boolean,
    /** Non-null on the 7th, 30th and every 100th beat of a streak. */
    val milestone: Int?,
)

object Heartbeat {
    /** Days shown on the Orbit ring. */
    const val RING_DAYS = 30

    /** Spike height of a revived day: the smallest beat. */
    const val REVIVED_HEIGHT = 0.35f

    /** A small-version beat is drawn at this share of its normal height. */
    const val SMALL_SCALE = 0.55f

    /** Beat height grows over the first 7 beats of a streak, then caps at full height. */
    fun beatHeight(streakPosition: Int): Float {
        if (streakPosition <= 0) return 0f
        return min(1f, 0.35f + 0.093f * (min(streakPosition, 8) - 1))
    }

    fun tier(streakPosition: Int): Tier? = when {
        streakPosition <= 0 -> null
        streakPosition <= 7 -> Tier.BUILDING
        streakPosition < 30 -> Tier.FULL
        streakPosition < 100 -> Tier.GLOW
        else -> Tier.ECHO
    }

    fun milestone(streakPosition: Int): Int? = when {
        streakPosition == 7 || streakPosition == 30 -> streakPosition
        streakPosition >= 100 && streakPosition % 100 == 0 -> streakPosition
        else -> null
    }

    /**
     * Every day of the journey from [start] to [today] inclusive, oldest first.
     * Logs outside that range are ignored. If [today] is before [start] the list is empty.
     *
     * [revived]: dates saved with a CPR. Walking the journey in order, a CPR is earned at every
     * [HeartRules.CPR_EVERY]th streak position (bank capped at [HeartRules.MAX_CPR]) and spent by each revived
     * day. A revived date is honoured only if it is an unlogged past day and a CPR is banked at that point;
     * otherwise it stays SKIPPED. A logged date is always a BEAT (no CPR spent); today is never revived.
     */
    fun days(
        start: LocalDate,
        logs: Collection<BeatLog>,
        today: LocalDate,
        revived: Set<LocalDate> = emptySet(),
        paused: Set<LocalDate> = emptySet(),
    ): List<Day> {
        if (today.isBefore(start)) return emptyList()
        val byDate = logs.associateBy { it.date }
        val out = ArrayList<Day>()
        var pos = 0
        var bank = 0
        var d = start
        while (!d.isAfter(today)) {
            val log = byDate[d]
            if (log != null) {
                pos++
                if (pos % HeartRules.CPR_EVERY == 0) bank = min(HeartRules.MAX_CPR, bank + 1)
                val h = beatHeight(pos) * (if (log.source == BeatLog.SOURCE_SMALL) SMALL_SCALE else 1f)
                out += Day(d, DayKind.BEAT, pos, h, tier(pos), log.fixedLater, milestone(pos))
            } else if (d == today) {
                // A pending today does not break the running streak.
                out += Day(d, DayKind.PENDING, 0, 0f, null, false, null)
            } else if (d in paused) {
                out += Day(d, DayKind.PAUSED, 0, 0f, null, false, null)
            } else if (d in revived && bank > 0) {
                bank--
                out += Day(d, DayKind.REVIVED, 0, REVIVED_HEIGHT, null, false, null)
            } else {
                pos = 0
                out += Day(d, DayKind.SKIPPED, 0, 0f, null, false, null)
            }
            d = d.plusDays(1)
        }
        return out
    }

    /** The most recent [size] days (fewer early in the journey), oldest first. */
    fun ring(days: List<Day>, size: Int = RING_DAYS): List<Day> = days.takeLast(size)

    /** A missed past day can be marked done: any skipped day from [start] up to yesterday. */
    fun canFix(date: LocalDate, start: LocalDate, today: LocalDate, logged: Set<LocalDate>): Boolean =
        !date.isBefore(start) && date.isBefore(today) && date !in logged
}

data class WeekdayStat(val done: Int, val total: Int) {
    val rate: Float get() = if (total == 0) 0f else done.toFloat() / total
}

data class Stats(
    /** Total beats in the whole journey (the big number on Orbit). */
    val totalBeats: Int,
    /** Running streak. A pending today does not break it; a revived day bridges it without adding. */
    val currentStreak: Int,
    val bestStreak: Int,
    /** done / counted days. Today counts only once it is logged. 0..1 */
    val hitRate: Float,
    val countedDays: Int,
    val byWeekday: Map<DayOfWeek, WeekdayStat>,
    /** 1-based day number of today in the journey ("Day 18 of 365"). */
    val dayNumber: Int,
    val journeyLength: Int,
    val daysLeft: Int,
    val todayLogged: Boolean,
)

object StatsCalculator {
    const val JOURNEY_DAYS = 365

    fun compute(days: List<Day>, journeyLength: Int = JOURNEY_DAYS): Stats {
        val beats = days.count { it.kind == DayKind.BEAT }
        val counted = days.count { it.kind != DayKind.PENDING && it.kind != DayKind.PAUSED }
        var best = 0
        var run = 0
        for (d in days) {
            when (d.kind) {
                DayKind.BEAT -> { run++; best = max(best, run) }
                DayKind.SKIPPED -> run = 0
                DayKind.PENDING, DayKind.REVIVED, DayKind.PAUSED -> Unit // bridges: keeps the run, adds nothing
            }
        }
        val byWeekday = DayOfWeek.values().associateWith { dow ->
            val ofDay = days.filter { it.date.dayOfWeek == dow && it.kind != DayKind.PENDING && it.kind != DayKind.PAUSED }
            WeekdayStat(ofDay.count { it.kind == DayKind.BEAT }, ofDay.size)
        }
        // Capped: a start picked up to 364 days back must never read "Day 366 of 365".
        val dayNumber = min(days.size, journeyLength)
        return Stats(
            totalBeats = beats,
            currentStreak = run,
            bestStreak = best,
            hitRate = if (counted == 0) 0f else beats.toFloat() / counted,
            countedDays = counted,
            byWeekday = byWeekday,
            dayNumber = dayNumber,
            journeyLength = journeyLength,
            daysLeft = max(0, journeyLength - dayNumber),
            todayLogged = days.lastOrNull()?.kind == DayKind.BEAT,
        )
    }

    fun daysBetween(a: LocalDate, b: LocalDate): Long = ChronoUnit.DAYS.between(a, b)
}
