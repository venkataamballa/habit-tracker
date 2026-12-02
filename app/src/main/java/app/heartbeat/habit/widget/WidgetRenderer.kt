package app.heartbeat.habit.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import app.heartbeat.core.BeatScale
import app.heartbeat.core.Day
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.MiniRing
import app.heartbeat.core.Tier
import app.heartbeat.habit.ui.theme.Accent

/** Draws the widget's mini heartbeat ring with android.graphics (geometry from core [MiniRing]). */
object WidgetRenderer {
    /** Bitmaps travel through Binder with every update; keep them small. */
    const val MAX_RING_PX = 300

    /** @param beatScale Settings' beat strength ([BeatScale]); scales the spike amplitude. */
    fun ring(days: List<Day>, sizePx: Int, beatScale: Float = BeatScale.DEFAULT): Bitmap {
        val px = sizePx.coerceIn(48, MAX_RING_PX)
        val s = px.toFloat()
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = s * 0.33f
        val shown = days.takeLast(Heartbeat.RING_DAYS) // same window MiniRing indexes into
        val geometry = MiniRing.build(shown, size = s, radius = radius, amplitude = s * 0.14f * BeatScale.clamp(beatScale))

        // Faint full track: shows where the ring will close.
        val track = stroke(Accent.line.toArgb(), s * 0.008f)
        canvas.drawCircle(s / 2f, s / 2f, radius, track)

        val beat = stroke(Accent.accent.toArgb(), s * 0.020f)
        val glow = stroke(Accent.highlight.toArgb(), s * 0.020f)
        val skipped = stroke(Accent.skipped.toArgb(), s * 0.016f)
        val revived = stroke(Accent.highlight.toArgb(), s * 0.016f) // CPR colour (docs/HEART.md); drawn small
        val pending = stroke(Accent.lineStrong.toArgb(), s * 0.012f).apply {
            pathEffect = DashPathEffect(floatArrayOf(s * 0.012f, s * 0.018f), 0f)
        }

        for (st in geometry.strokes) {
            val paint = when (st.kind) {
                MiniRing.Kind.BEAT -> {
                    val tier = shown.getOrNull(st.dayIndex)?.tier
                    if (tier == Tier.GLOW || tier == Tier.ECHO) glow else beat
                }
                MiniRing.Kind.SKIPPED -> skipped
                MiniRing.Kind.PENDING_SLOT -> pending
                MiniRing.Kind.REVIVED -> revived
            }
            canvas.drawPath(path(st.points), paint)
        }

        geometry.pendingDot?.let { (x, y) ->
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Accent.highlight.toArgb() }
            canvas.drawCircle(x, y, s * 0.022f, dot)
        }
        return bitmap
    }

    /** Rounded background for launchers below Android 12 (where Glance cornerRadius is ignored). */
    fun roundedBackground(widthPx: Int, heightPx: Int, radiusPx: Float): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Accent.background.toArgb() }
        Canvas(bitmap).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radiusPx, radiusPx, paint)
        return bitmap
    }

    private fun stroke(argb: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = argb
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun path(points: FloatArray): Path = Path().apply {
        if (points.size < 2) return@apply
        moveTo(points[0], points[1])
        var i = 2
        while (i + 1 < points.size) {
            lineTo(points[i], points[i + 1])
            i += 2
        }
    }
}
