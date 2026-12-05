package app.heartbeat.habit

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import app.heartbeat.core.PulseCharacter
import app.heartbeat.core.Ritual
import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.heartbeat.core.BeatLog
import app.heartbeat.core.HeartEngine
import app.heartbeat.core.TodayLine
import app.heartbeat.core.WeeklyLook
import app.heartbeat.core.HeartStatus
import app.heartbeat.core.HeartRules
import app.heartbeat.habit.data.AppClock
import app.heartbeat.habit.dev.Dev
import app.heartbeat.habit.dev.DevHost
import app.heartbeat.habit.dev.DevOverrides
import app.heartbeat.habit.ui.orbit.animationsOff
import app.heartbeat.habit.reminder.ReminderNotifications
import app.heartbeat.habit.ui.history.HistoryScreen
import app.heartbeat.habit.ui.orbit.OrbitActions
import app.heartbeat.habit.ui.orbit.OrbitScreen
import app.heartbeat.habit.ui.orbit.OrbitUiState
import app.heartbeat.habit.ui.ritual.RitualHost
import app.heartbeat.habit.ui.setup.AppearanceScreen
import app.heartbeat.habit.ui.setup.ComebackScreen
import app.heartbeat.habit.ui.setup.FirstRunScreen
import app.heartbeat.habit.ui.setup.SettingsActions
import app.heartbeat.habit.ui.setup.SettingsScreen
import app.heartbeat.habit.ui.stats.StatsScreen
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.widget.refreshWidgetsAsync

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this, MainViewModel.Factory)[MainViewModel::class.java]
        setContent { HeartbeatRoot(viewModel) }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** The widget on a ritual day opens the app straight into today's ritual. */
    private fun handleIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_RITUAL, false) == true) {
            intent.removeExtra(EXTRA_OPEN_RITUAL)
            viewModel.openRitualWhenReady()
        }
    }

    companion object {
        const val EXTRA_OPEN_RITUAL = "app.heartbeat.habit.extra.OPEN_RITUAL"
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshToday()
        viewModel.refreshTheme()
    }
}

/** Maps the view model's home state onto what Orbit draws. */
/** Asked on [FEEL_ASK] days: at most twice in any 7 days and not two days running; always on the day after a miss. */
internal fun feelDue(shown: Set<String>, epoch: Long, gap: Int): Boolean {
    if (gap > 0) return true
    val asked = shown.mapNotNull { it.removePrefix(FEEL_ASK).takeIf { rest -> rest != it }?.toLongOrNull() }.filter { it in (epoch - 6) until epoch }
    return asked.size < 2 && (epoch - 1) !in asked
}

internal const val FEEL_ASK = "feelask:"

/** Marker for the one-time home tip that offers a widget. */
internal const val WIDGET_TIP = "widgettip"

