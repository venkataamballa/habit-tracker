package app.heartbeat.core

import java.time.LocalDate

/** How the light travels round the ring on today's check-in. Always clockwise from 6 o'clock. */
enum class PulseCharacter(val title: String) {
    COMET("Comet"),
    HOPS("Heartbeat hops"),
    MONITOR("Monitor sweep"),
    ECG_WAVE("ECG wave"),
    FUSE("Fuse"),
    BLOODSTREAM("Bloodstream"),
}

/** A small accent at today's slot only; the base pulse (Relay A) owns the ending. */
enum class PulseLanding(val title: String) {
    SPRING("Spring"),
    DOUBLE_BEAT("Double beat"),
    RINGS("Rings"),
    BURST("Burst"),
    BLOOM("Bloom"),
}

/**
 * Today's pulse. Every value has fixed limits so nothing ever looks out of place.
 * @property speed run-time multiplier, 0.88..1.12
 * @property ease 0..1, how strongly the run eases in and out
 * @property swell 0..1, how much the ring squeezes on the heartbeat (scaled into a narrow band)
 * @property shiver 0..1, tiny tremble of the head
 * @property trail 0..1, tail length
 * @property sparks 0..1, spark count for Fuse and Burst
 * @property bounce 0..1, how springy the landing is
 * @property hueShift -10..10 degrees of glow shade
 * @property answer 0..1, how strongly past beats answer as the light passes
 */
data class PulseParams(
    val date: LocalDate,
    val seed: Long,
    val character: PulseCharacter,
    val landing: PulseLanding,
    val speed: Float,
    val ease: Float,
    val swell: Float,
    val shiver: Float,
    val trail: Float,
    val sparks: Float,
    val bounce: Float,
    val hueShift: Float,
    val answer: Float,
)

/**
 * The daily pulse engine ("Home screen and daily pulse"). Seeded by hash(habit + date): the same day always
 * gives the same pulse. Characters come from a seeded order of all six per 6-day block (never the same two
 * days running, also across blocks); each character's landing steps through the five per block, so a
 * character and landing pair never comes back within 7 days. Sliding values drift over about 9 days.
 */
object PulseEngine {
    private const val BLOCK = 6

    fun forDay(habitId: Long, date: LocalDate): PulseParams {
        val e = date.toEpochDay()
        val block = Math.floorDiv(e, BLOCK.toLong())
        val idx = (e - block * BLOCK).toInt()
        val order = adjustedOrder(habitId, block)
        val character = PulseCharacter.entries[order[idx]]
        val landing = landingFor(habitId, character, block)
        fun d(salt: Int) = Drift.value(habitId, salt, e).toFloat()
        return PulseParams(
            date = date,
            seed = Seed.day(habitId, date),
            character = character,
            landing = landing,
            speed = 0.88f + 0.24f * d(1),
            ease = d(2),
            swell = d(3),
            shiver = d(4),
            trail = d(5),
            sparks = d(6),
            bounce = d(7),
            hueShift = -10f + 20f * d(8),
            answer = d(9),
        )
    }

    /** Seeded order of the six characters for a block (Fisher-Yates). */
    internal fun rawOrder(habitId: Long, block: Long): IntArray {
        val a = IntArray(PulseCharacter.entries.size) { it }
        val seed = Seed.hash64("$habitId|block|$block")
        for (i in a.size - 1 downTo 1) {
            val j = Seed.index(seed, i, i + 1)
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
        return a
    }

    /** [rawOrder], with the first two swapped when the first would repeat the previous block's last. */
    internal fun adjustedOrder(habitId: Long, block: Long): IntArray {
        val a = rawOrder(habitId, block)
        val prevLast = rawOrder(habitId, block - 1).last()
        if (a[0] == prevLast) {
            val t = a[0]; a[0] = a[1]; a[1] = t
        }
        return a
    }

    internal fun landingFor(habitId: Long, character: PulseCharacter, block: Long): PulseLanding {
        val n = PulseLanding.entries.size
        val base = Seed.index(Seed.hash64("$habitId|land|${character.ordinal}"), 3, n)
        val step = 1 + Seed.index(Seed.hash64("$habitId|step"), 5, n - 1) // 1..4, never 0 mod 5
        val i = Math.floorMod(base + block * step, n.toLong()).toInt()
        return PulseLanding.entries[i]
    }
}
