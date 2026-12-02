package app.heartbeat.habit.ui.orbit

import app.heartbeat.core.Day
import app.heartbeat.core.HeartState
import app.heartbeat.core.HeartStatus
import java.time.LocalDate

/** Everything the Orbit screen draws. Built by MainViewModel from Heartbeat / StatsCalculator. */
data class OrbitUiState(
    val habitName: String,
    /** 1-based day of the journey ("Day N of 365"). */
    val dayNumber: Int,
    val journeyLength: Int,
    /** The most recent days (up to Heartbeat.RING_DAYS), oldest first; last one is today. */
    val ring: List<Day>,
    /** Total beats in the whole journey (the big number). */
    val totalBeats: Int,
    val currentStreak: Int,
    val todayLogged: Boolean,
    val today: LocalDate,
    /** How pronounced the heartbeat spikes are, 0.25..1 of full amplitude. Set in Settings. */
    val beatScale: Float = 1f,
    /** Heart state and CPR bank (docs/HEART.md), from core HeartRules.status. Default keeps previews compiling. */
    val heart: HeartStatus = HeartStatus(HeartState.WAITING, 0, 7, false),
)