fun orbitState(h: HomeState): OrbitUiState {
    val r = h.report
    val epoch = h.today.toEpochDay()
    val resting = h.today in h.prefs.paused && !r.todayLogged
    val restBefore = r.days.dropLast(1).takeLastWhile { it.kind == app.heartbeat.core.DayKind.PAUSED }.size
    val devOn = DevOverrides.reducedMotion || DevOverrides.slowMotion || DevOverrides.showSeed
    return OrbitUiState(
        habitName = h.habit.name,
        ring = h.ring,
        slots = r.lap.slots,
        totalBeats = r.totalBeats,
        currentStreak = r.streak,
        todayLogged = r.todayLogged,
        today = h.today,
        beatScale = h.prefs.beatScale,
        heart = HeartRules.status(r.days).let { HeartStatus(it.state, it.cprAvailable, it.nextCprIn, it.cprJustEarnedToday) },
        dayLine = r.dayLine,
        cue = h.habit.cue,
        smallest = h.habit.smallest,
        label = r.label,
        cprHeld = r.cprHeld,
        gap = r.gap,
        tier = r.tier,
        ritual = h.ritual,
        pulse = h.pulse,
        revivedMarks = h.prefs.revived,
        stitched = h.prefs.stitched,
        ashed = HeartEngine.emberGap(r),
        finishedLaps = h.finishedLaps,
        lubDubToday = HeartEngine.lubDubToday(r),
        fullCircleToday = HeartEngine.fullCircleToday(r),
        checkDue = h.checkDue,
        fullHeartDue = h.fullHeartDue,
        quietReplay = h.quietReplay,
        reducedMotion = devOn && DevOverrides.reducedMotion,
        slowMotion = devOn && DevOverrides.slowMotion,
        replayTick = DevOverrides.replayTick,
        showSeed = devOn && DevOverrides.showSeed,
        endless = h.habit.lengthDays == null,
        heartStrip = r.heartDays.joinToString("") { d ->
            when (d.kind) {
                app.heartbeat.core.DayKind.SKIPPED -> "R"
                app.heartbeat.core.DayKind.PAUSED -> "P"
                app.heartbeat.core.DayKind.PENDING -> ""
                else -> "G"
            }
        },
        dayNumber = r.dayNumber,
        todayLine = when {
            r.todayLogged -> TodayLine.line(r.dayNumber, h.habit.cue, h.habit.smallest, h.habit.why, AppClock.now().hour, true)
            resting -> "Rest today. Your heart is waiting."
            restBefore > 0 -> "Feeling better? Log today, or tap today on the ring to rest one more day."
            else -> TodayLine.line(r.dayNumber, h.habit.cue, h.habit.smallest, h.habit.why, AppClock.now().hour, false)
        },
        restToday = resting,
        feelDue = feelDue(h.prefs.shown, epoch, r.gap),
        widgetTipDue = h.ritual == null && r.totalBeats >= 3 && WIDGET_TIP !in h.prefs.shown,
        restBefore = restBefore,
        warmth = TodayLine.warmth(r.dayNumber),
        welcomeDue = h.ring.isNotEmpty() && !r.todayLogged && "welcome:$epoch" !in h.prefs.shown,
        feelToday = h.prefs.feels[h.today],
        smallToday = h.logs.any { it.date == h.today && it.source == BeatLog.SOURCE_SMALL },
        week = if (h.ritual == null && WeeklyLook.due(r.dayNumber) && "week:$epoch" !in h.prefs.shown) {
            WeeklyLook.compute(r.days, h.logs, h.prefs.feels, !h.habit.smallest.isNullOrBlank())
        } else {
            null
        },
    )
}

/**
 * Root of the UI. Applies the theme from the live palette and the system-bar insets once here, so screens
 * do not add their own inset padding.
 */
