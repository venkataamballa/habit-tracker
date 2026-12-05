package app.heartbeat.habit.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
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

    /** Largest side of the wide widgets' art; big bitmaps travel as shared memory, so this is safe. */
    const val MAX_WIDE_PX = 900

    private fun warm(pal: HeartbeatPalette, x0: Float, y0: Float, x1: Float, y1: Float): Shader =
        LinearGradient(x0, y0, x1, y1, pal.accent.toArgb(), pal.highlight.toArgb(), Shader.TileMode.CLAMP)

    private fun fillPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun strokePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND
    }

    /**
     * "Arc" (small widget): up to [DOTS] days round one ring, clockwise from 6 o'clock, oldest first. Every run
     * of beats is one clean arc, a missed day is a small ice-blue dot in the gap, a paused day a dim dot, a
     * CPR-saved day a gold arc, and today is an open glowing circle until it is logged. Drawn on a 200-unit grid.
     */
    fun arc(kinds: List<DayKind>, sizePx: Int, pal: HeartbeatPalette): Bitmap {
        val px = sizePx.coerceIn(48, 480)
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(px / 200f, px / 200f)
        val c = 100f
        val r = 86f
        val box = RectF(c - r, c - r, c + r, c + r)
        val step = 360f / DOTS
        val shown = kinds.takeLast(DOTS)
        canvas.drawCircle(c, c, r, strokePaint(pal.line.toArgb(), 9f))
        fun run(from: Int, to: Int, kind: DayKind) {
            val start = 90f + from * step + 3f
            val sweep = (to - from + 1) * step - 6f
            val paint = strokePaint(if (kind == DayKind.REVIVED) pal.gold.toArgb() else pal.accent.toArgb(), 9f)
            if (kind == DayKind.BEAT) {
                canvas.drawArc(box, start, sweep, false, strokePaint(pal.accent.copy(alpha = 0.18f).toArgb(), 15f))
                paint.shader = warm(pal, 30f, 170f, 170f, 30f)
            }
            canvas.drawArc(box, start, sweep, false, paint)
        }
        var from = -1
        for (i in 0..shown.size) {
            val kind = shown.getOrNull(i)
            val prev = shown.getOrNull(i - 1)
            val joins = kind != null && kind == prev && (kind == DayKind.BEAT || kind == DayKind.REVIVED)
            if (!joins) {
                if (from >= 0 && prev != null) run(from, i - 1, prev)
                from = if (kind == DayKind.BEAT || kind == DayKind.REVIVED) i else -1
            }
        }
        shown.forEachIndexed { i, kind ->
            val a = (PI / 2 + (i + 0.5) / DOTS * 2 * PI)
            val x = c + (r * cos(a)).toFloat()
            val y = c + (r * sin(a)).toFloat()
            when (kind) {
                DayKind.SKIPPED -> canvas.drawCircle(x, y, 2.4f, fillPaint(pal.skipped.toArgb()))
                DayKind.PAUSED -> canvas.drawCircle(x, y, 2.2f, fillPaint(pal.dim2.toArgb()))
                DayKind.PENDING -> {
                    canvas.drawCircle(x, y, 11f, fillPaint(pal.accent.copy(alpha = 0.24f).toArgb()))
                    canvas.drawCircle(x, y, 6f, fillPaint(pal.background.toArgb()))
                    canvas.drawCircle(x, y, 6f, strokePaint(pal.highlight.toArgb(), 2.4f))
                }
                else -> Unit
            }
        }
        return bitmap
    }

    private fun letterPaint(pal: HeartbeatPalette, today: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = (if (today) pal.text else pal.textSecondary).toArgb()
        textSize = 11.5f
        textAlign = Paint.Align.CENTER
        typeface = if (today) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    /**
     * "Bars" (wide widget): the last 7 days as upright capsules, oldest left, with the weekday letter under
     * each. A beat fills, a missed day is an empty capsule with a low ice-blue stub, today is a glowing outline.
     * Drawn on a 196 x 100 grid; [letters] has one weekday letter per day.
     */
    fun bars(kinds: List<DayKind>, letters: List<String>, widthPx: Int, pal: HeartbeatPalette): Bitmap {
        val w = widthPx.coerceIn(96, MAX_WIDE_PX)
        val h = (w * 100f / 196f).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(w / 196f, w / 196f)
        val days = 7
        val shown = kinds.takeLast(days)
        val offset = days - shown.size
        val bw = 18f
        val gap = 10f
        val top = 4f
        val bottom = 78f
        for (i in 0 until days) {
            val x = 5f + i * (bw + gap)
            val kind = shown.getOrNull(i - offset)
            val box = RectF(x, top, x + bw, bottom)
            val inner = RectF(x + 1f, top + 1f, x + bw - 1f, bottom - 1f)
            when (kind) {
                DayKind.BEAT -> canvas.drawRoundRect(box, 9f, 9f, fillPaint(pal.accent.toArgb()).apply { shader = warm(pal, x, bottom, x + bw, top) })
                DayKind.REVIVED -> canvas.drawRoundRect(box, 9f, 9f, fillPaint(pal.gold.toArgb()))
                DayKind.SKIPPED -> {
                    canvas.drawRoundRect(inner, 8f, 8f, strokePaint(pal.lineStrong.toArgb(), 2f))
                    canvas.drawRoundRect(RectF(x + 1f, bottom - 21f, x + bw - 1f, bottom - 1f), 8f, 8f, fillPaint(pal.skipped.toArgb()))
                }
                DayKind.PENDING -> {
                    canvas.drawRoundRect(RectF(x - 3f, top - 3f, x + bw + 3f, bottom + 3f), 12f, 12f, fillPaint(pal.accent.copy(alpha = 0.16f).toArgb()))
                    canvas.drawRoundRect(inner, 8f, 8f, fillPaint(pal.background.toArgb()))
                    canvas.drawRoundRect(inner, 8f, 8f, strokePaint(pal.highlight.toArgb(), 2.2f))
                }
                null -> canvas.drawRoundRect(inner, 8f, 8f, strokePaint(pal.line.toArgb(), 1.5f))
                else -> canvas.drawRoundRect(inner, 8f, 8f, strokePaint(pal.dim2.toArgb(), 2f))
            }
            val letter = letters.getOrNull(i - offset) ?: ""
            canvas.drawText(letter, x + bw / 2f, 96f, letterPaint(pal, i == days - 1))
        }
        return bitmap
    }

    /**
     * "Thread" (wide widget): the last 7 days as dots on one dotted line, oldest left, weekday letter under
     * each. Days done in a row are joined by a solid line, a missed day is a hollow ice-blue dot, today is the
     * open glowing circle. Drawn on a 300 x 66 grid.
     */
    fun thread(kinds: List<DayKind>, letters: List<String>, widthPx: Int, pal: HeartbeatPalette): Bitmap {
        val w = widthPx.coerceIn(96, MAX_WIDE_PX)
        val h = (w * 66f / 300f).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(w / 300f, w / 300f)
        val days = 7
        val shown = kinds.takeLast(days)
        val offset = days - shown.size
        val x0 = 20f
        val dx = (300f - 40f) / (days - 1)
        val y = 22f
        fun kindAt(i: Int) = shown.getOrNull(i - offset)
        fun done(k: DayKind?) = k == DayKind.BEAT || k == DayKind.REVIVED
        canvas.drawLine(x0, y, x0 + dx * (days - 1), y, strokePaint(pal.lineStrong.toArgb(), 2f).apply { pathEffect = DashPathEffect(floatArrayOf(0.1f, 7f), 0f) })
        for (i in 0 until days - 1) {
            if (done(kindAt(i)) && done(kindAt(i + 1))) {
                canvas.drawLine(x0 + dx * i, y, x0 + dx * (i + 1), y, strokePaint(pal.accent.toArgb(), 3.6f).apply { shader = warm(pal, x0 + dx * i, y, x0 + dx * (i + 1), y - 1f) })
            }
        }
        for (i in 0 until days) {
            val x = x0 + dx * i
            when (kindAt(i)) {
                DayKind.BEAT -> canvas.drawCircle(x, y, 9.5f, fillPaint(pal.accent.toArgb()).apply { shader = warm(pal, x - 9f, y + 9f, x + 9f, y - 9f) })
                DayKind.REVIVED -> canvas.drawCircle(x, y, 8.5f, fillPaint(pal.gold.toArgb()))
                DayKind.SKIPPED -> {
                    canvas.drawCircle(x, y, 7.5f, fillPaint(pal.background.toArgb()))
                    canvas.drawCircle(x, y, 7.5f, strokePaint(pal.skipped.toArgb(), 2.2f))
                }
                DayKind.PENDING -> {
                    canvas.drawCircle(x, y, 15f, fillPaint(pal.accent.copy(alpha = 0.2f).toArgb()))
                    canvas.drawCircle(x, y, 9.5f, fillPaint(pal.background.toArgb()))
                    canvas.drawCircle(x, y, 9.5f, strokePaint(pal.highlight.toArgb(), 2.6f))
                }
                null -> canvas.drawCircle(x, y, 2.5f, fillPaint(pal.line.toArgb()))
                else -> {
                    canvas.drawCircle(x, y, 7.5f, fillPaint(pal.background.toArgb()))
                    canvas.drawCircle(x, y, 7.5f, strokePaint(pal.dim2.toArgb(), 2f))
                }
            }
            canvas.drawText(letters.getOrNull(i - offset) ?: "", x, 60f, letterPaint(pal, i == days - 1))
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
