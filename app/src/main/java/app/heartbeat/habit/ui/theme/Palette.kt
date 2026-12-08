package app.heartbeat.habit.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * All colours in the app, as the design-system tokens of the development guide:
 * bg = background, sf = surface, ln = line, ls = lineStrong, tx = text, t2 = textSecondary, ac = accent,
 * h1/h2 = highlight/highlight2, dim/dim2, on = onAccent, sk = skipped.
 * Every screen reads [Accent], so switching palette or mode recolours the whole app at once.
 */
data class HeartbeatPalette(
    val key: String,
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val line: Color,
    val lineStrong: Color,
    val text: Color,
    val textSecondary: Color,
    /** Done beat and main accent. */
    val accent: Color,
    /** Highlight 1..3, from warm to hottest (charge, flash, rolled count). On light palettes they read darker. */
    val highlight: Color,
    val highlight2: Color,
    val highlight3: Color,
    /** Dim beat colours (history line before the charge relights it, stem after landing). */
    val dim: Color,
    val dim2: Color,
    val onAccent: Color,
    /** Skipped beat. */
    val skipped: Color,
    /** Kintsugi gold seam and CPR tokens. */
    val gold: Color,
)

object Palettes {
    val Amber = HeartbeatPalette(
        key = "amber",
        isLight = false,
        background = Color(0xFF0F1218),
        surface = Color(0xFF171B24),
        line = Color(0xFF262C3A),
        lineStrong = Color(0xFF3A4254),
        text = Color(0xFFF4F1E8),
        textSecondary = Color(0xFFA3A9B8),
        accent = Color(0xFFFFB547),
        highlight = Color(0xFFFFD27A),
        highlight2 = Color(0xFFFFE7B3),
        highlight3 = Color(0xFFFFF4DC),
        dim = Color(0xFFB8741A),
        dim2 = Color(0xFF8A5A1C),
        onAccent = Color(0xFF2A1600),
        skipped = Color(0xFF8DB4E8),
        gold = Color(0xFFE8C15A),
    )

    val AmberLight = HeartbeatPalette(
        key = "amber",
        isLight = true,
        background = Color(0xFFF3EEE4),
        surface = Color(0xFFFFFCF6),
        line = Color(0xFFE2D9C8),
        lineStrong = Color(0xFFC9BCA5),
        text = Color(0xFF24201A),
        textSecondary = Color(0xFF6E6658),
        accent = Color(0xFFC77A0A),
        highlight = Color(0xFFB86E00),
        highlight2 = Color(0xFF9A5A00),
        highlight3 = Color(0xFF7A4600),
        dim = Color(0xFFDDB57A),
        dim2 = Color(0xFFE6CFA8),
        onAccent = Color(0xFFFFFFFF),
        skipped = Color(0xFF4F7CA8),
        gold = Color(0xFFB08A1E),
    )

    val NeonGreen = HeartbeatPalette(
        key = "neon",
        isLight = false,
        background = Color(0xFF0A0F0C),
        surface = Color(0xFF131A15),
        line = Color(0xFF222C26),
        lineStrong = Color(0xFF33423A),
        text = Color(0xFFEEF5EF),
        textSecondary = Color(0xFF9DADA2),
        accent = Color(0xFF45FF6B),
        highlight = Color(0xFF7DFF98),
        highlight2 = Color(0xFFB8FFC4),
        highlight3 = Color(0xFFE6FFEA),
        dim = Color(0xFF1E9E44),
        dim2 = Color(0xFF17642F),
        onAccent = Color(0xFF022A0C),
        skipped = Color(0xFFFF7AA8),
        gold = Color(0xFFE8D35A),
    )

    val NeonGreenLight = HeartbeatPalette(
        key = "neon",
        isLight = true,
        background = Color(0xFFF2F6F3),
        surface = Color(0xFFFFFFFF),
        line = Color(0xFFD8E2DB),
        lineStrong = Color(0xFFB7C7BC),
        text = Color(0xFF12201A),
        textSecondary = Color(0xFF5A6B60),
        accent = Color(0xFF0FA83A),
        highlight = Color(0xFF0B9131),
        highlight2 = Color(0xFF087527),
        highlight3 = Color(0xFF055A1D),
        dim = Color(0xFF8FD3A2),
        dim2 = Color(0xFFBFE6CA),
        onAccent = Color(0xFFFFFFFF),
        skipped = Color(0xFFD9467A),
        gold = Color(0xFFA88C12),
    )

    /** "amber" or "neon", dark or light. Unknown keys fall back to Amber. */
    fun of(key: String, light: Boolean): HeartbeatPalette = when (key) {
        "neon" -> if (light) NeonGreenLight else NeonGreen
        else -> if (light) AmberLight else Amber
    }
}

/** System (follow the phone), Dark or Light. */
enum class ThemeMode(val key: String, val title: String) {
    SYSTEM("system", "System"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    companion object {
        fun ofKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** The live palette. Compose reads it as snapshot state, so changing it recomposes and redraws everything. */
object ThemeState {
    var palette: HeartbeatPalette by mutableStateOf(Palettes.Amber)
}

/** THE colour switch: the current palette (Amber dark until changed in Appearance). */
val Accent: HeartbeatPalette get() = ThemeState.palette
