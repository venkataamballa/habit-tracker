package app.heartbeat.habit

import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.heartbeat.core.BeatLog
import app.heartbeat.core.ComebackTier
import app.heartbeat.core.CprMoment
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartEngine
import app.heartbeat.core.HeartFacts
import app.heartbeat.core.HeartReport
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.Journey
import app.heartbeat.core.PulseEngine
import app.heartbeat.core.Ritual
import app.heartbeat.core.RitualPicker
import app.heartbeat.core.Seed
import app.heartbeat.core.Stats
import app.heartbeat.core.StatsCalculator
import app.heartbeat.habit.data.AppClock
import app.heartbeat.habit.data.AutomaticityCheck
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.HabitRepository
import app.heartbeat.habit.data.HeartbeatPrefs
import app.heartbeat.habit.data.PrefsState
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.dev.Dev
import app.heartbeat.habit.dev.DevOverrides
import app.heartbeat.habit.reminder.ReminderScheduler
import app.heartbeat.habit.ui.theme.Palettes
import app.heartbeat.habit.ui.theme.ThemeMode
import app.heartbeat.habit.ui.theme.ThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Top-level destinations. First run is not a destination: it is shown whenever there is no habit. */
sealed interface Screen {
    data object Orbit : Screen
    data object Stats : Screen
    data object Settings : Screen
    data object History : Screen
    data object Appearance : Screen
    data object Comeback : Screen

    /** Day 1, right after Start: hold to give the first beat. */
    data object FirstBeat : Screen

    /** Today's ritual. [replay] plays it again without logging (Revived quietly · Replay, ? cards). */
    data class RitualScreen(val ritual: Ritual, val replay: Boolean = false) : Screen
}

/** Everything Orbit home and the screens off it draw. Built from facts only, never stored. */
data class HomeState(
    val habit: Habit,
    val prefs: PrefsState,
    val report: HeartReport,
    /** The current lap's days (lap start .. today), oldest first. */
    val ring: List<app.heartbeat.core.Day>,
    val finishedLaps: List<List<app.heartbeat.core.Day>>,
    val pulse: app.heartbeat.core.PulseParams,
    /** Today's ritual, or null for the plain tap. Pacemaker when Recovering. */
    val ritual: Ritual?,
    val checks: List<AutomaticityCheck>,
    /** Today is a day-21 / day-66 / monthly check day, logged, and not answered yet. */
    val checkDue: Boolean,
    /** Today is the last day (or an endless anniversary), logged, and Full heart not shown yet. */
    val fullHeartDue: Boolean,
    /** Logged from the notification or widget on a ritual day: "Revived quietly · Replay". */
    val quietReplay: Ritual?,
    val stats: Stats,
    val today: LocalDate,
    val logs: List<BeatLog>,
)

sealed interface MainUiState {
    data object Loading : MainUiState
    data object FirstRun : MainUiState
    data class Ready(val home: HomeState) : MainUiState
}

/** A CPR moment to play on Orbit: the missed days just saved. */
data class CprEvent(val moment: CprMoment, val dates: List<LocalDate>)