@Composable
fun HeartbeatRoot(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val cprEvent by viewModel.cprEvent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val light = Accent.isLight
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val c = WindowCompat.getInsetsController(window, view)
        c.isAppearanceLightStatusBars = light
        c.isAppearanceLightNavigationBars = light
    }

    val host = remember(viewModel) { ViewModelDevHost(viewModel, context.applicationContext) }
    host.screenName = when {
        state is MainUiState.FirstRun -> "First run"
        else -> screenTitle(screen)
    }

    HeartbeatTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Accent.background, contentColor = Accent.text) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                val still = remember(context) { animationsOff(context) } || DevOverrides.reducedMotion
                // Setup hands over to the app (and back, when a habit is deleted) with a cross-fade, never a cut.
                AnimatedContent(
                    targetState = state,
                    transitionSpec = {
                        if (still || initialState is MainUiState.Loading) EnterTransition.None togetherWith ExitTransition.None
                        else fadeIn(tween(360, delayMillis = 80)) togetherWith fadeOut(tween(240))
                    },
                    contentKey = { it::class },
                    modifier = Modifier.fillMaxSize(),
                    label = "state",
                ) { s ->
                when (s) {
                    MainUiState.Loading -> Unit
                    MainUiState.FirstRun -> FirstRunScreen(onDone = viewModel::saveHabit)
                    is MainUiState.Ready -> {
                        host.home = s.home
                        BackHandler(enabled = screen != Screen.Orbit) { viewModel.back() }
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = { screenTransition(initialState, targetState, still) },
                            contentKey = { it::class },
                            modifier = Modifier.fillMaxSize(),
                            label = "screen",
                        ) { sc ->
                            // A screen that is on its way out keeps the data it last showed, so it does not
                            // jump to a new state (a finished revival, a deleted day) while it fades.
                            val held = remember { arrayOf(s.home) }
                            if (sc == screen) held[0] = s.home
                            val home = held[0]
                            when (sc) {
                                Screen.Orbit -> OrbitScreen(
                                    state = orbitState(home),
                                    actions = OrbitActions(
                                        onLog = { src -> viewModel.logToday(src) },
                                        onUndo = viewModel::undoToday,
                                        onFixDay = viewModel::fixDay,
                                        onUndoFix = viewModel::undoFix,
                                        onOpenStats = { viewModel.navigate(Screen.Stats) },
                                        onOpenSettings = { viewModel.navigate(Screen.Settings) },
                                        onOpenHistory = { viewModel.navigate(Screen.History) },
                                        onOpenRitual = { r, replay -> viewModel.navigate(Screen.RitualScreen(r, replay)) },
                                        onAnswerCheck = viewModel::answerCheck,
                                        onDismissCheck = { viewModel.markShown("check:${home.today.toEpochDay()}") },
                                        onKeepBeating = viewModel::keepBeating,
                                        onNewHabit = viewModel::deleteHabit,
                                        onDismissFullHeart = { viewModel.markShown("fullheart:${home.today.toEpochDay()}") },
                                        onDismissQuiet = { viewModel.markShown("quiet:${home.today.toEpochDay()}") },
                                        onCprEventDone = viewModel::cprEventDone,
                                        onSeen = viewModel::markSeen,
                                        onFeel = viewModel::setFeel,
                                        onFeelAsked = { viewModel.markShown(FEEL_ASK + home.today.toEpochDay()) },
                                        onRestToday = { viewModel.pause(1) },
                                        onEndRest = viewModel::endPause,
                                        onWelcomeShown = { viewModel.markShown("welcome:${home.today.toEpochDay()}") },
                                        onWeekSeen = { viewModel.markShown("week:${home.today.toEpochDay()}") },
                                        onWidgetTipSeen = { viewModel.markShown(WIDGET_TIP) },
                                    ),
                                    cprEvent = cprEvent,
                                    seen = home.prefs.seen,
                                )
                                is Screen.RitualScreen -> RitualHost(
                                    ritual = sc.ritual,
                                    replay = sc.replay,
                                    home = home,
                                    onRemember = viewModel::rememberPick,
                                    onComplete = viewModel::completeRitual,
                                    onSeen = viewModel::markSeen,
                                    onFixDay = viewModel::fixDay,
                                    onClose = { viewModel.navigate(Screen.Orbit) },
                                )
                                Screen.Stats -> StatsScreen(
                                    stats = home.stats,
                                    habitName = home.habit.name,
                                    home = home,
                                    onBack = { viewModel.back() },
                                )
                                Screen.History -> HistoryScreen(home = home, onBack = { viewModel.back() })
                                Screen.Settings -> SettingsScreen(
                                    home = home,
                                    actions = SettingsActions(
                                        onSave = viewModel::saveHabit,
                                        onRestart = viewModel::restart,
                                        onDelete = viewModel::deleteHabit,
                                        onBack = { viewModel.back() },
                                        onBeatScaleChange = viewModel::setBeatScale,
                                        onLength = viewModel::setLength,
                                        onOpenAppearance = { viewModel.navigate(Screen.Appearance) },
                                        onOpenComeback = { viewModel.navigate(Screen.Comeback) },
                                        onDayEnds = viewModel::setDayEndsHour,
                                    ),
                                )
                                Screen.Appearance -> AppearanceScreen(
                                    palette = home.prefs.palette,
                                    mode = home.prefs.mode,
                                    onChange = viewModel::setLook,
                                    onBack = { viewModel.back() },
                                )
                                Screen.FirstBeat -> app.heartbeat.habit.ui.moments.FirstBeatScreen(
                                    name = home.habit.name,
                                    lengthLine = home.report.dayLine.substringAfter(" of ", "").let { if (it.isEmpty()) "No end date" else "$it days, one beat at a time" },
                                    onLog = { viewModel.logToday() },
                                    onDone = { viewModel.navigate(Screen.Orbit) },
                                )
                                Screen.Comeback -> ComebackScreen(
                                    home = home,
                                    onRitualsOn = viewModel::setRitualsOn,
                                    onTapInstead = viewModel::setTapInsteadOfHold,
                                    onCprMoment = viewModel::setCprMoment,
                                    onPause = viewModel::pause,
                                    onEndPause = viewModel::endPause,
                                    onUnwell = viewModel::unwell,
                                    onBack = { viewModel.back() },
                                )
                            }
                        }
                    }
                }
                }
                Dev.tools.Overlay(host)
            }
        }
    }
}

