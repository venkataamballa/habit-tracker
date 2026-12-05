package app.heartbeat.habit.ui.orbit

import app.heartbeat.core.ComebackTier
import app.heartbeat.core.Day
import app.heartbeat.core.HeartLabel
import app.heartbeat.core.HeartState
import app.heartbeat.core.HeartStatus
import app.heartbeat.core.PulseParams
import app.heartbeat.core.Ritual
import java.time.LocalDate

/** Everything the Orbit screen draws. Built from the view model's HomeState (see [orbitState]). */
data class OrbitUiState(
    val habitName: String,
    /** The current lap's days (oldest first); the last one is today. */
    val ring: List<Day>,
    /** Slots on this lap's ring (30, or fewer for a short habit or the last lap). */
    val slots: Int = 30,
    /** Total beats since the habit began (the big number; Ember keeps them). */
    val totalBeats: Int,
    val currentStreak: Int,
    val todayLogged: Boolean,
    val today: LocalDate,
    /** How pronounced the heartbeat spikes are, 0.25..1 of full amplitude. Set in Settings. */
    val beatScale: Float = 1f,
    val heart: HeartStatus = HeartStatus(HeartState.WAITING, 0, 7, false),
    val dayLine: String = "",
    val cue: String? = null,
    val smallest: String? = null,
    val label: HeartLabel = HeartLabel.STEADY,
    val cprHeld: Int = 0,
    val gap: Int = 0,
    val tier: ComebackTier = ComebackTier.NONE,
    /** Today's ritual (null = plain tap). Pacemaker is handled on Orbit itself. */
    val ritual: Ritual? = null,
    val pulse: PulseParams? = null,
    /** CPR moment key per revived date. */
    val revivedMarks: Map<LocalDate, String> = emptyMap(),
    val stitched: Set<LocalDate> = emptySet(),
    /** Missed days an Ember comeback ended: drawn as a quiet ash trail. */
    val ashed: Set<LocalDate> = emptySet(),
    val finishedLaps: List<List<Day>> = emptyList(),
    val lubDubToday: Boolean = false,
    val fullCircleToday: Boolean = false,
    val checkDue: Boolean = false,
    val fullHeartDue: Boolean = false,
    val quietReplay: Ritual? = null,
    val reducedMotion: Boolean = false,
    val slowMotion: Boolean = false,
    val replayTick: Int = 0,
    val showSeed: Boolean = false,
    val endless: Boolean = false,
    /** Every day of this heart as G / R / P, for Full heart's unrolled year. */
    val heartStrip: String = "",
    val dayNumber: Int = 1,
    /** Today's line: greeting, the plan and a nudge that changes with the stage and the day. */
    val todayLine: String = "",
    /** 0..1, how warm the glow behind the ring is (grows with the stage). */
    val warmth: Float = 0f,
    /** First open of this day: the ring wakes up and the line fades in. */
    val welcomeDue: Boolean = false,
    /** How today felt, once tapped ("easy" / "okay" / "hard"). */
    val feelToday: String? = null,
    /** Today's beat was the small version. */
    val smallToday: Boolean = false,
    /** The weekly look-back, on the days it is due and not yet seen. */
    val week: app.heartbeat.core.WeekLook? = null,
    /** "Rest today" was chosen: today is paused (not a miss) unless it gets logged after all. */
    val restToday: Boolean = false,
    /** Rest / paused days in a row right before today; after 3 the one-tap rest points to Pause instead. */
    val restBefore: Int = 0,
    /** The feel question may be asked today: at most twice a week, never two days running, plus the day after a miss. */
    val feelDue: Boolean = true,
    /** The one-time "you can add a widget" tip has not been shown yet and there are a few beats already. */
    val widgetTipDue: Boolean = false,
)
