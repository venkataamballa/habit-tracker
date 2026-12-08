package app.heartbeat.habit.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.heartbeat.core.DayKind
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The four wallpaper designs venkat asked to offer (8 Dec 2026): every day of the chosen length is in the picture. */
enum class WallpaperStyle(val key: String, val title: String, val about: String) {
    GRID("grid", "Day grid", "Every day of your habit is one dot."),
    RING("ring", "Ring", "One tick for every day round a ring, with your count inside."),
    THREAD("thread", "Thread", "Your days as beads on one winding thread."),
    SUNRISE("sunrise", "Sunrise", "A sun that rises a little with every beat."),
    ;

    companion object {
        fun ofKey(key: String?): WallpaperStyle = entries.firstOrNull { it.key == key } ?: GRID
    }
}

/** What a wallpaper is drawn from. [days] has one entry per day of the whole length; null = a day still ahead. */
data class WallpaperScene(
    val days: List<DayKind?>,
    /** Index of today in [days], or -1 when today is outside the picture. */
    val today: Int,
    /** Habit name to print under the art, or empty for none. */
    val name: String = "",
) {
    val beats: Int get() = days.count { it == DayKind.BEAT }
}

/**
 * Draws a wallpaper with android.graphics on a 220-unit-wide grid (the same numbers as the agreed mock-ups).
 * The lock-screen picture sits low, clear of the clock; the home-screen picture sits higher and is half as
 * bright so app icons stay readable.
 */
object WallpaperRenderer {
    private const val UNITS = 220f

