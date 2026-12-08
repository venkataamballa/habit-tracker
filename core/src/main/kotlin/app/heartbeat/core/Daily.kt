package app.heartbeat.core

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos

/** Deterministic seeds: same habit and date, same value, on every phone and after every restore. */
object Seed {
    /** FNV-1a over the text, then a SplitMix64 finaliser. */
    fun hash64(text: String): Long {
        var h = -0x340d631b7bdddcdbL // FNV offset basis 0xcbf29ce484222325
        for (c in text) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return mix(h)
    }

    fun mix(x0: Long): Long {
        var x = x0 + -0x61c8864680b583ebL
        x = (x xor (x ushr 30)) * -0x40a7b892e31b1a47L
        x = (x xor (x ushr 27)) * -0x6b2fb644ecceee15L
        return x xor (x ushr 31)
    }

    fun day(habitId: Long, date: LocalDate): Long = hash64("$habitId|${date.toEpochDay()}")

    /** Uniform 0..1 from a seed and a salt. */
    fun unit(seed: Long, salt: Int): Double = (mix(seed + salt * 0x9E3779B97F4A7C15uL.toLong()) ushr 11).toDouble() / (1L shl 53).toDouble()

    fun index(seed: Long, salt: Int, n: Int): Int = (unit(seed, salt) * n).toInt().coerceIn(0, n - 1)
}

/** Picks today's ritual and CPR moment ("Picking the ritual"). */
object RitualPicker {
    /**
     * The ritual for [tier] (null for a plain tap), random within the tier from [seed] and never the same
     * as [last] when the tier has another choice. Recovering with nothing missed is Pacemaker.
     */
    fun pick(tier: ComebackTier, pacemaker: Boolean, seed: Long, last: Ritual?): Ritual? {
        if (tier == ComebackTier.NONE) return if (pacemaker) Ritual.PACEMAKER else null
        if (tier == ComebackTier.ONE_DAY) return null
        val options = Ritual.forTier(tier)
        val pool = if (options.size > 1 && last != null) options.filter { it != last } else options
        return pool[Seed.index(seed, 17, pool.size)]
    }

    /** A CPR moment: the chosen one, else random and never twice in a row. */
    fun moment(chosen: CprMoment?, seed: Long, last: CprMoment?): CprMoment {
        if (chosen != null) return chosen
        val pool = CprMoment.entries.filter { it != last }
        return pool[Seed.index(seed, 29, pool.size)]
    }
}

/** The SRBAI automaticity check (coach panel decision 7). */
object Automaticity {
    val QUESTIONS = listOf(
        "I do it automatically.",
        "I do it without having to consciously remember.",
        "I do it without thinking.",
        "I start doing it before I realise I'm doing it.",
    )

    /** Asked after logging on day 21, day 66, then every 30 days. */
    fun isCheckDay(dayNumber: Int): Boolean =
        dayNumber == 21 || dayNumber == 66 || (dayNumber > 66 && (dayNumber - 66) % 30 == 0)

    /** Mean of four 1..7 answers, one decimal. */
    fun score(answers: List<Int>): Float {
        require(answers.size == 4) { "four answers" }
        val clamped = answers.map { it.coerceIn(1, 7) }
        return Math.round(clamped.sum() / 4f * 10f) / 10f
    }

    /**
     * Reminders fade as the score rises (decision 10): below 5 every day, 5 to 6 every other day,
     * 6 and over every third day. Days counted from the habit start.
     */
    fun reminderToday(latestScore: Float?, dayNumber: Int): Boolean = when {
        latestScore == null || latestScore < 5f -> true
        latestScore < 6f -> dayNumber % 2 == 0
        else -> dayNumber % 3 == 0
    }
}

/** Reminder rules on a gap: after 3+ missed days, only on gap days 3, 7, 14 and 30. */
object ReminderPlan {
    fun remindOnGapDay(gap: Int): Boolean = gap < 3 || gap == 3 || gap == 7 || gap == 14 || gap == 30

    fun copy(habitName: String, label: HeartLabel, cue: String?, smallest: String?, gap: Int): Pair<String, String> {
        val title = when (label) {
            HeartLabel.FAINT, HeartLabel.QUIET -> "Your heart is waiting for you"
            HeartLabel.RECOVERING -> "Getting stronger"
            else -> "Today's beat is waiting"
        }
        val hint = listOfNotNull(cue?.takeIf { it.isNotBlank() }, smallest?.takeIf { it.isNotBlank() }?.let { "even $it counts" })
            .joinToString(": ")
        val body = when {
            hint.isNotEmpty() -> "$habitName · $hint"
            gap >= 3 -> "$habitName · Everyone misses days. One beat brings it back"
            else -> "$habitName · one tap keeps it beating"
        }
        return title to body
    }
}

/** Smooth seeded noise for the pulse engine's sliding values. */
internal object Drift {
    /** 0..1, drifting over [period] days with a small daily nudge. */
    fun value(habitId: Long, salt: Int, epochDay: Long, period: Int = 9, nudge: Double = 0.12): Double {
        val k = Math.floorDiv(epochDay, period.toLong())
        val f = (epochDay - k * period).toDouble() / period
        val a = Seed.unit(Seed.hash64("$habitId|d$salt|$k"), salt)
        val b = Seed.unit(Seed.hash64("$habitId|d$salt|${k + 1}"), salt)
        val w = (1 - cos(f * PI)) / 2
        val n = (Seed.unit(Seed.hash64("$habitId|n$salt|$epochDay"), salt) - 0.5) * 2 * nudge
        return (a + (b - a) * w + n).coerceIn(0.0, 1.0)
    }
}
