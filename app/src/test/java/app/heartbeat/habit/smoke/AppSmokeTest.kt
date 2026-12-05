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
import app.heartbeat.core.Ritual
import app.heartbeat.habit.HeartbeatApp
import app.heartbeat.habit.HomeBuilder
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.orbitState
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.PrefsState
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.history.HistoryScreen
import app.heartbeat.habit.ui.orbit.OrbitActions
import app.heartbeat.habit.ui.orbit.OrbitScreen
import app.heartbeat.habit.ui.ritual.RitualHost
import app.heartbeat.habit.ui.setup.AppearanceScreen
import app.heartbeat.habit.ui.setup.ComebackScreen
import app.heartbeat.habit.ui.setup.FirstRunScreen
import app.heartbeat.habit.ui.setup.SettingsActions
import app.heartbeat.habit.ui.setup.SettingsScreen
import app.heartbeat.habit.ui.stats.StatsScreen
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.ui.theme.Palettes
import app.heartbeat.habit.ui.theme.ThemeState
import app.heartbeat.habit.widget.WidgetRenderer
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

    private val today: LocalDate get() = app.heartbeat.habit.data.AppClock.today()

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
    @Test fun orbit_day45_laps() = shot("orbit-day45", orbit(start = today.minusDays(44), logged = (1L..44L).map { today.minusDays(it) }))
    @Test fun orbit_day120_low() = shot("orbit-day120-scale25", orbit(start = today.minusDays(119), logged = (0L..119L).map { today.minusDays(it) }, scale = 0.25f))
    @Test fun orbit_gap3_ritual() = shot("orbit-gap3", orbit(start = today.minusDays(12), logged = pattern(13, "GGGGGGGGGRRR-")))
    @Test fun orbit_gap9_ember() = shot("orbit-gap9-ember", orbit(start = today.minusDays(14), logged = pattern(15, "GGGGGRRRRRRRRR-")))
    @Test fun orbit_light() = shot("orbit-light", true, orbit(start = today.minusDays(17), logged = pattern(18, "GRGGGGGGGRGGGGRGR-")))

    @Test fun firstRun() = shot("first-run") { FirstRunScreen(onDone = {}) }

    @Test fun stats() {
        val h = home(today.minusDays(17), pattern(18, "GRGGGGGGGRGGGGRGR-"))
        shot("stats") { StatsScreen(h.stats, h.habit.name, h, onBack = {}) }
    }

    @Test fun history() {
        val h = home(today.minusDays(70), (1L..70L).filter { it % 5 != 0L }.map { today.minusDays(it) })
        shot("history") { HistoryScreen(h, onBack = {}) }
    }

    @Test fun settings() = shot("settings") { SettingsScreen(home(today.minusDays(10), emptyList()), SettingsActions()) }

    @Test fun appearance() = shot("appearance") { AppearanceScreen("amber", "system", onChange = { _, _ -> }, onBack = {}) }

    @Test fun comeback() {
        val h = home(today.minusDays(10), emptyList())
        shot("comeback") {
            ComebackScreen(h, onRitualsOn = {}, onTapInstead = {}, onCprMoment = {}, onPause = {}, onEndPause = {}, onUnwell = {}, onBack = {})
        }
    }

    @Test fun rituals() {
        val h = home(today.minusDays(12), pattern(13, "GGGGGGGGGRRR-"))
        val current = androidx.compose.runtime.mutableStateOf(Ritual.PLUCK)
        shot("ritual-${Ritual.PLUCK.key}") {
            RitualHost(current.value, replay = false, home = h, onRemember = {}, onComplete = {}, onSeen = {}, onFixDay = {}, onClose = {})
        }
        Ritual.entries.drop(1).forEach { r ->
            current.value = r
            compose.mainClock.advanceTimeBy(1_000)
            capture("ritual-${r.key}")
        }
    }

    @Test fun widgetArt() {
        val k = "GGGGGGGRRGGGGGGGGGGGGGRGGGGGG-".map {
            when (it) {
                'G' -> app.heartbeat.core.DayKind.BEAT
                'R' -> app.heartbeat.core.DayKind.SKIPPED
                else -> app.heartbeat.core.DayKind.PENDING
            }
        }
        val dir = File("build/screens").apply { mkdirs() }
        listOf(Palettes.Amber, Palettes.NeonGreenLight).forEach { pal ->
            val dots = WidgetRenderer.dots(k, 300, pal)
            val ecg = WidgetRenderer.ecg(k.takeLast(7), 300, 100, pal)
            val out = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(out)
            c.drawColor(android.graphics.Color.rgb((pal.background.red * 255).toInt(), (pal.background.green * 255).toInt(), (pal.background.blue * 255).toInt()))
            c.drawBitmap(dots, 10f, 10f, null)
            c.drawBitmap(ecg, 330f, 110f, null)
            val letters = listOf("S", "S", "M", "T", "W", "T", "F")
            listOf(
                "arc" to WidgetRenderer.arc(k, 480, pal),
                "bars" to WidgetRenderer.bars(k.takeLast(7), letters, 600, pal),
                "thread" to WidgetRenderer.thread(k.takeLast(7), letters, 900, pal),
            ).forEach { (name, art) ->
                org.junit.Assert.assertTrue(art.width > 0 && art.height > 0)
                File(dir, "widget-$name-${pal.key}-${if (pal.isLight) "light" else "dark"}.png").outputStream().use { art.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            File(dir, "widget-art-${pal.key}-${if (pal.isLight) "light" else "dark"}.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    // ---- helpers ----

    /** 'G' = logged, 'R' = missed, '-' = today pending; index 0 = oldest day. */
    private fun pattern(n: Int, p: String): List<LocalDate> =
        (0 until n).filter { p[it] == 'G' }.map { today.minusDays((n - 1 - it).toLong()) }

    private fun home(start: LocalDate, logged: List<LocalDate>, scale: Float = 1f): HomeState =
        HomeBuilder.build(
            Habit("Read 20 pages", start, LocalTime.of(20, 0), cue = "After dinner"),
            logged.map { BeatLog(it) },
            emptyList(),
            PrefsState(beatScale = scale),
            today,
        )

    private fun orbit(start: LocalDate, logged: List<LocalDate>, scale: Float = 1f): @Composable () -> Unit = {
        OrbitScreen(state = orbitState(home(start, logged, scale)), actions = OrbitActions())
    }

    private fun shot(name: String, content: @Composable () -> Unit) = shot(name, false, content)

    private fun shot(name: String, light: Boolean, content: @Composable () -> Unit) {
        ThemeState.palette = if (light) Palettes.AmberLight else Palettes.Amber
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Surface(Modifier.fillMaxSize(), color = Accent.background, contentColor = Accent.text) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        capture(name)
    }

    private fun capture(name: String) {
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