    fun render(style: WallpaperStyle, scene: WallpaperScene, widthPx: Int, heightPx: Int, pal: HeartbeatPalette, home: Boolean): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(32)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bg = pal.background
        val top = lift(bg, 0.05f)
        val bottom = lift(bg, -0.02f)
        val back = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(top.toArgb(), bg.toArgb(), bottom.toArgb()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), back)
        if (scene.days.isEmpty()) return bitmap

        val s = w / UNITS
        val unitsH = h / s
        canvas.save()
        canvas.scale(s, s)
        if (home) canvas.saveLayerAlpha(0f, 0f, UNITS, unitsH, 128)
        val cy = unitsH * when {
            style == WallpaperStyle.SUNRISE -> if (home) 0.48f else 0.64f
            home -> 0.40f
            else -> 0.62f
        }
        val d = Draw(canvas, pal, bg)
        val bottomY = when (style) {
            WallpaperStyle.GRID -> d.grid(scene, cy)
            WallpaperStyle.RING -> d.ring(scene, cy)
            WallpaperStyle.THREAD -> d.thread(scene, cy)
            WallpaperStyle.SUNRISE -> d.sunrise(scene, cy, unitsH)
        }
        if (scene.name.isNotBlank()) {
            val name = if (scene.name.length > 30) scene.name.take(29).trimEnd() + "…" else scene.name
            d.text(name, UNITS / 2f, bottomY + 20f, 11.5f, pal.textSecondary.toArgb(), bold = false)
        }
        if (home) canvas.restore()
        canvas.restore()
        return bitmap
    }

    private fun lift(c: Color, by: Float): Color =
        Color((c.red + by).coerceIn(0f, 1f), (c.green + by * 1.1f).coerceIn(0f, 1f), (c.blue + by * 1.6f).coerceIn(0f, 1f))

    private class Draw(val canvas: Canvas, val pal: HeartbeatPalette, val bg: Color) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val accent = pal.accent.toArgb()
        val ice = pal.skipped.toArgb()
        val faint = pal.lineStrong.toArgb()
        val hi = pal.highlight2.toArgb()

        fun dot(x: Float, y: Float, r: Float, color: Int) {
            fill.shader = null; fill.color = color
            canvas.drawCircle(x, y, r, fill)
        }

        fun ringMark(x: Float, y: Float, r: Float, width: Float, color: Int) {
            stroke.shader = null; stroke.pathEffect = null; stroke.color = color; stroke.strokeWidth = width
            canvas.drawCircle(x, y, r, stroke)
        }

        fun glow(x: Float, y: Float, r: Float, alpha: Float = 0.5f) {
            fill.shader = RadialGradient(x, y, r, pal.accent.copy(alpha = alpha).toArgb(), pal.accent.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, r, fill)
            fill.shader = null
        }

        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {
            stroke.shader = null; stroke.pathEffect = null; stroke.color = color; stroke.strokeWidth = width
            canvas.drawLine(x1, y1, x2, y2, stroke)
        }

        fun text(t: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean) {
            fill.shader = null; fill.color = color; fill.textSize = size; fill.textAlign = Paint.Align.CENTER
            fill.typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            canvas.drawText(t, x, y, fill)
        }

        /** One day as a round mark of nominal radius [r]. */
        fun day(kind: DayKind?, isToday: Boolean, x: Float, y: Float, r: Float) {
            if (isToday) glow(x, y, r * 2.5f)
            when (kind) {
                DayKind.BEAT -> {
                    dot(x, y, r, accent)
                    if (isToday) ringMark(x, y, r * 1.05f, max(0.8f, r * 0.3f), hi)
                }
                DayKind.REVIVED -> dot(x, y, r * 0.8f, pal.gold.toArgb())
                DayKind.SKIPPED -> ringMark(x, y, r * 0.78f, max(0.8f, r * 0.28f), ice)
                DayKind.PAUSED -> dot(x, y, r * 0.5f, pal.dim2.toArgb())
                DayKind.PENDING -> {
                    dot(x, y, r * 1.05f, bg.toArgb())
                    ringMark(x, y, r * 1.05f, max(1f, r * 0.36f), hi)
                }
                null -> dot(x, y, max(0.9f, r * 0.34f), faint)
            }
        }

        /** Columns that give the largest cells inside a 168 x 250 box. */
        fun columns(n: Int): Int {
            var best = 7
            var bestCell = 0f
            for (cols in 5..24) {
                val rows = ceil(n / cols.toFloat()).toInt()
                val cell = min(168f / cols, 250f / rows)
                if (cell > bestCell + 0.01f) { bestCell = cell; best = cols }
            }
            return if (n <= 28) min(7, n) else best
        }

        fun grid(scene: WallpaperScene, cy: Float): Float {
            val n = scene.days.size
            val cols = columns(n)
            val rows = ceil(n / cols.toFloat()).toInt()
            val cell = min(min(168f / cols, 250f / rows), 28f)
            val x0 = UNITS / 2f - cols * cell / 2f + cell / 2f
            val y0 = cy - rows * cell / 2f + cell / 2f
            scene.days.forEachIndexed { i, kind ->
                day(kind, i == scene.today, x0 + (i % cols) * cell, y0 + (i / cols) * cell, cell * 0.3f)
            }
            return y0 + (rows - 1) * cell + cell / 2f
        }

        fun ring(scene: WallpaperScene, cy: Float): Float {
            val n = scene.days.size
            val radius = 82f
            val width = (2 * PI.toFloat() * radius / n * 0.5f).coerceIn(0.9f, 3.6f)
            scene.days.forEachIndexed { i, kind ->
                // Clockwise from 6 o'clock, like the home ring.
                val a = PI / 2 + (i + 0.5) / n * 2 * PI
                val c = cos(a).toFloat()
                val sn = sin(a).toFloat()
                val isToday = i == scene.today
                val len = when (kind) {
                    DayKind.BEAT, DayKind.PENDING -> 13f
                    DayKind.REVIVED -> 9f
                    DayKind.SKIPPED -> 5f
                    else -> 2.5f
                }
                val color = when (kind) {
                    DayKind.BEAT -> if (isToday) hi else accent
                    DayKind.PENDING -> hi
                    DayKind.REVIVED -> pal.gold.toArgb()
                    DayKind.SKIPPED -> ice
                    DayKind.PAUSED -> pal.dim2.toArgb()
                    null -> faint
                }
                val x2 = UNITS / 2f + c * (radius + len)
                val y2 = cy + sn * (radius + len)
                if (isToday) glow(x2, y2, 12f)
                line(UNITS / 2f + c * radius, cy + sn * radius, x2, y2, width, color)
            }
            text(scene.beats.toString(), UNITS / 2f, cy + 12f, 50f, pal.text.toArgb(), bold = true)
            text(if (scene.beats == 1) "beat" else "beats", UNITS / 2f, cy + 31f, 11.5f, pal.textSecondary.toArgb(), bold = false)
            return cy + radius + 13f
        }

        fun thread(scene: WallpaperScene, cy: Float): Float {
            val n = scene.days.size
            val cols = columns(n)
            val rows = ceil(n / cols.toFloat()).toInt()
            val cw = min(168f / cols, 26f)
            val rh = min(250f / rows, 26f)
            val x0 = UNITS / 2f - (cols - 1) * cw / 2f
            val y0 = cy - (rows - 1) * rh / 2f
            fun x(i: Int): Float { val r = i / cols; val c = i % cols; return x0 + (if (r % 2 == 1) cols - 1 - c else c) * cw }
            fun y(i: Int): Float = y0 + (i / cols) * rh
            val rr = min(cw, rh) * 0.26f
            // The whole thread, dotted and faint.
            val path = Path()
            for (i in 0 until n) if (i == 0) path.moveTo(x(i), y(i)) else path.lineTo(x(i), y(i))
            stroke.shader = null; stroke.color = faint; stroke.strokeWidth = 1f
            stroke.pathEffect = DashPathEffect(floatArrayOf(0.1f, max(2.4f, rr * 1.1f)), 0f)
            canvas.drawPath(path, stroke)
            stroke.pathEffect = null
            // Days in a row are joined by a lit stretch.
            for (i in 0 until n - 1) {
                if (scene.days[i] == DayKind.BEAT && scene.days[i + 1] == DayKind.BEAT) {
                    line(x(i), y(i), x(i + 1), y(i + 1), max(1f, rr * 0.5f), accent)
                }
            }
            scene.days.forEachIndexed { i, kind ->
                if (kind != null) {
                    if (kind == DayKind.SKIPPED) dot(x(i), y(i), rr * 0.8f, bg.toArgb())
                    day(kind, i == scene.today, x(i), y(i), rr)
                }
            }
            return y0 + (rows - 1) * rh + rr
        }

        fun sunrise(scene: WallpaperScene, cy: Float, unitsH: Float): Float {
            val n = scene.days.size
            val f = (scene.beats.toFloat() / n).coerceIn(0f, 1f)
            val horizon = cy + 48f
            val sr = 64f
            val sunY = horizon + sr - f * sr * 2.05f
            // Where the sun will be on the last day.
            stroke.shader = null; stroke.color = faint; stroke.strokeWidth = 1f
            stroke.pathEffect = DashPathEffect(floatArrayOf(1.5f, 5f), 0f)
            canvas.drawCircle(UNITS / 2f, horizon - sr * 1.05f, sr, stroke)
            stroke.pathEffect = null
            glow(UNITS / 2f, sunY, sr * 2.3f, 0.25f + f * 0.25f)
            canvas.save()
            canvas.clipRect(0f, 0f, UNITS, horizon)
            fill.shader = RadialGradient(UNITS / 2f, sunY, sr, intArrayOf(hi, accent, pal.dim.toArgb()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(UNITS / 2f, sunY, sr, fill)
            fill.shader = null
            canvas.restore()
            fill.color = bg.copy(alpha = 0.92f).toArgb()
            canvas.drawRect(0f, horizon, UNITS, unitsH, fill)
            // The horizon is the days.
            val left = 22f
            val right = 198f
            val width = ((right - left) / n * 0.5f).coerceIn(0.7f, 2f)
            scene.days.forEachIndexed { i, kind ->
                val x = left + (right - left) * (i + 0.5f) / n
                val len = when (kind) {
                    DayKind.BEAT -> 9f
                    DayKind.PENDING -> 12f
                    DayKind.REVIVED -> 6f
                    DayKind.SKIPPED -> 3f
                    else -> 2f
                }
                val color = when (kind) {
                    DayKind.BEAT -> if (i == scene.today) hi else accent
                    DayKind.PENDING -> hi
                    DayKind.REVIVED -> pal.gold.toArgb()
                    DayKind.SKIPPED -> ice
                    DayKind.PAUSED -> pal.dim2.toArgb()
                    null -> faint
                }
                line(x, horizon, x, horizon + len, width, color)
            }
            if (scene.today >= 0) {
                text("Day ${scene.today + 1} of $n", UNITS / 2f, horizon + 38f, 11.5f, pal.textSecondary.toArgb(), bold = false)
            }
            return horizon + 40f
        }
    }
}
