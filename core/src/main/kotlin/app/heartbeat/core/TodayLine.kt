package app.heartbeat.core

import java.time.LocalDate

/**
 * The daily loop (decided 2026-12-05): a line for today built from the person's own setup answers and from
 * where they are in the journey, and a short look-back once a week. Pure functions, no clock of their own.
 */
object TodayLine {
    enum class Stage { STARTING, MIDDLE, SETTLING }

    /** Days 1 to 7 starting, 8 to 21 the hard middle, 22 onward settling in. */
    fun stage(dayNumber: Int): Stage = when {
        dayNumber <= 7 -> Stage.STARTING
        dayNumber <= 21 -> Stage.MIDDLE
        else -> Stage.SETTLING
    }

    fun greeting(hour: Int): String = when (hour) {
        in 4..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    private val EVENING_WORDS = listOf("dinner", "supper", "evening", "night", "bed", "sleep")

    /** The plan as it reads at [hour]: an evening plan opened earlier in the day looks ahead ("Tonight, after dinner"). */
    fun plan(cue: String?, hour: Int): String? {
        val c = cue?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
        val evening = EVENING_WORDS.any { c.contains(it, ignoreCase = true) }
        return if (evening && hour in 4..16) "Tonight, " + c.replaceFirstChar { it.lowercase() } else c.replaceFirstChar { it.uppercase() }
    }

    /**
     * Today's line. Changes with the stage, the day (so two days in a row rarely read the same) and the hour.
     * Once today is logged it only says so.
     */
    fun line(dayNumber: Int, cue: String?, smallest: String?, why: String?, hour: Int, logged: Boolean): String {
        if (logged) return "That is it for today. See you tomorrow."
        val small = smallest?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.lowercase() }
        val reason = why?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }
        val pick = Math.floorMod(dayNumber, 3)
        val tail = when (stage(dayNumber)) {
            Stage.STARTING -> when {
                small != null && pick != 0 -> "Even $small counts."
                pick == 0 -> "Make it easy today."
                else -> "One beat at a time."
            }
            Stage.MIDDLE -> when {
                small != null && pick == 0 -> "Even $small counts."
                pick == 1 -> "This is the hard stretch. Small still counts."
                reason != null && pick == 2 -> "$reason."
                else -> "Showing up is the win."
            }
            Stage.SETTLING -> when {
                reason != null && pick == 0 -> "$reason."
                pick == 1 -> "It is becoming yours."
                small != null -> "Even $small counts."
                else -> "Just another day of being you."
            }
        }
        val head = listOfNotNull(greeting(hour), plan(cue, hour)).joinToString(". ")
        return "$head. $tail"
    }

    /** Ring warmth, 0..1: the glow behind the ring grows with the stage. */
    fun warmth(dayNumber: Int): Float = when (stage(dayNumber)) {
        Stage.STARTING -> 0f
        Stage.MIDDLE -> 0.5f
        Stage.SETTLING -> 1f
    }
}

/** How a logged day felt (one optional tap after logging). */
enum class Feel(val key: String, val title: String) {
    EASY("easy", "Easy"), OKAY("okay", "Okay"), HARD("hard", "Hard");

    companion object {
        fun ofKey(key: String?): Feel? = entries.firstOrNull { it.key == key }
    }
}

/** One day of the weekly look-back. */
enum class WeekMark { FULL, SMALL, MISSED, PAUSED }

data class WeekLook(
    val days: List<Pair<LocalDate, WeekMark>>,
    val full: Int,
    val small: Int,
    val missed: Int,
    val hard: Int,
    /** One idea for next week, in plain words. */
    val idea: String,
) {
    val done: Int get() = full + small
    val headline: String get() = "$done of ${days.count { it.second != WeekMark.PAUSED }} days"
    val detail: String
        get() = listOfNotNull(
            "$full full",
            "$small small".takeIf { small > 0 },
            "$missed missed".takeIf { missed > 0 },
        ).joinToString(", ") + "."
}

object WeeklyLook {
    /** A look-back is due on day 8, 15, 22 ... : it covers the seven days before today. */
    fun due(dayNumber: Int): Boolean = dayNumber > 7 && (dayNumber - 1) % 7 == 0

    fun compute(days: List<Day>, logs: Collection<BeatLog>, feels: Map<LocalDate, String>, hasSmallest: Boolean): WeekLook? {
        val past = days.dropLast(1).takeLast(7)
        if (past.size < 7) return null
        val bySource = logs.associate { it.date to it.source }
        val marks = past.map { d ->
            d.date to when (d.kind) {
                DayKind.BEAT -> if (bySource[d.date] == BeatLog.SOURCE_SMALL) WeekMark.SMALL else WeekMark.FULL
                DayKind.REVIVED -> WeekMark.FULL
                DayKind.PAUSED -> WeekMark.PAUSED
                else -> WeekMark.MISSED
            }
        }
        val full = marks.count { it.second == WeekMark.FULL }
        val small = marks.count { it.second == WeekMark.SMALL }
        val missed = marks.count { it.second == WeekMark.MISSED }
        val hard = past.count { feels[it.date] == Feel.HARD.key }
        val idea = when {
            missed >= 3 -> "Three or more days slipped. A different time of day might fit better; you can change your \"when\" in Settings."
            hard >= 3 && hasSmallest -> "Several days felt hard. On days like that, the small version still earns your beat."
            hard >= 3 -> "Several days felt hard. Adding a smallest version in Settings gives you an easier way through."
            missed in 1..2 -> "Nearly a full week. A reminder a little before your usual time can catch the days that slip."
            small >= 3 -> "The small version carried this week, and that is what it is for. Try the full version once when a day feels easy."
            else -> "A full week. Keep the same plan; it is working."
        }
        return WeekLook(marks, full, small, missed, hard, idea)
    }
}
