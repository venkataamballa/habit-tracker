package app.heartbeat.habit.smoke

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.heartbeat.core.Ritual
import app.heartbeat.habit.ui.ritual.Badge
import app.heartbeat.habit.ui.ritual.RitualFrame
import app.heartbeat.habit.ui.ritual.SceneData
import app.heartbeat.habit.ui.ritual.frame
import app.heartbeat.habit.ui.ritual.ritualScene
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import app.heartbeat.habit.ui.theme.Palettes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws every ritual at each phase of its gesture and ending (as the screen tree shows them) into one contact
 * sheet per ritual: build/screens/ritual-sheet-*.png. Also a crash check for every scene in every phase.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RitualScenesTest {
    private val data = SceneData(
        name = "Read 20 pages",
        dayLine = "Day 18 of 66",
        past17 = "GRGGGGGGGRGGGGGRR",
        ring = "GGRGGGGGGRGGGGRRR" + "T" + "U".repeat(12),
        todaySlot = 17,
        before = 13,
        after = 14,
        badgeBefore = Badge.FAINT,
        badgeAfter = Badge.STEADY,
    )

    private fun f(
        clock: Float = 1f, hold: Float = 0f, holding: Boolean = false, r: Float = -1f, count: Int = 0,
        times: List<Float> = emptyList(), value: Float = 0f, inhaling: Boolean = true,
        swipeFrom: Float = Float.NaN, swipeAt: Float = Float.NaN, nudge: Float = 99f,
    ) = RitualFrame(clock, hold, holding, r, count, times, value, inhaling, 0f, 0f, swipeFrom, swipeAt, nudge)

    private fun phases(r: Ritual): List<Pair<String, RitualFrame>> = when (r) {
        Ritual.PLUCK -> listOf(
            "idle" to f(clock = .2f), "hold .5" to f(hold = .5f, holding = true), "taut" to f(hold = 1f, holding = true, clock = 2.3f),
            "r .1" to f(r = .1f), "r .4" to f(r = .4f), "r .9" to f(r = .9f), "r 1.6" to f(r = 1.6f), "r 2.6" to f(r = 2.6f),
        )
        Ritual.LISTEN -> listOf(
            "far" to f(value = 8f, clock = .3f), "dragging" to f(value = 14f, holding = true, clock = 1.5f), "found" to f(value = 17f, clock = 2.1f),
            "r .1" to f(value = 17f, r = .1f), "r .5" to f(value = 17f, r = .5f), "r 1.0" to f(value = 17f, r = 1f),
            "r 1.6" to f(value = 17f, r = 1.6f), "r 2.6" to f(value = 17f, r = 2.6f),
        )
        Ritual.SHOCK -> listOf(
            "idle" to f(), "charge" to f(hold = .5f, holding = true), "ready" to f(hold = 1f, holding = true),
            "shock" to f(r = .08f), "pause" to f(r = .5f), "beat" to f(r = .95f), "count" to f(r = 1.3f), "done" to f(r = 2.2f),
        )
        Ritual.DROP -> listOf(
            "idle" to f(), "hold .5" to f(hold = .5f, holding = true), "ready" to f(hold = 1f, holding = true),
            "fall" to f(r = .2f), "splash" to f(r = .55f), "fire" to f(r = 1.0f), "land" to f(r = 1.4f), "done" to f(r = 2.2f),
        )
        Ritual.STITCH -> listOf(
            "idle" to f(), "sew .3" to f(value = .3f, holding = true), "sew .8" to f(value = .8f, holding = true),
            "pull" to f(value = 1f, r = .5f), "tight" to f(value = 1f, r = .9f), "wave" to f(value = 1f, r = 1.5f),
            "today" to f(value = 1f, r = 2.1f), "done" to f(value = 1f, r = 2.9f),
        )
        Ritual.BREATHE -> listOf(
            "idle" to f(), "in .5" to f(value = .5f, holding = true), "in full" to f(value = 1f, holding = true),
            "out" to f(value = .5f, inhaling = false, count = 0), "2nd in" to f(value = .7f, holding = true, count = 2, clock = 8f),
            "r .3" to f(count = 3, r = .3f, clock = 12f), "r .6" to f(count = 3, r = .6f, clock = 12.3f), "done" to f(count = 3, r = 1.5f, clock = 13f),
        )
        Ritual.LANTERN -> listOf(
            "idle" to f(), "hold .5" to f(hold = .5f, holding = true), "ready" to f(hold = 1f, holding = true),
            "rise" to f(r = .5f), "rise 2" to f(r = 1.2f), "arrive" to f(r = 1.9f), "wave" to f(r = 2.3f), "done" to f(r = 2.9f),
        )
        Ritual.PACEMAKER -> listOf(
            "wait" to f(clock = .5f), "ring" to f(clock = 1.0f), "1 tap" to f(clock = 1.3f, times = listOf(1.12f), count = 1),
            "2 taps" to f(clock = 2.5f, times = listOf(1.12f, 2.24f), count = 2),
            "3 taps" to f(clock = 3.45f, times = listOf(1.12f, 2.24f, 3.36f), count = 3, r = .1f),
            "lub" to f(clock = 3.85f, times = listOf(1.12f, 2.24f, 3.36f), count = 3, r = .5f),
            "dub" to f(clock = 4.15f, times = listOf(1.12f, 2.24f, 3.36f), count = 3, r = .8f),
            "done" to f(clock = 5f, times = listOf(1.12f, 2.24f, 3.36f), count = 3, r = 1.6f),
        )
        Ritual.EMBER -> listOf(
            "idle" to f(clock = .2f), "swipe" to f(clock = 1f, swipeFrom = 760f, swipeAt = 670f),
            "1 breath" to f(clock = 1.4f, count = 1, times = listOf(1.1f)),
            "r .2" to f(clock = 3.6f, count = 3, times = listOf(1.1f, 2.2f, 3.4f), r = .2f),
            "rise" to f(clock = 4.4f, count = 3, times = listOf(1.1f, 2.2f, 3.4f), r = 1.0f),
            "heart" to f(clock = 5.2f, count = 3, times = listOf(1.1f, 2.2f, 3.4f), r = 1.8f),
            "beat" to f(clock = 6.1f, count = 3, times = listOf(1.1f, 2.2f, 3.4f), r = 2.72f),
            "ring" to f(clock = 7.4f, count = 3, times = listOf(1.1f, 2.2f, 3.4f), r = 4.0f),
        )
    }

    @Test
    fun sheets() {
        Ritual.entries.forEach { sheet(it, Palettes.Amber, "dark") }
        listOf(Ritual.PLUCK, Ritual.LANTERN, Ritual.DROP).forEach { sheet(it, Palettes.AmberLight, "light") }
        sheet(Ritual.SHOCK, Palettes.NeonGreen, "neon")
    }

    private fun sheet(r: Ritual, pal: HeartbeatPalette, tag: String) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val density = Density(1f)
        val tm = TextMeasurer(createFontFamilyResolver(ctx), density, LayoutDirection.Ltr)
        val cw = 390f; val ch = 760f; val cols = 4
        val ps = phases(r)
        val rows = (ps.size + cols - 1) / cols
        val w = (cw * cols + 8 * (cols - 1)).toInt(); val h = ((ch + 24) * rows).toInt()
        val img = ImageBitmap(w, h)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(w.toFloat(), h.toFloat())) {
            drawRect(pal.line)
            ps.forEachIndexed { i, (label, fr) ->
                val x = (i % cols) * (cw + 8); val y = (i / cols) * (ch + 24) + 24
                drawRect(pal.background, androidx.compose.ui.geometry.Offset(x, y), Size(cw, ch))
                inset(x, y, w - x - cw, h - y - ch) {
                    clipRect { frame(pal, tm) { ritualScene(r, data, fr) } }
                }
                val l = tm.measure(label)
                drawText(l, color = pal.text, topLeft = androidx.compose.ui.geometry.Offset(x + 4, y - 22))
            }
        }
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "ritual-sheet-${r.key}-$tag.png").outputStream().use { img.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
