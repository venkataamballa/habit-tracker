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

    /** Every wallpaper design draws for short, usual, long and endless lengths, on the lock and the home screen. */
    @Test fun wallpaperArt() {
        val dir = File("build/screens").apply { mkdirs() }
        val pattern = "GRGGGGGGGRGGGGRGR"
        fun scene(n: Int, done: Int, name: String = "") = app.heartbeat.habit.wallpaper.WallpaperScene(
            days = List(n) { i ->
                when {
                    i < done -> if (pattern[i % pattern.length] == 'R') app.heartbeat.core.DayKind.SKIPPED else app.heartbeat.core.DayKind.BEAT
                    i == done -> app.heartbeat.core.DayKind.PENDING
                    else -> null
                }
            },
            today = done,
            name = name,
        )
        app.heartbeat.habit.wallpaper.WallpaperStyle.entries.forEach { style ->
            listOf(7 to 3, 21 to 6, 66 to 17, 90 to 23, 365 to 94).forEach { (n, done) ->
                listOf(false, true).forEach { home ->
                    val pal = if (n == 90) Palettes.NeonGreen else Palettes.Amber
                    val art = app.heartbeat.habit.wallpaper.WallpaperRenderer.render(style, scene(n, done, if (n == 21) "Read 10 pages" else ""), 540, 1212, pal, home)
                    org.junit.Assert.assertTrue(art.width == 540 && art.height == 1212)
                    File(dir, "wallpaper-${style.key}-$n-${if (home) "home" else "lock"}.png").outputStream().use { art.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
        // A finished habit and a one-day habit must not crash either.
        app.heartbeat.habit.wallpaper.WallpaperStyle.entries.forEach { style ->
            app.heartbeat.habit.wallpaper.WallpaperRenderer.render(style, app.heartbeat.habit.wallpaper.WallpaperScene(List(7) { app.heartbeat.core.DayKind.BEAT }, -1), 320, 700, Palettes.Amber, false)
            app.heartbeat.habit.wallpaper.WallpaperRenderer.render(style, app.heartbeat.habit.wallpaper.WallpaperScene(listOf(app.heartbeat.core.DayKind.PENDING), 0), 320, 700, Palettes.Amber, true)
        }
    }

    // ---- helpers ----

    /**
     * Colour review: the real screens in each of the four looks, as they are now and with the proposed colour
     * changes (which live only in this test until they are agreed). Saved at half size as look-<look>-<now|new>-<screen>.png.
     */
    @Test fun colourLooks() {
        fun c(v: Long) = androidx.compose.ui.graphics.Color(v)
        val looks = listOf(
            Triple("amber-dark", Palettes.Amber, Palettes.Amber.copy(lineStrong = c(0xFF4C566C), gold = c(0xFF5FD4B8))),
            Triple(
                "amber-light", Palettes.AmberLight,
                Palettes.AmberLight.copy(
                    accent = c(0xFF9A5600), highlight = c(0xFF8A4C00), highlight2 = c(0xFF7A4200), highlight3 = c(0xFF663600),
                    dim = c(0xFFB27A30), dim2 = c(0xFFBC9150), lineStrong = c(0xFFA99A80), skipped = c(0xFF3D6893), gold = c(0xFF0F7C6C),
                ),
            ),
            Triple("neon-dark", Palettes.NeonGreen, Palettes.NeonGreen.copy(accent = c(0xFF5CEB7C), lineStrong = c(0xFF45584D))),
            Triple(
                "neon-light", Palettes.NeonGreenLight,
                Palettes.NeonGreenLight.copy(
                    accent = c(0xFF0A7A2B), highlight = c(0xFF086B25), highlight2 = c(0xFF065A1F), highlight3 = c(0xFF044A18),
                    dim = c(0xFF35904F), dim2 = c(0xFF55A56E), lineStrong = c(0xFF9DB0A3), skipped = c(0xFFC2305F), gold = c(0xFF8A6D00),
                ),
            ),
        )
        val days = pattern(18, "GRGGGGGGGRGGGGRGR-")
        val saved = today.minusDays(8)
        fun homeOf(logged: List<LocalDate>) = HomeBuilder.build(
            Habit("Read 20 pages", today.minusDays(17), LocalTime.of(20, 0), cue = "After dinner", smallest = "One page", why = "I want to read more"),
            logged.map { BeatLog(it) },
            emptyList(),
            PrefsState(revived = mapOf(saved to "kintsugi")),
            today,
        )
        val waiting = homeOf(days)
        val done = homeOf(days + today)
        val long = home(today.minusDays(70), (1L..70L).filter { it % 5 != 0L }.map { today.minusDays(it) })
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "home" to { OrbitScreen(state = orbitState(waiting), actions = OrbitActions()) },
            "home-done" to { OrbitScreen(state = orbitState(done), actions = OrbitActions()) },
            "stats" to { StatsScreen(waiting.stats, waiting.habit.name, waiting, onBack = {}) },
            "history" to { HistoryScreen(long, onBack = {}) },
            "settings" to { SettingsScreen(waiting, SettingsActions()) },
            "revivals" to { ComebackScreen(waiting, onRitualsOn = {}, onTapInstead = {}, onCprMoment = {}, onPause = {}, onEndPause = {}, onUnwell = {}, onBack = {}) },
            "setup" to { FirstRunScreen(onDone = {}) },
        )
        val index = androidx.compose.runtime.mutableStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Surface(Modifier.fillMaxSize(), color = Accent.background, contentColor = Accent.text) {
                androidx.compose.runtime.key(index.value, Accent) { Box(Modifier.fillMaxSize()) { screens[index.value % screens.size].second() } }
            }
        }
        for ((look, now, next) in looks) {
            for ((tag, pal) in listOf("now" to now, "new" to next)) {
                screens.forEachIndexed { i, (name, _) ->
                    ThemeState.palette = pal
                    index.value = i
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    compose.mainClock.advanceTimeBy(2_500)
                    val view = compose.activity.window.decorView
                    val full = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    view.draw(android.graphics.Canvas(full))
                    val half = Bitmap.createScaledBitmap(full, full.width / 2, full.height / 2, true)
                    val dir = File("build/screens").apply { mkdirs() }
                    File(dir, "look-$look-$tag-$name.png").outputStream().use { half.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    full.recycle()
                    half.recycle()
                }
            }
        }
        ThemeState.palette = Palettes.Amber
    }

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
