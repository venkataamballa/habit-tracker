package app.heartbeat.habit.ui.orbit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.heartbeat.core.HeartState
import app.heartbeat.core.HeartStatus
import app.heartbeat.habit.ui.theme.Accent

/** Most CPRs that can be banked (and dots shown). */
private const val MAX_CPR_DOTS = 3

/**
 * The small heart in the header plus up to three CPR dots (filled = banked). No text.
 * BEATING: softly beats with the idle lub-dub rhythm. WAITING: steady. FLATLINE: grey with a tiny flat line.
 *
 * @param timeline seconds into the check-in, read while drawing (for the CPR-earned flash).
 * @param clock seconds since the phase started (beating loop).
 */
@Composable
internal fun HeartGlyph(
    heart: HeartStatus,
    phase: CheckInPhase,
    timeline: () -> Float,
    clock: () -> Float,
    reduced: Boolean,
    modifier: Modifier = Modifier,
) {
    val cpr = heart.cprAvailable.coerceIn(0, MAX_CPR_DOTS)
    // During the check-in that earns a CPR, the new dot fills (and the heart flashes) as the beat lands.
    val earningNow = phase == CheckInPhase.RUNNING && heart.cprJustEarnedToday && cpr > 0
    val description = when (heart.state) {
        HeartState.BEATING -> "Heart beating"
        HeartState.WAITING -> "Heart waiting for today's beat"
        HeartState.FLATLINE -> "Heart flatlined"
    } + when (cpr) {
        0 -> ""
        1 -> ", 1 CPR saved"
        else -> ", $cpr CPRs saved"
    }
    Row(
        modifier = modifier.semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    // Built once per size; the beat and flash only redraw.
                    val path = heartPath(size.minDimension / 24f)
                    onDrawBehind {
                        val t = timeline()
                        val beat = heart.state == HeartState.BEATING && phase == CheckInPhase.SETTLED && !reduced
                        val scale = if (beat) Timeline.heartBeat.at(Timeline.loop(clock(), Timeline.LUB_LOOP)) else 1f
                        val flash = if (earningNow && !reduced && Timeline.active(t, Timeline.CPR_FLASH_AT, Timeline.CPR_FLASH_DUR)) {
                            Timeline.cprFlash.at(Timeline.progress(t, Timeline.CPR_FLASH_AT, Timeline.CPR_FLASH_DUR))
                        } else {
                            0f
                        }
                        drawHeart(path, heart.state, scale, flash)
                    }
                },
        )
        Canvas(modifier = Modifier.size(width = (MAX_CPR_DOTS * 9).dp, height = 20.dp)) {
            val t = timeline()
            // While the earning check-in runs, the newest dot is still empty until the flash.
            val filled = if (earningNow && t < Timeline.CPR_FLASH_AT) cpr - 1 else cpr
            val r = 2.6.dp.toPx()
            val step = 9.dp.toPx()
            for (i in 0 until MAX_CPR_DOTS) {
                val c = Offset(step * i + step / 2f, size.height / 2f)
                if (i < filled) {
                    drawCircle(Accent.accent, radius = r, center = c)
                } else {
                    drawCircle(Accent.lineStrong, radius = r - 0.5.dp.toPx(), center = c, style = Stroke(width = 1.dp.toPx()))
                }
            }
        }
    }
}

/** Heart outline in a 24x24 box (Material "favorite" shape). */
private fun heartPath(scale: Float): Path = Path().apply {
    fun x(v: Float) = v * scale
    moveTo(x(12f), x(21.35f))
    lineTo(x(10.55f), x(20.03f))
    cubicTo(x(5.4f), x(15.36f), x(2f), x(12.28f), x(2f), x(8.5f))
    cubicTo(x(2f), x(5.42f), x(4.42f), x(3f), x(7.5f), x(3f))
    cubicTo(x(9.24f), x(3f), x(10.91f), x(3.81f), x(12f), x(5.09f))
    cubicTo(x(13.09f), x(3.81f), x(14.76f), x(3f), x(16.5f), x(3f))
    cubicTo(x(19.58f), x(3f), x(22f), x(5.42f), x(22f), x(8.5f))
    cubicTo(x(22f), x(12.28f), x(18.6f), x(15.36f), x(13.45f), x(20.04f))
    close()
}

/** Draws the heart filling this DrawScope. [beatScale] scales about the centre; [flash] 0..1 adds a glow. */
private fun DrawScope.drawHeart(path: Path, state: HeartState, beatScale: Float, flash: Float) {
    withTransform({ scale(beatScale, beatScale, center) }) {
        when (state) {
            HeartState.BEATING -> drawPath(path, Accent.accent)
            HeartState.WAITING -> drawPath(path, Accent.dim)
            HeartState.FLATLINE -> {
                drawPath(path, Accent.lineStrong)
                // A tiny flat line through it.
                val y = center.y + size.height * 0.04f
                drawLine(
                    Accent.textSecondary,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        if (flash > 0f) {
            drawPath(path, Accent.highlight3, alpha = 0.85f * flash)
            drawCircle(Accent.highlight, radius = size.minDimension * 0.75f, center = center, alpha = 0.25f * flash)
        }
    }
}
