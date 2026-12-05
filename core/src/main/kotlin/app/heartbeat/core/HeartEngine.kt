package app.heartbeat.core

import java.time.LocalDate
import kotlin.math.max

/**
 * The heart engine of the development guide ("Comeback ritual ladder and rules"): from stored facts only
 * (start, beats with their source, CPR-saved days, paused days, the Ember restart, the habit length) it works
 * out the gap, the heart badge, CPR held, which CPRs to spend on opening, the comeback tier, Recovering and
 * the habit-length numbers. Pure; nothing it returns is stored.
 */

/** Heart badge words (coach panel decision 2). */
enum class HeartLabel(val label: String) {
    STRONG("Strong"),
    STEADY("Steady"),
    FAINT("Faint"),
    QUIET("Quiet"),
    RECOVERING("Recovering"),
}

/** Which rung of the comeback ladder today is on, from the days missed since the last beat. */
enum class ComebackTier {
    /** 0 missed (or no beat yet): the normal Orbit tap. */
    NONE,

    /** 1 missed: plain tap, badge Faint. */
    ONE_DAY,

    /** 2 to 3 missed: Pluck, Listen or Shock. */
    SHORT,

    /** 4 to 5 missed: Drop or Stitch. */
    MID,

    /** 6 to 7 missed: Breathe or Lantern, then 3 Pacemaker days. */
    LONG,

    /** 8+ missed: Ember, a new heart. */
    EMBER;

    companion object {
        fun forGap(gap: Int): ComebackTier = when {
            gap <= 0 -> NONE
            gap == 1 -> ONE_DAY
            gap <= 3 -> SHORT
            gap <= 5 -> MID
            gap <= 7 -> LONG
            else -> EMBER
        }
    }
}

/** Every comeback ritual. [key] is stored as the beat source and the daily pick. */
enum class Ritual(val key: String, val title: String, val tier: ComebackTier?, val doneCopy: String, val card: String) {
    PLUCK("pluck", "Pluck", ComebackTier.SHORT, "It's beating again",
        "Your heartbeat line is a string. Pull it tight and let go to set it ringing again."),
    LISTEN("listen", "Listen", ComebackTier.SHORT, "Found it",
        "After a few quiet days the pulse is faint. Find it, and it comes back."),
    SHOCK("shock", "Shock", ComebackTier.SHORT, "The heart beats on its own",
        "A couple of days slipped. A little jolt restarts the rhythm."),
    DROP("drop", "Drip", ComebackTier.MID, "Back in rhythm",
        "Your heart ran a little dry while you were away. One slow drip refills it."),
    STITCH("stitch", "Stitch", ComebackTier.MID, "Mended",
        "A few quiet days left a gap. Draw the needle across to mend it; the stitch marks stay to show you came back."),
    BREATHE("breathe", "Breathe", ComebackTier.LONG, "Steady now",
        "Welcome back. Three slow breaths and the heart settles."),
    LANTERN("lantern", "Lantern", ComebackTier.LONG, "It's beating again",
        "Each lantern is a day you showed up. Light one to find your way back."),
    PACEMAKER("pacemaker", "Pacemaker", null, "Getting stronger",
        "Your heart is finding its rhythm again. Tap along with it for the next few days."),
    EMBER("ember", "Ember", ComebackTier.EMBER, "The fire is lit again",
        "You were away a while and the fire burned low. Breathe on the ember to light it again. The days away stay on your ring as a quiet trail, and every beat is kept.");

    companion object {
        fun ofKey(key: String?): Ritual? = entries.firstOrNull { it.key == key }
        fun forTier(tier: ComebackTier): List<Ritual> = entries.filter { it.tier == tier }

        /** Rituals after which the next 3 check-ins are Pacemaker. */
        val STARTS_RECOVERING = setOf(BREATHE, LANTERN)
    }
}

/** The four CPR moments (Moments table). */
enum class CprMoment(val key: String, val title: String, val card: String) {
    COMPRESSIONS("compressions", "Compressions", "You saved CPR for a day like this. Three presses bring the missed days back."),
    SPARK_BRIDGE("spark", "Spark bridge", "Your saved CPR jumps the gap, so the missed days still count."),
    SPARE_BEATS("spare", "Spare beats", "Every 7 days in a row you saved a spare beat. Here they fill the days you missed."),
    KINTSUGI("kintsugi", "Kintsugi", "The crack is the days you missed. Your saved CPR filled it with gold: mended things are worth more. The seam stays on your ring.");

