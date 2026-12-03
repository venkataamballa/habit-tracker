package app.heartbeat.core

import java.time.LocalDate
import kotlin.math.min

/** The habit's heart (docs/HEART.md). */
enum class HeartState {
    /** Today is logged. */
    BEATING,

    /** Today not logged yet, and the last past day was a beat or a revived day (or it is day 1). */
    WAITING,

    /** Today not logged yet, and the last past day was skipped. One beat brings it back. */
    FLATLINE,
}

data class HeartStatus(
    val state: HeartState,
    /** Banked CPRs, 0..[HeartRules.MAX_CPR]. */
    val cprAvailable: Int,
    /**
     * Beats until the running streak reaches its next multiple of [HeartRules.CPR_EVERY], 1..7.
     * (Still counted when the bank is full; that beat then earns nothing.)
     */
    val nextCprIn: Int,
    /** True when today's beat earned a CPR (for the check-in flash; false if the bank was already full). */
    val cprJustEarnedToday: Boolean,
)

/**
 * CPR rules, recomputed from [Heartbeat.days] output (never stored as totals): every [CPR_EVERY]th
 * consecutive beat (streak positions 7, 14, 21, … counted through revived bridges) earns one CPR,
 * at most [MAX_CPR] banked; each REVIVED day spent one.
 */
object HeartRules {
    const val CPR_EVERY = 7
    const val MAX_CPR = 3

    fun status(days: List<Day>): HeartStatus {
        var bank = 0
        var pos = 0
        var earnedOnLast = false
        for (d in days) {
            earnedOnLast = false
            when (d.kind) {
                DayKind.BEAT -> {
                    pos = d.streakPosition
                    if (pos % CPR_EVERY == 0 && bank < MAX_CPR) {
                        bank++
                        earnedOnLast = true
                    }
                }
                DayKind.REVIVED -> bank = (bank - 1).coerceAtLeast(0)
                DayKind.SKIPPED -> pos = 0
                DayKind.PENDING, DayKind.PAUSED -> Unit
            }
        }
        val last = days.lastOrNull()
        val state = when {
            last == null -> HeartState.WAITING
            last.kind == DayKind.BEAT -> HeartState.BEATING
            days.size >= 2 && days[days.size - 2].kind == DayKind.SKIPPED -> HeartState.FLATLINE
            else -> HeartState.WAITING
        }
        return HeartStatus(
            state = state,
            cprAvailable = bank,
            nextCprIn = CPR_EVERY - (pos % CPR_EVERY),
            cprJustEarnedToday = last?.kind == DayKind.BEAT && earnedOnLast,
        )
    }

    /**
     * True when [date] is a SKIPPED past day in [days] and reviving it is valid: replaying the journey with
     * that day revived, a CPR is banked when the walk reaches it AND every day already revived stays valid.
     * (Reviving bridges the streak, which can only add CPRs later; spending one early can starve a later
     * revived day, which is why the whole walk is replayed.)
     */
    fun canRevive(date: LocalDate, days: List<Day>): Boolean {
        val target = days.indexOfFirst { it.date == date }
        if (target < 0 || days[target].kind != DayKind.SKIPPED) return false
        var bank = 0
        var pos = 0
        for ((i, d) in days.withIndex()) {
            val kind = if (i == target) DayKind.REVIVED else d.kind
            when (kind) {
                DayKind.BEAT -> {
                    pos++
                    if (pos % CPR_EVERY == 0) bank = min(MAX_CPR, bank + 1)
                }
                DayKind.REVIVED -> {
                    if (bank == 0) return false
                    bank--
                }
                DayKind.SKIPPED -> pos = 0
                DayKind.PENDING, DayKind.PAUSED -> Unit
            }
        }
        return true
    }
}
