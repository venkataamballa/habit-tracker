package app.heartbeat.habit

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.heartbeat.core.HeartRules
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.Journey
import app.heartbeat.core.Stats
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.HabitRepository
import app.heartbeat.habit.data.HeartbeatPrefs
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.reminder.ReminderScheduler
import app.heartbeat.habit.ui.orbit.OrbitUiState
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
import java.time.ZonedDateTime

/** Top-level destinations. First run is not a destination: it is shown whenever there is no habit. */
sealed interface Screen {
    data object Orbit : Screen
    data object Stats : Screen
    data object Settings : Screen
}

sealed interface MainUiState {
    /** Database not read yet: draw only the background. */
    data object Loading : MainUiState

    /** No habit saved yet. */
    data object FirstRun : MainUiState

    data class Ready(val habit: Habit, val orbit: OrbitUiState, val stats: Stats) : MainUiState
}

class MainViewModel(
    private val app: Application,
    private val repo: HabitRepository,
    private val prefs: HeartbeatPrefs = ServiceLocator.prefs(app),
) : ViewModel() {

    /** The current local date; advanced at midnight and re-checked on every resume. */
    private val today = MutableStateFlow(LocalDate.now())

    private val _screen = MutableStateFlow<Screen>(Screen.Orbit)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    val uiState: StateFlow<MainUiState> =
        combine(repo.habit, repo.logs, today, prefs.beatScale, prefs.revivedDays) { habit, logs, day, beatScale, revived ->
            if (habit == null) {
                MainUiState.FirstRun
            } else {
                val snap = Journey.snapshot(habit.startDate, logs, day, revived = revived)
                val stats = snap.stats
                MainUiState.Ready(
                    habit = habit,
                    orbit = OrbitUiState(
                        habitName = habit.name,
                        dayNumber = stats.dayNumber,
                        journeyLength = stats.journeyLength,
                        ring = snap.ring,
                        totalBeats = stats.totalBeats,
                        currentStreak = stats.currentStreak,
                        todayLogged = stats.todayLogged,
                        today = day,
                        beatScale = beatScale,
                        heart = snap.heart,
                    ),
                    stats = stats,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState.Loading)

    init {
        // Tick over at local midnight while the app is alive. delay() does not count deep sleep,
        // so MainActivity.onResume also calls refreshToday().
        viewModelScope.launch {
            while (isActive) {
                delay(Journey.millisUntilNextMidnight(ZonedDateTime.now()))
                refreshToday()
            }
        }
    }

    /** Re-read the clock (call on resume, after time-zone changes, ...). */
    fun refreshToday(): LocalDate {
        val now = LocalDate.now()
        if (today.value != now) today.value = now
        return now
    }

    // ---- navigation ----

    fun navigate(to: Screen) {
        _screen.value = to
    }

    /** Returns true when the back press was handled (i.e. we were not on Orbit). */
    fun back(): Boolean {
        if (_screen.value == Screen.Orbit) return false
        _screen.value = Screen.Orbit
        return true
    }

    // ---- actions ----

    /** Log today's beat. Ignored before the journey starts (such a log would never be drawn). */
    fun logToday() {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            if (!day.isBefore(habit.startDate)) repo.log(day, fixedLater = false)
        }
    }

    /** Undo today's beat (allowed until midnight: after that "today" is a new day). */
    fun undoToday() {
        val day = refreshToday()
        viewModelScope.launch { repo.unlog(day) }
    }

    /** Mark a missed past day as done. Ignored for today, future days, days before start or logged days. */
    fun fixDay(date: LocalDate) {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            val logged = repo.logs.first().mapTo(HashSet()) { it.date }
            if (Heartbeat.canFix(date, habit.startDate, day, logged)) repo.log(date, fixedLater = true)
        }
    }

    /** Undo a fix (snackbar "Undo"). Only removes logs that were fixed later. */
    fun undoFix(date: LocalDate) {
        viewModelScope.launch {
            val log = repo.logs.first().firstOrNull { it.date == date } ?: return@launch
            if (log.fixedLater) repo.unlog(date)
        }
    }

    /** Save from first run or settings, then (re)schedule the daily reminder. */
    fun saveHabit(habit: Habit) {
        val cleaned = habit.copy(name = habit.name.trim())
        viewModelScope.launch {
            repo.saveHabit(cleaned)
            ReminderScheduler.schedule(app, cleaned.reminderTime)
            _screen.value = Screen.Orbit
        }
    }

    /** Spend a CPR on a missed past day (docs/HEART.md). Ignored unless core HeartRules.canRevive allows it. */
    fun reviveDay(date: LocalDate) {
        val day = refreshToday()
        viewModelScope.launch {
            val habit = repo.habit.first() ?: return@launch
            val days = Heartbeat.days(habit.startDate, repo.logs.first(), day, prefs.revivedDays.first())
            if (HeartRules.canRevive(date, days)) prefs.revive(date)
        }
    }

    /** Undo a revive (snackbar "Undo"): the CPR goes back to the bank. */
    fun unrevive(date: LocalDate) {
        viewModelScope.launch { prefs.unrevive(date) }
    }

    /** Beat strength from the Settings slider; persisted immediately (no Save needed). */
    fun setBeatScale(scale: Float) {
        viewModelScope.launch { prefs.setBeatScale(scale) }
    }

    /** Restart the journey from today: deletes every log. */
    fun restart() {
        val day = refreshToday()
        viewModelScope.launch {
            prefs.clearRevived()
            repo.restart(day)
            _screen.value = Screen.Orbit
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                MainViewModel(app, ServiceLocator.repository(app))
            }
        }
    }
}