class MainViewModel(
    private val app: Application,
    private val repo: HabitRepository,
    private val prefs: HeartbeatPrefs = ServiceLocator.prefs(app),
) : ViewModel() {

    /** The current local date; advanced at midnight and re-checked on every resume. */
    private val today = MutableStateFlow(AppClock.today())

    private val _screen = MutableStateFlow<Screen>(Screen.Orbit)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _cprEvent = MutableStateFlow<CprEvent?>(null)
    val cprEvent: StateFlow<CprEvent?> = _cprEvent.asStateFlow()

    /** Bumped to make Orbit play the pulse again (dev replay). */
    private val _devTick = MutableStateFlow(0)

    val uiState: StateFlow<MainUiState> =
        combine(repo.habit, repo.logs, repo.checks, prefs.state, today) { habit, logs, checks, p, day ->
            if (habit == null) MainUiState.FirstRun else MainUiState.Ready(build(habit, logs, checks, p, day))
        }.stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState.Loading)

    private var spending = false

    /** Set by the widget on a ritual day; consumed once the home state is ready. */
    @Volatile private var openRitualPending = false

    fun openRitualWhenReady() {
        openRitualPending = true
        val s = uiState.value
        if (s is MainUiState.Ready && s.home.report.autoSpend.isEmpty()) {
            openRitualPending = false
            val r = s.home.ritual
            if (r != null && r != Ritual.PACEMAKER && !s.home.report.todayLogged) _screen.value = Screen.RitualScreen(r)
        }
    }

    init {
        viewModelScope.launch {
            while (isActive) {
                // Re-check at least every second so the dev fast clock (and speed changes) roll the day on time.
                delay(AppClock.realMillisUntilNextMidnight().coerceAtMost(if (AppClock.daySeconds != null) 1_000L else 60_000L))
                refreshToday()
            }
        }
        // Theme follows the prefs (and the phone's dark mode on "System").
        viewModelScope.launch { prefs.state.collect { applyTheme(it); refreshToday() } }
        // CPR catches a miss: spend automatically on opening when it covers the whole gap.
        viewModelScope.launch {
            uiState.collect { s ->
                if (s is MainUiState.Ready && s.home.report.autoSpend.isNotEmpty() && !spending) spend(s.home)
                if (s is MainUiState.Ready && openRitualPending && s.home.report.autoSpend.isEmpty()) {
                    openRitualPending = false
                    val r = s.home.ritual
                    if (r != null && r != Ritual.PACEMAKER && !s.home.report.todayLogged) _screen.value = Screen.RitualScreen(r)
                }
            }
        }
    }

    private fun build(habit: Habit, logs: List<BeatLog>, checks: List<AutomaticityCheck>, p: PrefsState, day: LocalDate): HomeState =
        HomeBuilder.build(habit, logs, checks, p, day, devOn = Dev.tools.isOn(app))

    private fun spend(home: HomeState) {
        spending = true
        val dates = home.report.autoSpend
        viewModelScope.launch {
            try {
                val p = prefs.current()
                val chosen = CprMoment.ofKey(p.cprMoment)
                val forced = if (Dev.tools.isOn(app)) DevOverrides.moment?.let(CprMoment::ofKey) else null
                val moment = forced ?: RitualPicker.moment(chosen, Seed.day(HABIT_ID, home.today) + 7, CprMoment.ofKey(p.lastMoment))
                prefs.update { s -> s.copy(revived = s.revived + dates.associateWith { moment.key }, lastMoment = moment.key) }
                _cprEvent.value = CprEvent(moment, dates)
            } finally {
                spending = false
            }
        }
    }

    fun cprEventDone() {
        _cprEvent.value = null
    }

    fun refreshToday(): LocalDate {
        val now = AppClock.today()
        if (today.value != now) today.value = now
        return now
    }

    /** Re-read the phone's dark mode (call on resume / configuration change). */
    fun refreshTheme() {
        viewModelScope.launch { applyTheme(prefs.current()) }
    }

    private fun applyTheme(p: PrefsState) {
        val systemDark = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (ThemeMode.ofKey(p.mode)) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        ThemeState.palette = Palettes.of(p.palette, light = !dark)
    }

    // ---- navigation ----

    fun navigate(to: Screen) {
        _screen.value = to
    }

    fun back(): Boolean {
        val s = _screen.value
        if (s == Screen.Orbit) return false
        _screen.value = when (s) {
            Screen.Appearance, Screen.Comeback -> Screen.Settings
            else -> Screen.Orbit
        }
        return true
    }

    // ---- logging ----

    /** Log today's beat (plain tap, Pacemaker, or a finished ritual). */
    fun logToday(source: String = BeatLog.SOURCE_TAP) {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            if (day.isBefore(habit.startDate)) return@launch
            repo.log(day, fixedLater = false, source = source)
        }
    }

    /**
     * A ritual finished (or "Just log today"). Logs today with the ritual as source, keeps the pick, and
     * applies its lasting effect: Stitch marks the gap as mended. Ember keeps the ring: its gap is drawn as an ash trail.
     */
    fun completeRitual(ritual: Ritual) {
        val day = refreshToday()
        viewModelScope.launch {
            val s = uiState.value as? MainUiState.Ready ?: return@launch
            val home = s.home
            if (home.report.todayLogged) return@launch
            val gap = home.report.gapDates
            prefs.update { p ->
                var n = p.copy(picks = p.picks + (day to ritual.key), seen = p.seen + "intro")
                if (ritual == Ritual.STITCH) n = n.copy(stitched = n.stitched + gap)
                n
            }
            repo.log(day, fixedLater = false, source = ritual.key)
        }
    }

    /** Keep today's ritual pick (so reopening shows the same one). */
    fun rememberPick(ritual: Ritual) {
        val day = refreshToday()
        viewModelScope.launch { prefs.update { it.copy(picks = it.picks + (day to ritual.key)) } }
    }

    /** Undo today's beat; the same ritual comes back. Ember and Stitch effects are undone too. */
    fun undoToday() {
        val day = refreshToday()
        viewModelScope.launch {
            val s = uiState.value as? MainUiState.Ready ?: return@launch
            val log = s.home.logs.firstOrNull { it.date == day }
            if (log?.source == Ritual.STITCH.key) {
                val lastBeat = s.home.logs.filter { it.date.isBefore(day) }.maxOfOrNull { it.date }
                prefs.update { p -> p.copy(stitched = p.stitched.filterTo(HashSet()) { lastBeat == null || !it.isAfter(lastBeat) }) }
            }
            repo.unlog(day)
            prefs.update { p -> if (day in p.feels) p.copy(feels = p.feels - day) else p }
        }
    }

    /** Mark a missed past day done ("I did it"), up to 7 days back. */
    fun fixDay(date: LocalDate) {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            val logged = repo.logs.first().mapTo(HashSet()) { it.date }
            if (Heartbeat.canFix(date, habit.startDate, day, logged) && !date.isBefore(day.minusDays(FIX_DAYS))) {
                repo.log(date, fixedLater = true, source = BeatLog.SOURCE_BACKFILL)
            }
        }
    }

    fun undoFix(date: LocalDate) {
        viewModelScope.launch {
            val log = repo.logs.first().firstOrNull { it.date == date } ?: return@launch
            if (log.fixedLater) repo.unlog(date)
        }
    }

    // ---- habit ----

    fun saveHabit(habit: Habit) {
        val cleaned = habit.copy(name = habit.name.trim())
        val isNew = uiState.value is MainUiState.FirstRun
        viewModelScope.launch {
            repo.saveHabit(cleaned)
            ReminderScheduler.schedule(app, cleaned.reminderTime)
            _screen.value = when {
                _screen.value == Screen.Settings -> Screen.Settings
                isNew && !cleaned.startDate.isAfter(AppClock.today()) -> Screen.FirstBeat
                else -> Screen.Orbit
            }
        }
    }

    fun setLength(days: Int?) {
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            repo.saveHabit(habit.copy(lengthDays = days))
        }
    }

    fun answerCheck(answers: List<Int>) {
        val day = refreshToday()
        viewModelScope.launch {
            repo.addCheck(AutomaticityCheck(day, answers))
            prefs.update { it.copy(shown = it.shown + "check:${day.toEpochDay()}") }
        }
    }

    fun markShown(key: String) {
        viewModelScope.launch { prefs.update { it.copy(shown = it.shown + key) } }
    }

    /** The one optional tap after logging: how today felt. */
    fun setFeel(key: String) {
        val day = refreshToday()
        viewModelScope.launch { prefs.update { it.copy(feels = it.feels + (day to key)) } }
    }

    fun markSeen(card: String) {
        viewModelScope.launch { prefs.update { it.copy(seen = it.seen + card) } }
    }

    /** Full heart: "Keep it beating" goes endless. */
    fun keepBeating() {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            repo.saveHabit(habit.copy(lengthDays = null))
            prefs.update { it.copy(shown = it.shown + "fullheart:${day.toEpochDay()}") }
        }
    }

    /** Pause from today for [days] days (1..14). Paused days are not misses; the end date moves back. */
    fun pause(days: Int) {
        val day = refreshToday()
        val n = days.coerceIn(1, 14)
        viewModelScope.launch {
            val add = (0 until n).map { day.plusDays(it.toLong()) }
            prefs.update { it.copy(paused = it.paused + add) }
        }
    }

    /** End a pause: today and later are no longer paused. */
    fun endPause() {
        val day = refreshToday()
        viewModelScope.launch { prefs.update { p -> p.copy(paused = p.paused.filterTo(HashSet()) { it.isBefore(day) }) } }
    }

    /** "I was unwell": the missed days of the last 7 become paused days. */
    fun unwell() {
        val day = refreshToday()
        viewModelScope.launch {
            val s = uiState.value as? MainUiState.Ready ?: return@launch
            val missed = s.home.report.heartDays
                .filter { it.kind == DayKind.SKIPPED && !it.date.isBefore(day.minusDays(FIX_DAYS)) }
                .map { it.date }
            if (missed.isNotEmpty()) prefs.update { it.copy(paused = it.paused + missed) }
        }
    }

    fun setBeatScale(scale: Float) {
        viewModelScope.launch { prefs.setBeatScale(scale) }
    }

    fun setLook(palette: String, mode: String) {
        viewModelScope.launch { prefs.update { it.copy(palette = palette, mode = mode) } }
    }

    fun setRitualsOn(on: Boolean) {
        viewModelScope.launch { prefs.update { it.copy(ritualsOn = on) } }
    }

    /** "Day ends at": the hour a new day starts (0 = midnight .. 4). */
    fun setDayEndsHour(hour: Int) {
        val h = hour.coerceIn(0, 4)
        AppClock.dayEndsHour = h
        viewModelScope.launch { prefs.update { it.copy(dayEndsHour = h) }; refreshToday() }
    }

    fun setTapInsteadOfHold(on: Boolean) {
        viewModelScope.launch { prefs.update { it.copy(tapInsteadOfHold = on) } }
    }

    fun setCprMoment(key: String?) {
        viewModelScope.launch { prefs.update { it.copy(cprMoment = key) } }
    }

    /** Restart from today: clears every beat and heart extra. */
    fun restart() {
        val day = refreshToday()
        viewModelScope.launch {
            prefs.clearHeart()
            repo.restart(day)
            _screen.value = Screen.Orbit
        }
    }

    /** Delete the habit, beats and reminder: back to First run. */
    fun deleteHabit() {
        viewModelScope.launch {
            prefs.clearHeart()
            repo.deleteAll()
            ReminderScheduler.schedule(app, null)
            _screen.value = Screen.Orbit
        }
    }

    // ---- dev tools (only reachable while developer mode is on) ----

    /** Replace the history with [pattern] (G beat, R missed, P paused; oldest first, ending yesterday). */
    fun devFillHistory(pattern: String, lengthDays: Int?) {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: Habit("Read 10 pages", day, null)
            val start = day.minusDays(pattern.length.toLong())
            val logs = ArrayList<BeatLog>()
            val paused = HashSet<LocalDate>()
            pattern.forEachIndexed { i, c ->
                val d = start.plusDays(i.toLong())
                if (c == 'G' || c == 'B') logs += BeatLog(d, source = "dev")
                if (c == 'P') paused += d
            }
            prefs.clearHeart()
            prefs.update { it.copy(paused = paused) }
            val length = when {
                lengthDays == null -> habit.lengthDays
                lengthDays < 0 -> null
                else -> lengthDays
            }
            repo.saveHabit(habit.copy(startDate = start, heartStart = null, lengthDays = length))
            repo.replaceLogs(logs)
        }
    }

    fun devResetFirstTime() {
        viewModelScope.launch { prefs.update { it.copy(seen = emptySet(), shown = emptySet()) } }
    }

    fun devTick() {
        _devTick.value++
    }

    companion object {
        /** One habit in v1; the id seeds the daily pulse and picks. */
        const val HABIT_ID = 1L
        const val FIX_DAYS = 7L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                MainViewModel(app, ServiceLocator.repository(app))
            }
        }
    }
}