    companion object {
        fun ofKey(key: String?): CprMoment? = entries.firstOrNull { it.key == key }
    }
}

/** Stored facts about one habit's heart. */
data class HeartFacts(
    val start: LocalDate,
    val logs: Collection<BeatLog>,
    val today: LocalDate,
    val revived: Set<LocalDate> = emptySet(),
    val paused: Set<LocalDate> = emptySet(),
    /** Set by Ember: the new heart's first day. Null = the heart began on [start]. */
    val heartStart: LocalDate? = null,
    /** Habit length in days, or null for endless. */
    val lengthDays: Int? = HabitLength.DEFAULT,
)

data class HeartReport(
    val facts: HeartFacts,
    /** Every day from the habit start to today, oldest first. */
    val days: List<Day>,
    /** Days of the current heart (from [heartStartDate]), oldest first; last is today. */
    val heartDays: List<Day>,
    val heartStartDate: LocalDate,
    val todayLogged: Boolean,
    /** Missed (skipped) days between the last beat and today; paused days are not counted. */
    val gap: Int,
    /** The skipped dates of that gap, oldest first. */
    val gapDates: List<LocalDate>,
    /** CPR held right now, 0..3. */
    val cprHeld: Int,
    /** Gap dates to save with CPR on opening (the whole gap, or nothing). */
    val autoSpend: List<LocalDate>,
    /** The ladder rung for today (NONE once today is logged). */
    val tier: ComebackTier,
    /** Pacemaker days left including today (0 when not recovering). */
    val recoveringLeft: Int,
    val label: HeartLabel,
    /** Run of beats ending today (if logged) or yesterday; bridges keep it. */
    val streak: Int,
    /** All beats since the habit start (the big number; Ember keeps them). */
    val totalBeats: Int,
    /** 1-based day of the current heart. */
    val dayNumber: Int,
    /** Length with paused days added (end date moves back), or null when endless. */
    val effectiveLength: Int?,
    val lap: LapLayout,
    /** True when a beat exists in the current heart before today. */
    val hasBeatBefore: Boolean,
) {
    val recovering: Boolean get() = recoveringLeft > 0 || label == HeartLabel.RECOVERING

    /** Today's check-in is the Pacemaker tap (Recovering, nothing missed). */
    val pacemakerToday: Boolean get() = !todayLogged && recoveringLeft > 0 && tier == ComebackTier.NONE

    /** Today is the habit's last day (never when endless). */
    val isLastDay: Boolean get() = effectiveLength != null && dayNumber == effectiveLength

    /** Endless habits: a Full heart anniversary every 365 days. */
    val isAnniversary: Boolean get() = effectiveLength == null && dayNumber > 1 && (dayNumber - 1) % 365 == 0

    /** "Day N of L" or "Day N". */
    val dayLine: String
        get() = if (effectiveLength != null && dayNumber <= effectiveLength) "Day $dayNumber of $effectiveLength" else "Day $dayNumber"
}

