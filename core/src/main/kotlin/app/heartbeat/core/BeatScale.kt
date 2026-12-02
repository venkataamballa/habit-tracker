package app.heartbeat.core

/**
 * "Beat strength": how pronounced the heartbeat spikes are, as a fraction of full amplitude.
 * Set in Settings, applied to the Orbit ring and the widget. Pure.
 */
object BeatScale {
    const val MIN = 0.25f
    const val MAX = 1f
    const val DEFAULT = 1f

    /** Into [MIN]..[MAX]; NaN / infinities (corrupt storage) fall back to [DEFAULT]. */
    fun clamp(value: Float): Float = if (value.isNaN() || value.isInfinite()) DEFAULT else value.coerceIn(MIN, MAX)

    /** Whole-percent label for the slider, e.g. "60%". */
    fun label(value: Float): String = "${Math.round(clamp(value) * 100)}%"

    /**
     * One beat (the brief's keypoints, [MiniRing.BEAT_K]) on a flat baseline, for the Settings preview:
     * polyline x0, y0, x1, y1, ... in a [width] x [height] box (y down). The baseline sits at 70% of the
     * height so that the full-strength spike just reaches the top.
     */
    fun previewPoints(width: Float, height: Float, scale: Float): FloatArray {
        val base = height * 0.7f
        val amp = base * clamp(scale)
        val out = FloatArray((MiniRing.BEAT_K.size + 1) * 2)
        out[0] = 0f
        out[1] = base
        MiniRing.BEAT_K.forEachIndexed { i, (f, v) ->
            out[2 * i + 2] = f * width
            out[2 * i + 3] = base - v * amp
        }
        return out
    }
}