/** How deep a screen sits: home 0, its pages 1, their sub-pages 2. Revivals and the first beat are "moments". */
private fun depth(s: Screen): Int? = when (s) {
    Screen.Orbit -> 0
    Screen.Stats, Screen.Settings, Screen.History -> 1
    Screen.Appearance, Screen.Comeback -> 2
    Screen.FirstBeat, is Screen.RitualScreen -> null
}

/**
 * One transition for the whole app, so no screen cuts or snaps. Going deeper, the new page drifts in from the
 * right while the old one fades; coming back, it mirrors. Moments (revivals, first beat) cross-fade with home,
 * because their ring already sits exactly on the home ring.
 */
private fun screenTransition(from: Screen, to: Screen, still: Boolean): ContentTransform {
    if (still) return (EnterTransition.None togetherWith ExitTransition.None)
    val a = depth(from)
    val b = depth(to)
    val ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val transform = if (a == null || b == null) {
        fadeIn(tween(360, easing = LinearOutSlowInEasing)) togetherWith fadeOut(tween(360))
    } else {
        val dir = if (b >= a) 1 else -1
        (fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(tween(320, easing = ease)) { dir * it / 9 }) togetherWith
            (fadeOut(tween(140)) + slideOutHorizontally(tween(320, easing = ease)) { -dir * it / 14 })
    }
    return transform
}

private fun screenTitle(s: Screen): String = when (s) {
    Screen.Orbit -> "Orbit home"
    Screen.Stats -> "Stats"
    Screen.Settings -> "Settings"
    Screen.History -> "History"
    Screen.Appearance -> "Appearance"
    Screen.Comeback -> "Revivals"
    Screen.FirstBeat -> "First beat"
    is Screen.RitualScreen -> "Revival: ${s.ritual.title}" + if (s.replay) " (replay)" else ""
}

