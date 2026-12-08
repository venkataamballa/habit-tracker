package app.heartbeat.habit.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.heartbeat.core.BeatLog
import app.heartbeat.core.HeartEngine
import app.heartbeat.core.HeartFacts
import app.heartbeat.habit.data.AppClock
import app.heartbeat.habit.data.DataChangeListener
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.PrefsState
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import app.heartbeat.habit.ui.theme.Palettes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/** Where the habit picture goes. */
enum class WallpaperWhere(val key: String, val title: String) {
    LOCK("lock", "Lock screen"),
    HOME("home", "Home screen"),
    BOTH("both", "Both"),
    ;

    val lock: Boolean get() = this != HOME
    val home: Boolean get() = this != LOCK

    companion object {
        fun ofKey(key: String?): WallpaperWhere = entries.firstOrNull { it.key == key } ?: LOCK
    }
}

/**
 * The habit as the phone's wallpaper: one picture of every day of the chosen length, redrawn when a beat is
 * logged and when the day ends. Off until it is turned on in Settings.
 */
object HabitWallpaper {
    private const val TAG = "HabitWallpaper"
    private const val WORK_NAME = "heartbeat-wallpaper-day"
    private const val STORE = "heartbeat_wallpaper"
    private const val SIGNATURE = "signature"

    /** Length of the picture for a habit with no end date: the current year of it. */
    const val ENDLESS_DAYS = 365

    private val installed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var pending: Job? = null