object HeartEngine {
    fun report(f: HeartFacts): HeartReport {
        // Ember no longer starts a new heart (decided 2026-12-05): the ring and the day count carry on and the
        // gap stays visible, so an older stored heart start is ignored.
        val heartStart = f.start
        val days = if (f.today.isBefore(f.start)) emptyList() else Heartbeat.days(f.start, f.logs, f.today, f.revived, f.paused)
        val heartDays = days.filter { !it.date.isBefore(heartStart) }
        val today = heartDays.lastOrNull()
        val todayLogged = today?.kind == DayKind.BEAT
        val bySource = f.logs.associateBy { it.date }

        // ---- gap: skipped days right before today (paused ones skipped over, not counted) ----
        val gapDates = ArrayList<LocalDate>()
        var hasBeatBefore = false
        run {
            var i = heartDays.size - 2
            while (i >= 0) {
                val d = heartDays[i]
                when (d.kind) {
                    DayKind.SKIPPED -> gapDates += d.date
                    DayKind.PAUSED -> Unit
                    DayKind.BEAT, DayKind.REVIVED -> { hasBeatBefore = true; break }
                    DayKind.PENDING -> Unit
                }
                i--
            }
            if (!hasBeatBefore) hasBeatBefore = heartDays.dropLast(1).any { it.kind == DayKind.BEAT }
        }
        gapDates.reverse()
        // No ritual before the first ever beat of this heart.
        val gap = if (hasBeatBefore) gapDates.size else 0

        // ---- CPR ----
        val status = HeartRules.status(days)
        val cprHeld = status.cprAvailable
        val autoSpend = if (gap in 1..cprHeld && !todayLogged) gapDates.toList() else emptyList()

        // ---- streak ----
        var run = 0
        for (d in heartDays) {
            when (d.kind) {
                DayKind.BEAT -> run++
                DayKind.SKIPPED -> run = 0
                DayKind.REVIVED, DayKind.PAUSED, DayKind.PENDING -> Unit
            }
        }

        // ---- Recovering: 3 check-ins after a Breathe or Lantern beat, broken by any miss ----
        var recoveringLeft = 0
        var recoveringLabel = false
        val lastLongIdx = heartDays.indexOfLast { d ->
            d.kind == DayKind.BEAT && Ritual.ofKey(bySource[d.date]?.source) in Ritual.STARTS_RECOVERING
        }
        if (lastLongIdx >= 0) {
            val after = heartDays.subList(lastLongIdx + 1, heartDays.size)
            val missed = after.any { it.kind == DayKind.SKIPPED }
            if (!missed) {
                val beatsAfter = after.count { it.kind == DayKind.BEAT }
                if (todayLogged) {
                    // Today counted: Recovering until the third Pacemaker beat lands (or on the ritual day itself).
                    recoveringLabel = beatsAfter < PACEMAKER_DAYS || lastLongIdx == heartDays.size - 1
                    recoveringLeft = 0
                } else if (beatsAfter < PACEMAKER_DAYS) {
                    recoveringLabel = true
                    recoveringLeft = PACEMAKER_DAYS - beatsAfter
                }
            }
        }

        val tier = when {
            todayLogged -> ComebackTier.NONE
            autoSpend.isNotEmpty() -> ComebackTier.NONE
            else -> ComebackTier.forGap(gap)
        }
        val label = when {
            recoveringLabel && (todayLogged || gap == 0) -> HeartLabel.RECOVERING
            todayLogged || gap == 0 || autoSpend.isNotEmpty() -> if (run >= STRONG_RUN) HeartLabel.STRONG else HeartLabel.STEADY
            gap <= 3 -> HeartLabel.FAINT
            else -> HeartLabel.QUIET
        }

        val pausedInHeart = heartDays.count { it.kind == DayKind.PAUSED } +
            f.paused.count { it.isAfter(f.today) }
        val effectiveLength = f.lengthDays?.let { it + pausedInHeart }
        val dayNumber = max(1, heartDays.size)
        val lap = HabitLength.lap(dayNumber, effectiveLength)

        return HeartReport(
            facts = f,
            days = days,
            heartDays = heartDays,
            heartStartDate = heartStart,
            todayLogged = todayLogged,
            gap = gap,
            gapDates = gapDates,
            cprHeld = cprHeld,
            autoSpend = autoSpend,
            tier = tier,
            recoveringLeft = if (tier == ComebackTier.NONE) recoveringLeft else 0,
            label = label,
            streak = run,
            totalBeats = days.count { it.kind == DayKind.BEAT },
            dayNumber = dayNumber,
            effectiveLength = effectiveLength,
            lap = lap,
            hasBeatBefore = hasBeatBefore,
        )
    }

    /**
     * Missed days that an Ember comeback ended: the run of skipped days right before each beat logged by Ember.
     * The ring draws them as a quiet ash trail instead of missed dashes.
     */
    fun emberGap(r: HeartReport): Set<LocalDate> {
        val ember = r.facts.logs.filter { it.source == Ritual.EMBER.key }.mapTo(HashSet()) { it.date }
        if (ember.isEmpty()) return emptySet()
        val out = HashSet<LocalDate>()
        val run = ArrayList<LocalDate>()
        for (d in r.days) {
            when (d.kind) {
                DayKind.SKIPPED -> run += d.date
                DayKind.PAUSED -> Unit
                else -> {
                    if (d.kind == DayKind.BEAT && d.date in ember) out += run
                    run.clear()
                }
            }
        }
        return out
    }

