package app.heartbeat.habit.ui.orbit

import androidx.compose.ui.geometry.Offset

/**
 * Where the home ring sits on screen (root px), so a revival can glide its own ring onto it before
 * handing over, and how the home screen should arrive afterwards.
 */
internal object HomeRingSpot {
    enum class Arrival { NONE, GLIDE, BEAT, FADE }

    var center: Offset = Offset.Unspecified
    var radius: Float = 0f
    private var pending = Arrival.NONE

    fun arriveWith(a: Arrival) { pending = a }

    /** The arrival the home screen should play now; read once. */
    fun take(): Arrival = pending.also { pending = Arrival.NONE }
}