/** Builds the whole home state from stored facts. Pure, so tests and screenshots can use it. */
object HomeBuilder {
    fun build(habit: Habit, logs: List<BeatLog>, checks: List<AutomaticityCheck>, p: PrefsState, day: LocalDate, devOn: Boolean = false): HomeState {
        val facts = HeartFacts(
            start = habit.startDate,
            logs = logs,
            today = day,
            revived = p.revived.keys,
            paused = p.paused,
            heartStart = habit.heartStart,
            lengthDays = habit.lengthDays,
        )
        val report = HeartEngine.report(facts)
        val seed = Seed.day(MainViewModel.HABIT_ID, day)
        val ritual = if (report.todayLogged) {
            p.picks[day]?.let(Ritual::ofKey)
        } else {
            todaysRitual(report, p, seed, day, devOn)
        }
        var pulse = PulseEngine.forDay(MainViewModel.HABIT_ID, day)
        if (devOn) {
            DevOverrides.character?.let { pulse = pulse.copy(character = it) }
            DevOverrides.landing?.let { pulse = pulse.copy(landing = it) }
        }
        val todayLog = logs.firstOrNull { it.date == day }
        val quiet = if (todayLog != null && (todayLog.source == BeatLog.SOURCE_NOTIFICATION || todayLog.source == BeatLog.SOURCE_WIDGET) &&
            "quiet:${day.toEpochDay()}" !in p.shown
        ) {
            val before = HeartEngine.report(facts.copy(logs = logs.filter { it.date != day }))
            if (before.tier == ComebackTier.NONE || before.tier == ComebackTier.ONE_DAY || !p.ritualsOn) null
            else todaysRitual(before, p, seed, day, false)
        } else {
            null
        }
        val checkDue = report.todayLogged && app.heartbeat.core.Automaticity.isCheckDay(report.dayNumber) &&
            checks.none { it.date == day } && "check:${day.toEpochDay()}" !in p.shown
        val fullHeartDue = report.todayLogged && (report.isLastDay || report.isAnniversary) &&
            "fullheart:${day.toEpochDay()}" !in p.shown
        return HomeState(
            habit = habit,
            prefs = p,
            report = report,
            ring = HeartEngine.ringDays(report),
            finishedLaps = HeartEngine.finishedLaps(report),
            pulse = pulse,
            ritual = ritual,
            checks = checks,
            checkDue = checkDue,
            fullHeartDue = fullHeartDue,
            quietReplay = quiet,
            stats = StatsCalculator.compute(report.heartDays, report.effectiveLength ?: report.dayNumber),
            today = day,
            logs = logs,
        )
    }

    /** Stored pick for today if it still fits today's tier, else a fresh seeded pick avoiding the last one. */
    fun todaysRitual(r: HeartReport, p: PrefsState, seed: Long, day: LocalDate, devOn: Boolean): Ritual? {
        if (devOn) DevOverrides.ritual?.let { return it }
        if (!p.ritualsOn) return null
        val stored = p.picks[day]?.let(Ritual::ofKey)
        val wantPacemaker = r.pacemakerToday
        if (stored != null) {
            val fits = if (stored == Ritual.PACEMAKER) wantPacemaker else stored.tier == r.tier
            if (fits) return stored
        }
        val last = p.picks.filterKeys { it.isBefore(day) }.maxByOrNull { it.key }?.value?.let(Ritual::ofKey)
        return RitualPicker.pick(r.tier, wantPacemaker, seed, last)
    }
}