/** Material3 theme mapped onto the live palette so stock components match. */
@Composable
fun HeartbeatTheme(content: @Composable () -> Unit) {
    val a = Accent
    val scheme = if (a.isLight) {
        lightColorScheme(
            primary = a.accent, onPrimary = a.onAccent, primaryContainer = a.surface, onPrimaryContainer = a.accent,
            secondary = a.highlight, onSecondary = a.onAccent, secondaryContainer = a.surface, onSecondaryContainer = a.text,
            tertiary = a.skipped, onTertiary = a.background, background = a.background, onBackground = a.text,
            surface = a.surface, onSurface = a.text, surfaceVariant = a.surface, onSurfaceVariant = a.textSecondary,
            surfaceTint = a.surface, outline = a.lineStrong, outlineVariant = a.line, scrim = a.text,
            surfaceContainerLowest = a.surface, surfaceContainerLow = a.surface, surfaceContainer = a.surface,
            surfaceContainerHigh = a.surface, surfaceContainerHighest = a.line,
        )
    } else {
        darkColorScheme(
            primary = a.accent, onPrimary = a.onAccent, primaryContainer = a.surface, onPrimaryContainer = a.accent,
            secondary = a.highlight, onSecondary = a.onAccent, secondaryContainer = a.surface, onSecondaryContainer = a.text,
            tertiary = a.skipped, onTertiary = a.background, background = a.background, onBackground = a.text,
            surface = a.surface, onSurface = a.text, surfaceVariant = a.surface, onSurfaceVariant = a.textSecondary,
            surfaceTint = a.surface, inverseSurface = a.lineStrong, inverseOnSurface = a.text, inversePrimary = a.accent,
            outline = a.lineStrong, outlineVariant = a.line, scrim = a.background, surfaceBright = a.lineStrong,
            surfaceDim = a.background, surfaceContainerLowest = a.background, surfaceContainerLow = a.surface,
            surfaceContainer = a.surface, surfaceContainerHigh = a.surface, surfaceContainerHighest = a.line,
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Dev panels act on the app through the view model. Only reachable while developer mode is on. */
class ViewModelDevHost(private val vm: MainViewModel, private val context: android.content.Context) : DevHost {
    override var screenName: String = "Orbit home"
    var home: HomeState? = null

    override fun stateSummary(): Map<String, String> {
        val h = home ?: return mapOf("state" to "no habit")
        val r = h.report
        return linkedMapOf(
            "screen" to screenName,
            "today" to h.today.toString(),
            "clockOffsetDays" to AppClock.offsetDays.toString(),
            "habitDay" to r.dayLine,
            "lengthDays" to (h.habit.lengthDays?.toString() ?: "endless"),
            "heart" to r.label.label,
            "gap" to r.gap.toString(),
            "tier" to r.tier.name,
            "ritualToday" to (h.ritual?.key ?: "none"),
            "cprHeld" to r.cprHeld.toString(),
            "streak" to r.streak.toString(),
            "totalBeats" to r.totalBeats.toString(),
            "todayLogged" to r.todayLogged.toString(),
            "pulseSeed" to java.lang.Long.toHexString(h.pulse.seed),
            "pulseCharacter" to h.pulse.character.title,
            "pulseLanding" to h.pulse.landing.title,
            "palette" to h.prefs.palette + "/" + h.prefs.mode,
            "beatScale" to h.prefs.beatScale.toString(),
            "build" to BuildConfigInfo.version(context),
        )
    }

    override fun fillHistory(pattern: String, lengthDays: Int?) = vm.devFillHistory(pattern, lengthDays)
    override fun clockChanged() { vm.refreshToday() }
    override fun replayPulse() { DevOverrides.replayTick++ }

    private var show: Job? = null

    /**
     * Auto show: plays every interaction one after the other on test data. Daily pulse (each character),
     * Lub-dub, Full circle, the four CPR moments, the nine rituals, then Full heart.
     */
    override fun startShow() {
        show?.cancel()
        class Step(val title: String, val run: suspend () -> Unit)
        suspend fun logAfter(pattern: String, length: Int? = null, wait: Long) {
            vm.navigate(Screen.Orbit)
            vm.devFillHistory(pattern, length)
            delay(1_400)
            DevOverrides.autoLogTick++
            delay(wait)
        }
        val steps = ArrayList<Step>()
        PulseCharacter.entries.forEach { c ->
            steps += Step("Daily pulse · ${c.title}") {
                DevOverrides.character = c
                logAfter("B".repeat(10), wait = 5_200)
            }
        }
        steps += Step("Lub-dub · 7 in a row") { DevOverrides.character = null; logAfter("B".repeat(6), wait = 6_000) }
        steps += Step("Full circle · a ring with no misses") { logAfter("B".repeat(29), wait = 6_000) }
        listOf("compressions" to "Compressions", "spark" to "Spark bridge", "spare" to "Spare beats", "kintsugi" to "Kintsugi")
            .forEach { (k, label) ->
                steps += Step("CPR moment · $label") {
                    vm.navigate(Screen.Orbit)
                    DevOverrides.moment = k
                    vm.devFillHistory("B".repeat(7) + "S", null)
                    delay(7_500)
                    DevOverrides.moment = null
                }
            }
        val gaps = mapOf(
            Ritual.PLUCK to 3, Ritual.LISTEN to 3, Ritual.SHOCK to 3, Ritual.DROP to 5, Ritual.STITCH to 5,
            Ritual.BREATHE to 7, Ritual.LANTERN to 7, Ritual.PACEMAKER to 7, Ritual.EMBER to 10,
        )
        Ritual.entries.forEach { r ->
            steps += Step("Revival · ${r.title}") {
                vm.navigate(Screen.Orbit)
                vm.devFillHistory("B".repeat(12) + "S".repeat(gaps[r] ?: 3), null)
                delay(1_200)
                vm.navigate(Screen.RitualScreen(r, replay = true))
                // Waits for the ritual to play itself and close (or moves on after 16 s).
                delay(2_000)
                var waited = 0
                while (waited < 14_000 && screenName.startsWith("Revival")) { delay(250); waited += 250 }
                delay(1_200)
            }
        }
        steps += Step("Full heart · the last day") { logAfter("B".repeat(65), 66, wait = 11_000) }

        show = vm.viewModelScope.launch {
            try {
                steps.forEachIndexed { i, s ->
                    DevOverrides.showCaption = "${i + 1} of ${steps.size} · ${s.title}"
                    s.run()
                }
            } finally {
                DevOverrides.showCaption = null
                DevOverrides.character = null
                DevOverrides.moment = null
                vm.navigate(Screen.Orbit)
            }
        }
    }

    private class TourStep(val title: String, val hint: String, val needsGo: Boolean = false, val setup: suspend () -> Unit, val go: suspend () -> Unit = {})

    private var tourIndex = 0
    private var tourJob: Job? = null

    private val tour: List<TourStep> by lazy {
        val steps = ArrayList<TourStep>()
        suspend fun home(pattern: String, length: Int? = null) {
            vm.navigate(Screen.Orbit)
            vm.devFillHistory(pattern, length)
            delay(600)
        }
        steps += TourStep("First beat", "Hold the dot for a second, then let go.", setup = {
            vm.devFillHistory("", null)
            delay(800)
            vm.navigate(Screen.FirstBeat)
        })
        PulseCharacter.entries.forEach { c ->
            steps += TourStep("Daily pulse · ${c.title}", "Tap \u201cLog today\u2019s beat\u201d. Each day picks one of 6 pulse styles; this is ${c.title}.", setup = {
                DevOverrides.character = c
                home("B".repeat(10))
            })
        }
        steps += TourStep("Lub-dub", "Tap \u201cLog today\u2019s beat\u201d. It is the 7th day in a row, so it earns a CPR.", setup = { home("B".repeat(6)) })
        steps += TourStep("Full circle", "Tap \u201cLog today\u2019s beat\u201d. It closes a 30-day ring with no misses.", setup = { home("B".repeat(29)) })
        steps += TourStep("Habit check", "Tap \u201cLog today\u2019s beat\u201d. Day 21 asks how automatic it feels.", setup = { home("B".repeat(20)) })
        listOf("compressions" to "Compressions", "spark" to "Spark bridge", "spare" to "Spare beats", "kintsugi" to "Kintsugi").forEach { (k, label) ->
            val extra = if (k == "compressions") " Then press the middle of the ring 3 times." else ""
            steps += TourStep(
                "CPR moment · $label",
                "You hold a CPR and yesterday was missed. Tap Go to open the app the next day.$extra",
                needsGo = true,
                setup = { home("B".repeat(7)) },
                go = {
                    DevOverrides.moment = k
                    vm.navigate(Screen.Orbit)
                    vm.devFillHistory("B".repeat(7) + "S", null)
                },
            )
        }
        val gaps = mapOf(
            Ritual.PLUCK to 3, Ritual.LISTEN to 3, Ritual.SHOCK to 3, Ritual.DROP to 5, Ritual.STITCH to 5,
            Ritual.BREATHE to 7, Ritual.LANTERN to 7, Ritual.PACEMAKER to 7, Ritual.EMBER to 10,
        )
        Ritual.entries.forEach { r ->
            val days = gaps[r] ?: 3
            val after = if (r == Ritual.PACEMAKER) "the day after a long revival" else "$days quiet days"
            steps += TourStep(
                "Revival · ${r.title}",
                "After $after: tap the main button, then ${app.heartbeat.habit.ui.ritual.instruction(r, false).replaceFirstChar { it.lowercase() }}",
                setup = {
                    DevOverrides.ritual = r
                    home("B".repeat(12) + "S".repeat(days))
                },
            )
        }
        steps += TourStep("Full heart", "Tap \u201cLog today\u2019s beat\u201d. It is the last day of 66.", setup = { home("B".repeat(65), 66) })
        steps
    }

    private fun enterTour(i: Int) {
        tourIndex = i.coerceIn(0, tour.size - 1)
        val step = tour[tourIndex]
        DevOverrides.ritual = null; DevOverrides.moment = null; DevOverrides.character = null
        DevOverrides.tourTitle = "${tourIndex + 1} of ${tour.size} · ${step.title}"
        DevOverrides.tourHint = step.hint
        DevOverrides.tourNeedsGo = step.needsGo
        tourJob?.cancel()
        tourJob = vm.viewModelScope.launch { step.setup() }
    }

    override fun startTour() { stopShow(); enterTour(0) }
    override fun tourMove(delta: Int) = enterTour(tourIndex + delta)
    override fun tourGo() {
        val step = tour[tourIndex]
        tourJob?.cancel()
        tourJob = vm.viewModelScope.launch { step.go() }
    }
    override fun stopTour() {
        tourJob?.cancel()
        DevOverrides.tourTitle = null
        DevOverrides.ritual = null; DevOverrides.moment = null; DevOverrides.character = null
        vm.navigate(Screen.Orbit)
    }

    override fun stopShow() {
        show?.cancel()
        show = null
        DevOverrides.showCaption = null
    }
    override fun openRitual() {
        val r = DevOverrides.ritual ?: home?.ritual ?: return
        vm.navigate(Screen.RitualScreen(r, replay = home?.report?.todayLogged == true))
    }
    override fun resetFirstTime() = vm.devResetFirstTime()
    override fun setLook(palette: String, mode: String) = vm.setLook(palette, mode)
    override fun setBeatScale(scale: Float) = vm.setBeatScale(scale)
    /**
     * Sets up test history so [moment] plays on the next "Log today's beat" (CPR moments play as soon as home
     * opens, because yesterday is a missed day that a held CPR covers).
     */
    override fun trigger(moment: String) {
        DevOverrides.moment = moment
        when (moment) {
            "lubdub" -> vm.devFillHistory("B".repeat(6), null) // today is the 7th in a row
            "fullcircle" -> vm.devFillHistory("B".repeat(29), null) // today closes a 30-beat ring
            "check" -> vm.devFillHistory("B".repeat(20), null) // today is day 21
            "lastday" -> vm.devFillHistory("B".repeat(65), 66) // today is day 66 of 66
            else -> vm.devFillHistory("B".repeat(7) + "S", null) // CPR earned, then yesterday missed
        }
    }
    override fun sendReminder() {
        val h = home ?: return
        ReminderNotifications.show(context, h.habit.name)
    }
    override fun refreshWidgets() = refreshWidgetsAsync(context)
    override fun resetDevData() = vm.deleteHabit()
}

/** Version name for reports. */
object BuildConfigInfo {
    fun version(context: android.content.Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }
}
