package app.heartbeat.habit.ui.orbit

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing

/** Where the check-in is. IDLE: today waiting. RUNNING: the 3.3 s timeline plays (Relay A, trimmed). SETTLED: logged. */
internal enum class CheckInPhase { IDLE, RUNNING, SETTLED }

/**
 * The check-in timeline of `docs/orbit-prototype.html`, in seconds from the tap.
 * Every CSS animation is (delay, duration, easing, keyframes); CSS applies the timing function
 * to each keyframe interval separately, and so does [Keys].
 */
internal object Timeline {
    // The run round the ring lasts 1.6 s (was 1.04 s; lengthened 2026-12-03 so each day's pulse character can be
    // seen). Everything after the run is the prototype's timing moved 0.56 s later.
    const val END = 3.26f

    /** Stage 2 of the prototype: stem turns dim, status says "Full circle". */
    const val LANDED = 2.16f

    /** Today's beat lands (scaleY bottoms out at 60% of roLand, 2.0 + 0.6 s): first haptic tap, second 120 ms later. */
    const val HAPTIC_MS = 2010L
    const val HAPTIC_GAP_MS = 120L

    /** After a log tap the button ignores taps this long (no accidental undo / double log). */
    const val TAP_GUARD_MS = 1000L

    // easings (cubic-bezier values from the prototype CSS)
    val PRESS: Easing = CubicBezierEasing(0.3f, 0.7f, 0.3f, 1f)
    val CHARGE_STEM: Easing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.7f)
    val LAP: Easing = CubicBezierEasing(0.5f, 0.05f, 0.25f, 1f)
    val HEART: Easing = CubicBezierEasing(0.35f, 0f, 0.3f, 1f)
    val DRAW_TODAY: Easing = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)
    val LAND: Easing = CubicBezierEasing(0.3f, 0.6f, 0.3f, 1f)
    val EASE_OUT: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    val EASE_IN_OUT: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    val EASE: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    val GIVE: Easing = CubicBezierEasing(0.6f, 0f, 0.85f, 0.5f)
    val ROLL: Easing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
    val KICK: Easing = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)

    // one-shot animations: delay, duration
    const val PRESS_AT = 0f; const val PRESS_DUR = 0.45f
    const val STEM_AT = 0f; const val STEM_DUR = 0.26f
    const val LAP_AT = 0.26f; const val LAP_DUR = 1.6f
    const val HEART_AT = 1.46f; const val HEART_DUR = 0.9f
    const val TODAY_AT = 1.86f; const val TODAY_DRAW_DUR = 0.22f; const val TODAY_LAND_DUR = 0.75f
    const val FLASH_AT = 1.88f; const val FLASH_DUR = 0.7f
    const val WARM_AT = 1.9f; const val WARM_DUR = 1.2f
    const val GIVE1_AT = 2.01f; const val GIVE2_AT = 2.11f; const val GIVE_DUR = 0.56f
    const val BLOOM_AT = 2.11f; const val BLOOM_DUR = 1.1f
    const val ROLL_AT = 2.06f; const val ROLL_DUR = 0.42f
    const val KICK_AT = 2.08f; const val KICK_DUR = 0.55f
    const val STEM_LIT_DUR = 1.0f

    // loops (seconds)
    const val MARCH_LOOP = 1.6f
    const val BLINK_LOOP = 1.3f
    const val LUB_LOOP = 2.0f
    const val PATROL_LOOP = 7f
    const val PATROL_DELAY = 0.6f
    const val PEAK_LOOP = 2.0f

    /** The lub-dub beacon on today's peak pulses for 50 s after logging, then fades over 10 s. */
    const val BEACON_ON = 50f
    const val BEACON_FADE = 10f

    fun beaconAlpha(clock: Float): Float = (1f - (clock - BEACON_ON) / BEACON_FADE).coerceIn(0f, 1f)

    /** Full circle: a wave of light runs once round every slot after the landing. */
    const val WAVE_AT = 2.31f
    const val WAVE_DUR = 1.2f

    /** Header heart beating softly with the idle lub-dub rhythm (scale, on the LUB_LOOP). */
    val heartBeat = Keys(0f to 1f, 0.08f to 1.12f, 0.16f to 1f, 0.25f to 1.07f, 0.36f to 1f, 1f to 1f, easing = EASE_IN_OUT)

    /** CPR earned on this check-in: a brief flash on the header heart as the beat lands; the new dot fills. */
    const val CPR_FLASH_AT = 2.01f
    const val CPR_FLASH_DUR = 0.8f
    val cprFlash = Keys(0f to 0f, 0.2f to 1f, 1f to 0f, easing = EASE_OUT)

    /**
     * Resting pulse while today waits: a light flows at a steady pace along the upcoming days to today's
     * slot and pings there; the next pass starts as the ping spreads, so the loop never goes dark.
     * (No rest gap and no ease-in/out on the position: those read as the pulse stalling, vanishing and
     * popping back.)
     */
    const val RESTING_LOOP = 3.6f
    const val RESTING_TRAVEL = RESTING_LOOP
    const val RESTING_PING = 0.9f
    const val RESTING_ALPHA = 0.6f
    val restingAlpha = Keys(0f to 0f, 0.1f to 1f, 0.9f to 1f, 1f to 0f, easing = LinearEasing)

    /** Seconds into the current ping (it starts as each pass reaches today's slot), or null between pings. */
    fun restingPing(clock: Float): Float? {
        if (clock < RESTING_TRAVEL) return null
        val c = loop(clock - RESTING_TRAVEL, RESTING_LOOP) * RESTING_LOOP
        return if (c <= RESTING_PING) c else null
    }
    val pingRadius = Keys(0f to 4f, 1f to 16f, easing = EASE_OUT)
    val pingAlpha = Keys(0f to 0.45f, 1f to 0f, easing = EASE_OUT)

    val press = Keys(0f to 1f, 0.3f to 0.95f, 0.65f to 1.015f, 1f to 1f, easing = PRESS)
    val heart = Keys(0f to 1f, 0.44f to 0.968f, 0.58f to 1.04f, 0.78f to 0.994f, 1f to 1f, easing = HEART)
    val land = Keys(0f to 2.3f, 0.3f to 2.3f, 0.6f to 0.8f, 0.82f to 1.08f, 1f to 1f, easing = LAND)
    val flash = Keys(0f to 0f, 0.14f to 0.95f, 1f to 0f, easing = EASE_OUT)
    val warmScale = Keys(0f to 0.15f, 0.28f to 1.12f, 1f to 1f, easing = DRAW_TODAY)
    val warmAlpha = Keys(0f to 0f, 0.28f to 1f, 1f to 0.3f, easing = DRAW_TODAY)
    val giveScale = Keys(0f to 1f, 1f to 0.26f, easing = GIVE)
    val giveAlpha = Keys(0f to 0f, 0.18f to 1f, 0.8f to 0.9f, 1f to 0f, easing = GIVE)
    val bloomScale = Keys(0f to 0.3f, 1f to 1.5f, easing = EASE_OUT)
    val bloomAlpha = Keys(0f to 0f, 0.22f to 1f, 1f to 0f, easing = EASE_OUT)
    val kick = Keys(0f to 1f, 0.3f to 1.07f, 1f to 1f, easing = KICK)

    val blink = Keys(0f to 0.2f, 0.5f to 1f, 1f to 0.2f, easing = EASE_IN_OUT)

    /** Button lub-dub glow: blur (reference px) and alpha of the accent shadow. */
    val lubBlur = Keys(0f to 20f, 0.08f to 34f, 0.16f to 20f, 0.25f to 28f, 0.36f to 20f, 1f to 20f, easing = EASE_IN_OUT)
    val lubAlpha = Keys(0f to 0.14f, 0.08f to 0.5f, 0.16f to 0.14f, 0.25f to 0.34f, 0.36f to 0.14f, 1f to 0.14f, easing = EASE_IN_OUT)

    /** Today's peak pulse ring (lub-dub). */
    val peakScale = Keys(
        0f to 1f, 0.08f to 2.1f, 0.09f to 1f, 0.24f to 1.7f, 0.25f to 1f, 0.4f to 1f, 1f to 1f, easing = EASE_OUT,
    )
    val peakAlpha = Keys(
        0f to 0.55f, 0.08f to 0f, 0.09f to 0.55f, 0.24f to 0f, 0.25f to 0.55f, 0.4f to 0.55f, 1f to 0.55f, easing = EASE_OUT,
    )

    /** Linear progress (0..1, clamped) of an animation starting at [delay] lasting [duration], at time [t]. */
    fun progress(t: Float, delay: Float, duration: Float): Float =
        ((t - delay) / duration).coerceIn(0f, 1f)

    /** True while an animation starting at [delay] lasting [duration] is playing at time [t]. */
    fun active(t: Float, delay: Float, duration: Float): Boolean = t > delay && t < delay + duration

    /** Position (0..1) within a loop of [period] seconds at [clock] seconds. */
    fun loop(clock: Float, period: Float): Float {
        val x = clock / period
        return x - kotlin.math.floor(x)
    }
}

/** CSS-like keyframes: (offset 0..1, value) pairs, [easing] applied to each interval separately. */
internal class Keys(vararg stops: Pair<Float, Float>, private val easing: Easing = LinearEasing) {
    private val offsets = FloatArray(stops.size) { stops[it].first }
    private val values = FloatArray(stops.size) { stops[it].second }

    fun at(p: Float): Float {
        if (p <= offsets[0]) return values[0]
        for (i in 1 until offsets.size) {
            if (p <= offsets[i]) {
                val span = offsets[i] - offsets[i - 1]
                val u = if (span <= 0f) 1f else (p - offsets[i - 1]) / span
                val e = easing.transform(u)
                return values[i - 1] + (values[i] - values[i - 1]) * e
            }
        }
        return values[values.size - 1]
    }
}
