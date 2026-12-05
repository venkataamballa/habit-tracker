package app.heartbeat.habit.widget

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.action.actionStartActivity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.heartbeat.core.BeatLog
import app.heartbeat.core.ComebackTier
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartEngine
import app.heartbeat.core.HeartFacts
import app.heartbeat.core.Journey
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.data.AppClock
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.PrefsState
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.theme.HeartbeatPalette
import app.heartbeat.habit.ui.theme.Palettes
import app.heartbeat.habit.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/** The two widget styles venkat picked: A "Dots" and D "Big number". */
enum class WidgetStyle { DOTS, BIG }

/** What a widget shows. */
internal data class WidgetState(
    val hasHabit: Boolean,
    val totalBeats: Int,
    val todayLogged: Boolean,
    val beatsIn30: Int,
    val art: Bitmap,
    val palette: HeartbeatPalette,
    /** Badge word: Strong / Steady / Faint / Quiet / Recovering. */
    val label: String = "",
    /** 2+ days missed: logging here revives quietly; the ritual can be replayed in the app. */
    val comeback: Boolean = false,
)

/**
 * Home-screen widgets. "Dots": the last 30 days as dots round the count, clockwise from 6 o'clock, today
 * glowing. "Big number": the count large with the last 7 days as a heartbeat line. Tap logs today (or opens
 * the app once today is logged / before first run). Colours follow the app's palette and light/dark choice.
 */
abstract class BaseHeartbeatWidget(private val style: WidgetStyle) : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext
        val repo = ServiceLocator.repository(app)
        val prefs = ServiceLocator.prefs(app)
        val density = app.resources.displayMetrics.density
        val systemDark = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val states: Flow<WidgetState> =
            combine(repo.habit, repo.logs, today(), prefs.state) { habit, logs, day, p ->
                build(habit, logs, day, p, density, systemDark)
            }.flowOn(Dispatchers.Default)
        val initial = states.first()
        provideContent {
            val state by states.collectAsState(initial = initial)
            WidgetContent(state, style)
        }
    }

    private fun build(habit: Habit?, logs: List<BeatLog>, today: LocalDate, p: PrefsState, density: Float, systemDark: Boolean): WidgetState {
        val dark = when (ThemeMode.ofKey(p.mode)) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        val pal = Palettes.of(p.palette, light = !dark)
        val artPx = (ART_DP * density).roundToInt()
        if (habit == null) {
            val art = if (style == WidgetStyle.DOTS) WidgetRenderer.dots(emptyList(), artPx, pal) else WidgetRenderer.ecg(emptyList(), artPx, artPx / 3, pal)
            return WidgetState(false, 0, false, 0, art, pal)
        }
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
        val kinds = report.days.map { it.kind }
        val last30 = kinds.takeLast(30)
        val art = if (style == WidgetStyle.DOTS) {
            WidgetRenderer.dots(last30, artPx, pal)
        } else {
            WidgetRenderer.ecg(kinds.takeLast(7), artPx, artPx / 3, pal)
        }
        return WidgetState(
            hasHabit = true,
            totalBeats = report.totalBeats,
            todayLogged = report.todayLogged,
            beatsIn30 = last30.count { it == DayKind.BEAT },
            art = art,
            palette = pal,
            label = report.label.label,
            comeback = !report.todayLogged && report.tier != ComebackTier.NONE && report.tier != ComebackTier.ONE_DAY,
        )
    }

    /** Emits today's date now and again just after each local midnight. */
    private fun today(): Flow<LocalDate> = flow {
        while (true) {
            emit(AppClock.today())
            delay(AppClock.realMillisUntilNextMidnight().coerceAtLeast(1_000L))
        }
    }

    private companion object {
        /** Art bitmap side in dp before the [WidgetRenderer.MAX_PX] cap. */
        const val ART_DP = 130f
    }
}

/** Style A, "Dots" (keeps the original receiver, so widgets already placed stay). */
class HeartbeatWidget : BaseHeartbeatWidget(WidgetStyle.DOTS)

/** Style D, "Big number". */
class HeartbeatBigWidget : BaseHeartbeatWidget(WidgetStyle.BIG)

@Composable
private fun WidgetContent(state: WidgetState, style: WidgetStyle) {
    val size = LocalSize.current
    val context = LocalContext.current
    val pal = state.palette

    val base = GlanceModifier.fillMaxSize()
    val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        base.cornerRadius(22.dp).background(pal.background)
    } else {
        // cornerRadius needs Android 12; draw the rounded background ourselves (same aspect ratio, so it scales evenly).
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density / 3f).roundToInt().coerceIn(24, 160)
        val h = (size.height.value * density / 3f).roundToInt().coerceIn(24, 160)
        val radius = 22f * density / 3f
        val bitmap = remember(w, h, pal) { WidgetRenderer.roundedBackground(w, h, radius, pal) }
        base.background(ImageProvider(bitmap))
    }

    val action = when {
        // A ritual day: open the app straight into today's ritual (dev guide screen 37).
        state.hasHabit && state.comeback -> actionStartActivity(
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_RITUAL, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        state.hasHabit && !state.todayLogged -> actionRunCallback<LogTodayAction>()
        else -> actionStartActivity<MainActivity>()
    }

    val status = when {
        !state.hasHabit -> "Set up"
        state.todayLogged -> "Beat logged"
        state.comeback -> "Bring it back"
        else -> "Tap to log"
    }
    val statusColor = when {
        state.todayLogged -> pal.accent
        state.comeback -> pal.skipped
        else -> pal.textSecondary
    }
    val countColor = when {
        state.todayLogged -> pal.accent
        state.comeback -> pal.textSecondary
        else -> pal.text
    }
    val count = if (state.hasHabit) state.totalBeats.toString() else "–"

    Column(
        modifier = background.clickable(action).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (style) {
            WidgetStyle.DOTS -> {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        provider = ImageProvider(state.art),
                        contentDescription = "${state.beatsIn30} beats in the last 30 days",
                        modifier = GlanceModifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Text(
                        text = count,
                        style = TextStyle(color = ColorProvider(countColor), fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
            WidgetStyle.BIG -> {
                Text(
                    text = count,
                    style = TextStyle(color = ColorProvider(countColor), fontSize = 40.sp, fontWeight = FontWeight.Bold),
                )
                if (state.hasHabit) {
                    Text(
                        text = "beats · ${state.label}",
                        style = TextStyle(color = ColorProvider(pal.textSecondary), fontSize = 11.sp),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Image(
                    provider = ImageProvider(state.art),
                    contentDescription = "Last 7 days",
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Text(
            text = status,
            style = TextStyle(color = ColorProvider(statusColor), fontSize = 12.sp),
            maxLines = 1,
        )
    }
}
