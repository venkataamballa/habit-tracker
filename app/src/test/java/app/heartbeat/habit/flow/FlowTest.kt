package app.heartbeat.habit.flow

import android.Manifest
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.heartbeat.core.BeatLog
import app.heartbeat.core.ComebackTier
import app.heartbeat.core.Ritual
import app.heartbeat.habit.HeartbeatApp
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.data.AppClock
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.setup.SetupTrail
import app.heartbeat.habit.ui.theme.Palettes
import app.heartbeat.habit.ui.theme.ThemeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/**
 * End-to-end flows through the real app (Activity, view model, Room, DataStore) on Robolectric: seed the
 * stored facts a user would have after N days, open the app, act like the user, then check what was stored
 * and what is on screen. Each step also saves a screenshot to app/build/screens/flow-*.png.
 *
 * System animations are off (as with "Remove animations"), so Orbit takes its reduced-motion path; the
 * clock is driven by hand.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: HeartbeatApp get() = ApplicationProvider.getApplicationContext()
    private val today: LocalDate get() = AppClock.today()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        ServiceLocator.resetForTests()
        AppClock.reset()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        compose.mainClock.autoAdvance = false
        // The app schedules the daily reminder with WorkManager; give it a synchronous test instance.
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    @After
    fun tearDown() {
        scenario?.close()
        // Let the closed activity's view model finish its database work before the next test resets it.
        pump(300)
        Thread.sleep(300)
        ThemeState.palette = Palettes.Amber
    }

    // ---------------------------------------------------------------- flows

    @Test
    fun firstRun_thenLogDayOne() {
        open()
        shot("flow-01-first-run")
        // Sets the text through the semantics action directly: performTextInput/Replacement first need the field
        // to take input focus, which intermittently fails under Robolectric ("Failed to perform text input").
        // The first-run screen appears only after the stored state has loaded; acting before that fails with
        // "Failed to perform ... action" because the field is not on screen yet.
        waitFor("habit name field") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasSetTextAction())[0].performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Read 10 pages")) }
        pump()
        // One question per screen: the habit is required, the next three can be skipped, then Start.
        val nextNodes = compose.onAllNodes(hasText("Next")).fetchSemanticsNodes(atLeastOneRootRequired = false)
        val probe = "next=" + nextNodes.map { n ->
            "click=${SemanticsActions.OnClick in n.config},disabled=${SemanticsProperties.Disabled in n.config}"
        } + " edit=" + compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes(atLeastOneRootRequired = false)
            .map { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
        tapText("Next")
        pump(1500)
        if (!has("When will you do it?")) {
            val err = runCatching { compose.waitForIdle() }.exceptionOrNull()
            val root = generateSequence(err) { it.cause }.lastOrNull()
            throw AssertionError("ERR=$root AT=${root?.stackTrace?.take(6)?.joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber }} trail=${SetupTrail.log}")
        }
        assertTrue("trail=${SetupTrail.log} after Next: $probe q2=${has("When will you do it?")} q1=${has("What habit do you want to build?")}", has("When will you do it?"))
        repeat(3) { i ->
            waitFor("question ${i + 2}") { has("Skip for now") }
            shot("flow-01-setup-q${i + 2}")
            tapText("Skip for now")
            pump()
        }
        waitFor("last setup screen") { has("Start") }
        shot("flow-01-setup-q5")
        tapText("Start")
        waitFor("First beat after Start") { has("Not now") }
        shot("flow-01b-first-beat")
        tapText("Not now")
        waitFor("Orbit after Start") { has("Log today's beat") }
        val habit = runBlocking { repo().habit.first() }
        assertNotNull(habit)
        assertEquals(66, habit!!.lengthDays)
        shot("flow-02-day1-waiting")

        tapText("Log today's beat")
        waitFor("today logged") { logs().any { it.date == today } }
        assertEquals(BeatLog.SOURCE_TAP, logs().single().source)
        pump(3000)
        shot("flow-03-day1-logged")
    }

    @Test
    fun smallVersion_feel_andQuietUndo() {
        runBlocking {
            repo().saveHabit(Habit("Read 10 pages", today.minusDays(12), LocalTime.of(20, 0), cue = "After dinner", smallest = "One page", why = "To feel calmer at night"))
            repo().replaceLogs((0L..11L).map { BeatLog(today.minusDays(12).plusDays(it)) })
            ServiceLocator.prefs(app).update { it.copy(seen = it.seen + "card:orbit") }
        }
        open()
        waitFor("small version link") { has("I did the small version") }
        shot("flow-15-today-line")
        tapText("I did the small version")
        waitFor("small beat") { logs().any { it.date == today } }
        assertEquals(BeatLog.SOURCE_SMALL, logs().first { it.date == today }.source)
        pump(600)
        shot("flow-16-small-logged")
        // The quiet Undo is there for a few seconds and takes the beat back.
        waitFor("undo link") { has("Undo") }
        tapText("Undo")
        waitFor("beat removed") { logs().none { it.date == today } }
        // A full beat asks how it felt; one tap is stored and nothing needs confirming.
        tapLog("Log today's beat")
        waitFor("feel question") { has("Hard") }
        shot("flow-17-feel")
        tapText("Hard")
        waitFor("feel stored") { runBlocking { ServiceLocator.prefs(app).current().feels[today] } == "hard" }
        pump(2500)
        assertTrue("the feel card goes away by itself", !has("Hard"))
    }

    @Test
    fun day2_plainLog_keepsStreak() {
        seed(start = today.minusDays(1), pattern = "G")
        open()
        tapLog("Log today's beat")
        assertEquals(2, logs().size)
        shot("flow-04-day2-logged")
    }

    @Test
    fun missedOneDay_isAPlainTap() {
        seed(start = today.minusDays(4), pattern = "GGGR")
        open()
        assertTrue("1 missed day is still a plain tap", has("Log today's beat"))
        shot("flow-05-missed1")
        tapLog("Log today's beat")
    }

    @Test
    fun missedThree_opensShortRitual_justLogToday() =
        ritualFlow(pattern = "GGGG" + "RRR", button = "Bring your heart back", allowed = Ritual.forTier(ComebackTier.SHORT), name = "gap3")

    @Test
    fun missedFive_opensMidRitual() =
        ritualFlow(pattern = "GGGG" + "RRRRR", button = "Bring your heart back", allowed = Ritual.forTier(ComebackTier.MID), name = "gap5")

    @Test
    fun missedSeven_opensLongRitual_thenPacemaker() {
        ritualFlow(pattern = "GGGG" + "RRRRRRR", button = "Bring your heart back", allowed = Ritual.forTier(ComebackTier.LONG), name = "gap7")
        // Next day: Recovering, the Pacemaker tap.
        scenario?.close()
        pump(300)
        Thread.sleep(300)
        AppClock.offsetDays = 1
        ServiceLocator.resetForTests()
        open()
        waitFor("pacemaker day") { has("Log today's beat") }
        shot("flow-gap7-next-day-pacemaker")
        tapText("Log today's beat")
        // Pacemaker days open the three-taps-in-time screen; its "Just log today" still logs as Pacemaker.
        waitFor("pacemaker screen") { has("Just log today") }
        tapText("Just log today")
        waitFor("logged by pacemaker") { logs().any { it.date == today } }
        assertEquals(Ritual.PACEMAKER.key, logs().first { it.date == today }.source)
    }

    @Test
    fun missedNine_relightsTheFire_beatsKept() {
        ritualFlow(pattern = "GGGG" + "RRRRRRRRR", button = "Relight the fire", allowed = listOf(Ritual.EMBER), name = "gap9")
        val habit = runBlocking { repo().habit.first() }!!
        assertEquals("Ember keeps the heart it had", null, habit.heartStart)
        assertEquals("every beat kept", 5, logs().size)
    }

    @Test
    fun cpr_coversTheGap_onOpening() {
        // 14 in a row earns 2 CPR; two missed days are saved automatically when the app opens.
        seed(start = today.minusDays(16), pattern = "G".repeat(14) + "RR")
        open()
        waitFor("CPR spent") { runBlocking { ServiceLocator.prefs(app).current().revived.size } == 2 }
        pump(3000)
        shot("flow-06-cpr-moment")
        val revived = runBlocking { ServiceLocator.prefs(app).current().revived.keys }
        assertEquals(setOf(today.minusDays(2), today.minusDays(1)), revived)
        assertTrue("after CPR the gap is closed: plain tap", has("Log today's beat"))
    }

    @Test
    fun day21_asksHowAutomaticItFeels() {
        seed(start = today.minusDays(20), pattern = "G".repeat(20))
        open()
        tapLog("Log today's beat")
        waitFor("habit check") { has("How automatic does it feel?") }
        shot("flow-07-day21-check")
        tapText("Not now")
        pump()
    }

    @Test
    fun lastDay_fullHeart_keepItBeating_goesEndless() {
        seed(start = today.minusDays(65), pattern = "G".repeat(65), length = 66)
        open()
        tapLog("Log today's beat")
        // Day 66 is also a habit-check day: that card comes first.
        waitFor("check or full heart") { has("How automatic does it feel?") || has("Full heart") }
        if (has("Not now")) {
            tapText("Not now")
            pump()
        }
        waitFor("Full heart") { has("Keep this heart beating") }
        shot("flow-08-full-heart")
        tapText("Keep this heart beating")
        waitFor("endless") { runBlocking { repo().habit.first()?.lengthDays } == null }
    }

    @Test
    fun endless_anniversary() {
        seed(start = today.minusDays(365), pattern = "G".repeat(365), length = null)
        open()
        tapLog("Log today's beat")
        waitFor("anniversary") { has("A year of heartbeats") || has("How automatic does it feel?") }
        shot("flow-09-anniversary")
    }

    @Test
    fun statsSettingsAndHowLong() {
        seed(start = today.minusDays(10), pattern = "GGRGGGGGGG")
        open()
        click("Open stats")
        waitFor("stats") { has("hit rate") }
        shot("flow-10-stats")
        click("Back")
        waitFor("orbit") { has("Log today's beat") }
        click("Open settings")
        waitFor("settings") { has("How long") }
        shot("flow-11-settings")
        tapText("How long")
        pump()
        shot("flow-12-how-long")
    }

    @Test
    fun neonLight_palette() {
        seed(start = today.minusDays(18), pattern = "GRGGGGGGGRGGGGRGRG")
        runBlocking { ServiceLocator.prefs(app).update { it.copy(palette = "neon", mode = "light") } }
        open()
        waitFor("neon light applied") { ThemeState.palette == Palettes.NeonGreenLight }
        shot("flow-13-neon-light")
    }

    @Test
    fun pausedDays_areNotMisses() {
        val pattern = "GGGG" + "PPP"
        seed(start = today.minusDays(pattern.length.toLong()), pattern = pattern)
        open()
        assertTrue("paused days don't trigger a comeback", has("Log today's beat"))
        shot("flow-14-paused")
    }

    // ---------------------------------------------------------------- helpers

    private fun ritualFlow(pattern: String, button: String, allowed: List<Ritual>, name: String) {
        seed(start = today.minusDays(pattern.length.toLong()), pattern = pattern)
        open()
        waitFor("comeback button '$button'") { has(button) }
        shot("flow-$name-orbit")
        tapText(button)
        waitFor("ritual screen") { has("Just log today") }
        val shown = allowed.firstOrNull { has(it.title) }
        assertNotNull("one of ${allowed.map { it.title }} is shown", shown)
        pump(1000)
        shot("flow-$name-ritual-${shown!!.key}")
        tapText("Just log today")
        waitFor("logged by ritual") { logs().any { it.date == today } }
        assertEquals(shown.key, logs().first { it.date == today }.source)
        pump(1000)
        shot("flow-$name-after")
    }

    /** G = beat, R = missed, P = paused; index 0 = [start]. Today is left open. */
    private fun seed(start: LocalDate, pattern: String, length: Int? = 66) {
        runBlocking {
            val repo = repo()
            repo.saveHabit(Habit("Read 10 pages", start, LocalTime.of(20, 0), cue = "After dinner", lengthDays = length))
            val logs = pattern.mapIndexedNotNull { i, c -> if (c == 'G') BeatLog(start.plusDays(i.toLong())) else null }
            repo.replaceLogs(logs)
            val paused = pattern.mapIndexedNotNull { i, c -> if (c == 'P') start.plusDays(i.toLong()) else null }.toSet()
            ServiceLocator.prefs(app).update { it.copy(paused = paused, seen = it.seen + "card:orbit", palette = "amber", mode = "system") }
        }
    }

    private fun repo() = ServiceLocator.repository(app)

    private fun logs(): List<BeatLog> = runBlocking { repo().logs.first() }

    private fun open() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        pump(500)
    }

    private fun tapLog(label: String) {
        waitFor("button '$label'") { has(label) }
        val before = logs().size
        tapText(label)
        waitFor("a new beat") { logs().size == before + 1 }
        pump(1500)
    }

    /** Click the clickable node that shows [text] (skips hidden copies such as the other label of an animated button). */
    private fun tapText(text: String) {
        // The semantics click (what TalkBack does): Robolectric can't inject touches while a second window,
        // such as the snackbar or a dialog, is on top.
        val byText = compose.onAllNodes(hasText(text) and hasClickAction())
        val nodes = if (byText.fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()) byText else compose.onAllNodes(clickLabel(text))
        nodes[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun has(text: String): Boolean =
        compose.onAllNodesWithText(text, substring = false).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() ||
            compose.onAllNodes(clickLabel(text)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun click(label: String) {
        val byLabel = compose.onAllNodes(clickLabel(label)).fetchSemanticsNodes(atLeastOneRootRequired = false)
        if (byLabel.isNotEmpty()) {
            compose.onAllNodes(clickLabel(label))[0].performSemanticsAction(SemanticsActions.OnClick)
        } else {
            compose.onAllNodes(SemanticsMatcher("contentDescription $label") { n ->
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
            })[0].performSemanticsAction(SemanticsActions.OnClick)
        }
        pump()
    }

    private fun clickLabel(label: String) =
        SemanticsMatcher("click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    /** Let the main looper, Room and the compose clock run for [ms]. */
    private fun pump(ms: Long = 300) {
        var left = ms
        while (left > 0) {
            // State written straight from a semantics action is not announced by itself in this harness.
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            compose.mainClock.advanceTimeBy(16)
            Thread.sleep(2)
            left -= 16
        }
    }

    private fun waitFor(what: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            pump(64)
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(10)
        }
        shot("FAILED-" + what.replace(Regex("[^A-Za-z0-9]+"), "-"))
        val onScreen = runCatching {
            compose.onAllNodes(SemanticsMatcher("any text") { SemanticsProperties.Text in it.config })
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }
        }.getOrDefault(emptyList())
        throw AssertionError("Timed out waiting for: $what. On screen: $onScreen")
    }

    private fun shot(name: String) {
        val s = scenario ?: return
        s.onActivity { activity ->
            val view = activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bmp))
            val dir = File("build/screens").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
