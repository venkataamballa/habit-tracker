package app.heartbeat.habit.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import app.heartbeat.core.DayKind
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws the widgets' art with android.graphics. Bitmaps travel through Binder with every update; keep them small. */
object WidgetRenderer {
    const val MAX_PX = 300

    /** Dots style slots: the last 30 days. */
    const val DOTS = 30

    /**
     * Style A: [DOTS] dots round a circle, clockwise from 6 o'clock, oldest first, so today sits just before
     * 6 o'clock. Beats are full accent dots, CPR-saved days gold, missed days small ice-blue, paused days dim,
     * today a glowing ring until logged. Slots before the habit began are faint.
     */
    fun dots(kinds: List<DayKind>, sizePx: Int, pal: HeartbeatPalette): Bitmap {
        val px = sizePx.coerceIn(48, MAX_PX)
        val s = px.toFloat()
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = s / 2f
        val radius = s * 0.40f
        val shown = kinds.takeLast(DOTS)
        val offset = DOTS - shown.size
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = s * 0.012f }
        for (slot in 0 until DOTS) {
            // 6 o'clock is +90° in screen coordinates; clockwise means increasing angle.
            val a = PI / 2 + (slot + 0.5) / DOTS * 2 * PI
            val x = c + (radius * cos(a)).toFloat()
            val y = c + (radius * sin(a)).toFloat()
            val kind = shown.getOrNull(slot - offset)
            val isToday = slot == DOTS - 1 && kind == DayKind.PENDING
            when {
                kind == null -> { fill.color = pal.line.toArgb(); canvas.drawCircle(x, y, s * 0.012f, fill) }
                isToday -> {
                    fill.color = pal.accent.copy(alpha = 0.25f).toArgb(); canvas.drawCircle(x, y, s * 0.040f, fill)
                    ring.color = pal.highlight.toArgb(); canvas.drawCircle(x, y, s * 0.022f, ring)
                }
                kind == DayKind.BEAT -> {
                    if (slot == DOTS - 1) { fill.color = pal.accent.copy(alpha = 0.3f).toArgb(); canvas.drawCircle(x, y, s * 0.045f, fill) }
                    fill.color = pal.accent.toArgb(); canvas.drawCircle(x, y, s * 0.026f, fill)
                }
                kind == DayKind.REVIVED -> { fill.color = pal.gold.toArgb(); canvas.drawCircle(x, y, s * 0.022f, fill) }
                kind == DayKind.SKIPPED -> { fill.color = pal.skipped.toArgb(); canvas.drawCircle(x, y, s * 0.013f, fill) }
                kind == DayKind.PAUSED -> { fill.color = pal.dim2.toArgb(); canvas.drawCircle(x, y, s * 0.013f, fill) }
                else -> { fill.color = pal.lineStrong.toArgb(); canvas.drawCircle(x, y, s * 0.014f, fill) }
            }
        }
        return bitmap
    }

    /**
     * Style D: the last 7 days as one heartbeat line, oldest left. A beat is a lub-dub spike, a missed day a
     * flat ice-blue stretch, a CPR day a small gold bump, today pending a glowing dot at the end.
     */
    fun ecg(kinds: List<DayKind>, widthPx: Int, heightPx: Int, pal: HeartbeatPalette): Bitmap {
        val w = widthPx.coerceIn(48, MAX_PX)
        val h = heightPx.coerceIn(16, MAX_PX)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val days = 7
        val shown = kinds.takeLast(days)
        val offset = days - shown.size
        val seg = w.toFloat() / days
        val base = h * 0.68f
        val amp = h * 0.58f
        fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = Paint.Style.STROKE; strokeWidth = width
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val lineW = h * 0.06f
        for (i in 0 until days) {
            val x0 = i * seg
            val kind = shown.getOrNull(i - offset)
            val path = Path().apply { moveTo(x0, base) }
            val paint: Paint
            when (kind) {
                DayKind.BEAT -> {
                    path.lineTo(x0 + seg * 0.30f, base)
                    path.lineTo(x0 + seg * 0.38f, base - amp)
                    path.lineTo(x0 + seg * 0.46f, base + amp * 0.25f)
                    path.lineTo(x0 + seg * 0.54f, base - amp * 0.45f)
                    path.lineTo(x0 + seg * 0.62f, base)
                    path.lineTo(x0 + seg, base)
                    paint = stroke(pal.accent.toArgb(), lineW)
                }
                DayKind.REVIVED -> {
                    path.lineTo(x0 + seg * 0.4f, base)
                    path.lineTo(x0 + seg * 0.5f, base - amp * 0.3f)
                    path.lineTo(x0 + seg * 0.6f, base)
                    path.lineTo(x0 + seg, base)
                    paint = stroke(pal.gold.toArgb(), lineW)
                }
                DayKind.SKIPPED -> { path.lineTo(x0 + seg, base); paint = stroke(pal.skipped.toArgb(), lineW * 0.8f) }
                DayKind.PENDING -> {
                    path.lineTo(x0 + seg * 0.5f, base)
                    paint = stroke(pal.lineStrong.toArgb(), lineW * 0.8f)
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent.copy(alpha = 0.3f).toArgb() }
                    canvas.drawCircle(x0 + seg * 0.5f, base, h * 0.14f, glow)
                    glow.color = pal.highlight.toArgb()
                    canvas.drawCircle(x0 + seg * 0.5f, base, h * 0.06f, glow)
                }
                else -> { path.lineTo(x0 + seg, base); paint = stroke(pal.line.toArgb(), lineW * 0.6f) }
            }
            canvas.drawPath(path, paint)
        }
        return bitmap
    }

    /** Rounded background for launchers below Android 12 (where Glance cornerRadius is ignored). */
    fun roundedBackground(widthPx: Int, heightPx: Int, radiusPx: Float, pal: HeartbeatPalette): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.background.toArgb() }
        Canvas(bitmap).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radiusPx, radiusPx, paint)
        return bitmap
    }
}