    /**
     * The days the Orbit ring draws: the current lap of the current heart (lap start .. today), oldest first.
     */
    fun ringDays(r: HeartReport): List<Day> {
        val from = r.lap.startDay - 1
        return if (from >= r.heartDays.size) emptyList() else r.heartDays.subList(from, r.heartDays.size)
    }

    /** Finished laps of the current heart, oldest first, each as its days (for the tree rings and History). */
    fun finishedLaps(r: HeartReport): List<List<Day>> {
        val out = ArrayList<List<Day>>()
        var start = 0
        var lapIndex = 0
        while (lapIndex < r.lap.index) {
            val size = HabitLength.lapSlots(lapIndex, r.effectiveLength)
            val end = minOf(start + size, r.heartDays.size)
            if (start >= end) break
            out += r.heartDays.subList(start, end)
            start = end
            lapIndex++
        }
        return out
    }

    /** Today's beat made a 7th-in-a-row (Lub-dub moment); [earned] false when the bank was already full. */
    fun lubDubToday(r: HeartReport): Boolean {
        val t = r.heartDays.lastOrNull() ?: return false
        return t.kind == DayKind.BEAT && t.streakPosition > 0 && t.streakPosition % HeartRules.CPR_EVERY == 0
    }

    /** Today's beat closed a lap whose every slot is a beat (Full circle). */
    fun fullCircleToday(r: HeartReport): Boolean {
        if (!r.todayLogged) return false
        if (r.lap.todaySlot != r.lap.slots - 1) return false
        val ring = ringDays(r)
        return ring.size == r.lap.slots && ring.all { it.kind == DayKind.BEAT }
    }

    const val STRONG_RUN = 7
    const val PACEMAKER_DAYS = 3
}

/** Where today sits in the rings. */
data class LapLayout(
    /** 0-based index of the current lap. */
    val index: Int,
    /** 1-based heart day of this lap's first slot. */
    val startDay: Int,
    /** Slots on this lap's ring. */
    val slots: Int,
    /** 0-based slot of today. */
    val todaySlot: Int,
)

/** Habit length choices and ring laps ("Habit length and endless mode"). */
object HabitLength {
    const val DEFAULT = 66
    const val MIN_CUSTOM = 7
    const val MAX_CUSTOM = 3650
    const val LAP = 30

    data class Choice(val days: Int?, val title: String, val label: String)

    val CHOICES = listOf(
        Choice(21, "21 days", "A short starter"),
        Choice(66, "66 days", "About how long a habit takes to stick"),
        Choice(90, "90 days", "A full season"),
        Choice(180, "180 days", "For harder habits, like exercise"),
        Choice(365, "365 days", "The full year"),
        Choice(null, "No end date", "Endless"),
    )

    fun title(days: Int?): String = if (days == null) "No end date" else "$days days"

    /** A custom length is valid from [MIN_CUSTOM] days, and never shorter than the days already passed. */
    fun validate(days: Int?, dayNumber: Int): String? = when {
        days == null -> null
        days < MIN_CUSTOM -> "Pick at least $MIN_CUSTOM days"
        days > MAX_CUSTOM -> "Pick at most $MAX_CUSTOM days"
        days < dayNumber -> "You're already on day $dayNumber, so pick at least $dayNumber"
        else -> null
    }

    /** Slots of lap [index] (0-based) for a habit of [length] days (null = endless). */
    fun lapSlots(index: Int, length: Int?): Int {
        if (length == null || length <= 0) return LAP
        if (length < LAP) return if (index == 0) length else LAP
        val lastLap = (length - 1) / LAP
        return when {
            index < lastLap -> LAP
            index == lastLap -> length - lastLap * LAP
            else -> LAP // after the last day ("keep it beating" continues in 30-day rings)
        }
    }

    fun lap(dayNumber: Int, length: Int?): LapLayout {
        var index = 0
        var start = 1
        while (true) {
            val slots = lapSlots(index, length)
            if (dayNumber < start + slots) return LapLayout(index, start, slots, dayNumber - start)
            start += slots
            index++
        }
    }
}