    /** Hooks the redraw onto data changes. Call once from Application.onCreate. */
    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        ServiceLocator.listeners += DataChangeListener { later(appCtx) }
        later(appCtx)
    }

    /** Redraw shortly, once, however many changes arrive together (and after the log animation has played). */
    private fun later(appCtx: Context) {
        synchronized(this) {
            pending?.cancel()
            pending = scope.launch {
                delay(3_000L)
                try {
                    sync(appCtx)
                } catch (e: Exception) {
                    Log.w(TAG, "Wallpaper redraw failed", e)
                }
            }
        }
    }

    /** True when this phone lets an app set the wallpaper. */
    fun supported(context: Context): Boolean =
        try {
            val wm = WallpaperManager.getInstance(context.applicationContext)
            wm != null && wm.isWallpaperSupported && wm.isSetWallpaperAllowed
        } catch (e: RuntimeException) {
            false
        }

    /** The scene for the habit as it stands today. */
    fun scene(habit: Habit, logs: List<BeatLog>, p: PrefsState, today: LocalDate): WallpaperScene {
        val report = HeartEngine.report(
            HeartFacts(
                start = habit.startDate,
                logs = logs,
                today = today,
                revived = p.revived.keys,
                paused = p.paused,
                heartStart = habit.heartStart,
                lengthDays = habit.lengthDays,
            ),
        )
        val length = report.effectiveLength
        val n = (length ?: ENDLESS_DAYS).coerceIn(1, 1500)
        val all = report.days
        // No end date: the picture is the current year of the habit and starts afresh each anniversary.
        val window = if (length != null) all.take(n) else all.drop(((all.size - 1).coerceAtLeast(0) / n) * n)
        val todayIndex = if (length != null && all.size > n) -1 else window.size - 1
        return WallpaperScene(
            days = List(n) { window.getOrNull(it)?.kind },
            today = todayIndex,
            name = if (p.wallpaperName) habit.name.trim() else "",
        )
    }

    /** Wallpapers always use the dark look of the chosen colours, so the lock-screen clock stays readable. */
    fun palette(p: PrefsState): HeartbeatPalette = Palettes.of(p.palette, light = false)

    /** Small pictures of all four designs from the real habit, for the chooser. */
    suspend fun previews(context: Context, widthPx: Int, where: WallpaperWhere, showName: Boolean): Map<WallpaperStyle, Bitmap> =
        withContext(Dispatchers.Default) {
            val appCtx = context.applicationContext
            val p = ServiceLocator.prefs(appCtx).current().copy(wallpaperName = showName)
            val repo = ServiceLocator.repository(appCtx)
            val habit = repo.habit.first() ?: return@withContext emptyMap()
            val sc = scene(habit, repo.logs.first(), p, AppClock.today())
            val w = widthPx.coerceIn(120, 480)
            val h = w * 470 / 220
            WallpaperStyle.entries.associateWith { WallpaperRenderer.render(it, sc, w, h, palette(p), home = where == WallpaperWhere.HOME) }
        }

    /** Turn the wallpaper on (or change it) and draw it now. Returns false when the phone refused. */
    suspend fun turnOn(context: Context, style: WallpaperStyle, where: WallpaperWhere, showName: Boolean): Boolean {
        val appCtx = context.applicationContext
        val prefs = ServiceLocator.prefs(appCtx)
        val before = prefs.current()
        if (before.wallpaperOn) {
            val old = WallpaperWhere.ofKey(before.wallpaperWhere)
            if (old.lock && !where.lock) clear(appCtx, WallpaperManager.FLAG_LOCK)
            if (old.home && !where.home) clear(appCtx, WallpaperManager.FLAG_SYSTEM)
        }
        prefs.update { it.copy(wallpaperOn = true, wallpaperStyle = style.key, wallpaperWhere = where.key, wallpaperName = showName) }
        return sync(appCtx, force = true)
    }

    /**
     * Turn it off. The lock screen goes back to showing the home wallpaper. Android does not let an app read
     * the wallpaper it replaced, so a replaced home wallpaper goes back to the phone's default one.
     */
    suspend fun turnOff(context: Context) {
        val appCtx = context.applicationContext
        val prefs = ServiceLocator.prefs(appCtx)
        val before = prefs.current()
        prefs.update { it.copy(wallpaperOn = false) }
        if (before.wallpaperOn) {
            val where = WallpaperWhere.ofKey(before.wallpaperWhere)
            if (where.lock) clear(appCtx, WallpaperManager.FLAG_LOCK)
            if (where.home) clear(appCtx, WallpaperManager.FLAG_SYSTEM)
        }
        appCtx.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove(SIGNATURE).apply()
        try {
            WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_NAME)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "WorkManager not ready", e)
        }
    }

    private fun clear(appCtx: Context, which: Int) {
        try {
            WallpaperManager.getInstance(appCtx).clear(which)
        } catch (e: Exception) {
            Log.w(TAG, "Could not clear the wallpaper", e)
        }
    }

    /**
     * Draw and set the wallpaper if it is on and the picture has changed. Returns true when the wallpaper on
     * the phone is up to date afterwards.
     */
    suspend fun sync(context: Context, force: Boolean = false, fromWorker: Boolean = false): Boolean = lock.withLock {
        val appCtx = context.applicationContext
        val p = ServiceLocator.prefs(appCtx).current()
        if (!p.wallpaperOn) return@withLock false
        scheduleDayEnd(appCtx, fromWorker)
        val repo = ServiceLocator.repository(appCtx)
        val habit = repo.habit.first() ?: return@withLock false
        if (!supported(appCtx)) return@withLock false
        val sc = scene(habit, repo.logs.first(), p, AppClock.today())
        val style = WallpaperStyle.ofKey(p.wallpaperStyle)
        val where = WallpaperWhere.ofKey(p.wallpaperWhere)
        val metrics = appCtx.resources.displayMetrics
        val w = min(metrics.widthPixels, metrics.heightPixels).coerceIn(320, 1440)
        val h = max(metrics.widthPixels, metrics.heightPixels).coerceIn(w, 3200)
        val signature = listOf(style.key, where.key, p.palette, sc.name, sc.today, sc.days.hashCode(), w, h).joinToString("|")
        val store = appCtx.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        if (!force && store.getString(SIGNATURE, null) == signature) return@withLock true
        val pal = palette(p)
        withContext(Dispatchers.IO) {
            try {
                val wm = WallpaperManager.getInstance(appCtx)
                if (where.lock) {
                    val picture = WallpaperRenderer.render(style, sc, w, h, pal, home = false)
                    wm.setBitmap(picture, null, true, WallpaperManager.FLAG_LOCK)
                    picture.recycle()
                }
                if (where.home) {
                    val picture = WallpaperRenderer.render(style, sc, w, h, pal, home = true)
                    wm.setBitmap(picture, null, true, WallpaperManager.FLAG_SYSTEM)
                    picture.recycle()
                }
                store.edit().putString(SIGNATURE, signature).apply()
                true
            } catch (e: Exception) {
                Log.w(TAG, "Could not set the wallpaper", e)
                false
            }
        }
    }

    /** One run just after the day ends, so today's dot moves on even when the app is not opened. */
    private fun scheduleDayEnd(appCtx: Context, fromWorker: Boolean) {
        try {
            val request = OneTimeWorkRequestBuilder<WallpaperWorker>()
                .setInitialDelay(AppClock.realMillisUntilNextMidnight() + 60_000L, TimeUnit.MILLISECONDS)
                .addTag(WORK_NAME)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniqueWork(WORK_NAME, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "WorkManager not ready", e)
        }
    }
}

/** Redraws the wallpaper after the day ends; [HabitWallpaper.sync] arms the next run. */
class WallpaperWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            // fromWorker chains tomorrow's run after this one instead of cancelling the worker that is running.
            HabitWallpaper.sync(applicationContext, fromWorker = true)
        } catch (e: Exception) {
            Log.w("HabitWallpaper", "Day-end redraw failed", e)
        }
        return Result.success()
    }
}
