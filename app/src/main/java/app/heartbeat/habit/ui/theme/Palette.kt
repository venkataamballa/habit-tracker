package app.heartbeat.habit.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * All colours in the app. The accent is ONE swappable token: change [Accent] to
 * [Palettes.NeonGreen] (or another palette) and the whole app, widget and
 * notification follow. Values are from the V1 plan ("Look" table).
 */
data class HeartbeatPalette(
    val background: Color,
    val surface: Color,
    val line: Color,
    val lineStrong: Color,
    val text: Color,
    val textSecondary: Color,
    /** Done beat and main accent. */
    val accent: Color,
    /** Highlight 1..3, from warm to near-white (charge, flash, rolled count). */
    val highlight: Color,
    val highlight2: Color,
    val highlight3: Color,
    /** Dim beat colours (history line before the charge relights it, stem after landing). */
    val dim: Color,
    val dim2: Color,
    val onAccent: Color,
    /** Skipped beat. */
    val skipped: Color,
)

object Palettes {
    val Amber = HeartbeatPalette(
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
    )

    val NeonGreen = HeartbeatPalette(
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
    )
}

/** THE colour switch. Amber until venkat picks. */
val Accent: HeartbeatPalette = Palettes.Amber
