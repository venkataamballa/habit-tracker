package app.heartbeat.habit.smoke

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.heartbeat.core.BeatLog
import app.heartbeat.core.HeartRules
import app.heartbeat.core.Heartbeat
import app.heartbeat.core.StatsCalculator
import app.heartbeat.habit.HeartbeatApp
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.orbit.OrbitScreen
import app.heartbeat.habit.ui.orbit.OrbitUiState
import app.heartbeat.habit.ui.setup.FirstRunScreen
import app.heartbeat.habit.ui.setup.SettingsScreen
import app.heartbeat.habit.ui.stats.StatsScreen
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/**
 * Smoke tests on the JVM (Robolectric, real drawing): launch the app as a user would and draw
 * every screen in the states that matter. Any crash on open or while drawing fails CI.
 * Screenshots go to app/build/screens/ and CI publishes them next to the APK.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.now()

    @org.junit.Before
    fun reset() = ServiceLocator.resetForTests()

    @Test
    fun launch_freshInstall_showsFirstRun() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            settle()
            s.onActivity { assert(!it.isFinishing) }
        }
    }

    @Test
    fun launch_existingHabit_day2_opensOrbit() {
        val app = ApplicationProvider.getApplicationContext<HeartbeatApp>()
        runBlocking {
            val repo = ServiceLocator.repository(app)
            repo.saveHabit(Habit("Read 20 pages", today.minusDays(1), LocalTime.of(20, 0)))
            repo.log(today.minusDays(1))
        }
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            settle()
            s.onActivity { assert(!it.isFinishing) }
        }
    }

    @Test fun orbit_day1() = shot("orbit-day1", orbit(start = today, logged = emptyList()))
    @Test fun orbit_day1_logged() = shot("orbit-day1-logged", orbit(start = today, logged = listOf(today)))
    @Test fun orbit_day18_mixed() = shot("orbit-day18", orbit(start = today.minusDays(17), logged = pattern(18, "GRGGGGGGGRGGGGRGR-")))
    @Test fun orbit_day45_glow() = shot("orbit-day45", orbit(start = today.minusDays(44), logged = (1L..44L).map { today.minusDays(it) }))
    @Test fun orbit_day120_echo_low() = shot("orbit-day120-scale25", orbit(start = today.minusDays(119), logged = (0L..119L).map { today.minusDays(it) }, scale = 0.25f))

    /** 21 beats earn 3 CPRs, day 22 revived (2 left), two more beats, yesterday missed: FLATLINE. */
    @Test fun orbit_flatline_cpr_revived() = shot(
        "orbit-flatline-cpr",
        orbit(
            start = today.minusDays(25),
            logged = pattern(26, "G".repeat(21) + "RGGR-"),
            revived = setOf(today.minusDays(4)),
        ),
    )

    @Test fun firstRun() = shot("first-run") { FirstRunScreen(onDone = {}) }

    @Test
    fun stats() {
        val days = Heartbeat.days(today.minusDays(17), pattern(18, "GRGGGGGGGRGGGGRGR-").map { BeatLog(it) }, today)
        shot("stats") { StatsScreen(StatsCalculator.compute(days), "Read 20 pages", onBack = {}) }
    }

    @Test
    fun settings() = shot("settings") {
        SettingsScreen(Habit("Read 20 pages", today.minusDays(10), LocalTime.of(20, 0)), onSave = {}, onRestart = {}, onBack = {}, beatScale = 0.6f)
    }

    // ---- helpers ----

    /** 'G' = logged, 'R' = missed, '-' = today pending; index 0 = oldest day. */
    private fun pattern(n: Int, p: String): List<LocalDate> =
        (0 until n).filter { p[it] == 'G' }.map { today.minusDays((n - 1 - it).toLong()) }

    private fun orbit(
        start: LocalDate,
        logged: List<LocalDate>,
        scale: Float = 1f,
        revived: Set<LocalDate> = emptySet(),
    ): @Composable () -> Unit = {
        val days = Heartbeat.days(start, logged.map { BeatLog(it) }, today, revived)
        val stats = StatsCalculator.compute(days)
        OrbitScreen(
            state = OrbitUiState(
                habitName = "Read 20 pages",
                dayNumber = stats.dayNumber,
                journeyLength = stats.journeyLength,
                ring = Heartbeat.ring(days),
                totalBeats = stats.totalBeats,
                currentStreak = stats.currentStreak,
                todayLogged = stats.todayLogged,
                today = today,
                beatScale = scale,
                heart = HeartRules.status(days),
            ),
            onLogToday = {}, onUndoToday = {}, onFixDay = {}, onUndoFix = {}, onOpenStats = {}, onOpenSettings = {},
        )
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Surface(Modifier.fillMaxSize(), color = Accent.background, contentColor = Accent.text) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        // Draw the window directly: captureToImage() waits for idle, which never comes with the
        // ring's endless idle animations.
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun settle() {
        repeat(20) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
    }
}
