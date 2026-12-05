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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.width
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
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
import java.time.format.TextStyle as DayNameStyle
import java.util.Locale
import kotlin.math.roundToInt

/** The three widgets venkat picked on 5 Dec 2026: D1 "Arc" (small), D2 "Bars" and D3 "Thread" (wide). */
enum class WidgetStyle(val title: String, val about: String) {
    ARC("Arc", "Small. One ring of your last 30 days with your count inside."),
    BARS("Bars", "Wide. This week as seven bars beside your count."),
    THREAD("Thread", "Wide. This week as dots joined by a line, with a Log today button."),
}

/** What a widget shows. */
internal data class WidgetState(
    val hasHabit: Boolean,
    val totalBeats: Int,
    val todayLogged: Boolean,
    val art: Bitmap,
    val palette: HeartbeatPalette,
    /** The task itself, e.g. "Read 10 pages". */
    val name: String = "",
    /** When it is planned, e.g. "after dinner"; empty when the habit has no cue. */
    val cue: String = "",
    /** Run of beats ending today or yesterday. */
    val streak: Int = 0,
    /** Badge word: Strong / Steady / Faint / Quiet / Recovering. */
    val label: String = "",
    /** 2+ days missed: logging here revives quietly; the revival can be replayed in the app. */
    val comeback: Boolean = false,
)

/**
 * Home-screen widgets. All three show the task. "Arc": the last 30 days round one ring with the count inside.
 * "Bars" and "Thread": the last 7 days beside the count. Tap logs today (or opens the app once today is logged /
 * before first run). Colours follow the app's palette and light/dark choice.
 */
abstract class BaseHeartbeatWidget(private val style: WidgetStyle) : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appCtx = context.applicationContext
        val repo = ServiceLocator.repository(appCtx)
        val prefs = ServiceLocator.prefs(appCtx)
        val density = appCtx.resources.displayMetrics.density
        val systemDark = (appCtx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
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

    private fun art(kinds: List<DayKind>, letters: List<String>, density: Float, pal: HeartbeatPalette): Bitmap = when (style) {
        WidgetStyle.ARC -> WidgetRenderer.arc(if (kinds.size <= WidgetRenderer.DOTS) kinds else kinds.takeLast(WidgetRenderer.DOTS), (ARC_DP * density).roundToInt(), pal)
        WidgetStyle.BARS -> WidgetRenderer.bars(kinds.takeLast(7), letters, (BARS_DP * density).roundToInt(), pal)
        WidgetStyle.THREAD -> WidgetRenderer.thread(kinds.takeLast(7), letters, (THREAD_DP * density).roundToInt(), pal)
    }

    private fun build(habit: Habit?, logs: List<BeatLog>, today: LocalDate, p: PrefsState, density: Float, systemDark: Boolean): WidgetState {
        val dark = when (ThemeMode.ofKey(p.mode)) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        val pal = Palettes.of(p.palette, light = !dark)
        if (habit == null) return WidgetState(false, 0, false, art(emptyList(), emptyList(), density, pal), pal)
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
        val letters = report.days.takeLast(7).map { it.date.dayOfWeek.getDisplayName(DayNameStyle.NARROW, Locale.getDefault()) }
        return WidgetState(
            hasHabit = true,
            totalBeats = report.totalBeats,
            todayLogged = report.todayLogged,
            art = art(report.days.map { it.kind }, letters, density, pal),
            palette = pal,
            name = if (p.widgetName) habit.name.trim() else "",
            cue = if (p.widgetName) habit.cue?.trim()?.trimEnd('.')?.replaceFirstChar { it.lowercase() }.orEmpty() else "",
            streak = report.streak,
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
        /** Art widths in dp before the renderer's caps. */
        const val ARC_DP = 170f
        const val BARS_DP = 200f
        const val THREAD_DP = 320f
    }
}

/** "Arc", the small widget (keeps the original receiver, so widgets already placed stay). */
class HeartbeatWidget : BaseHeartbeatWidget(WidgetStyle.ARC)

/** "Bars", wide (keeps the old Big number receiver, so a placed one turns into Bars). */
class HeartbeatBigWidget : BaseHeartbeatWidget(WidgetStyle.BARS)

/** "Thread", wide. */
class HeartbeatThreadWidget : BaseHeartbeatWidget(WidgetStyle.THREAD)

@Composable
private fun WidgetContent(state: WidgetState, style: WidgetStyle) {
    val size = LocalSize.current
    val context = LocalContext.current
    val pal = state.palette

    val base = GlanceModifier.fillMaxSize()
    val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        base.cornerRadius(26.dp).background(pal.background)
    } else {
        // cornerRadius needs Android 12; draw the rounded background ourselves (same aspect ratio, so it scales evenly).
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density / 3f).roundToInt().coerceIn(24, 160)
        val h = (size.height.value * density / 3f).roundToInt().coerceIn(24, 160)
        val radius = 26f * density / 3f
        val bitmap = remember(w, h, pal) { WidgetRenderer.roundedBackground(w, h, radius, pal) }
        base.background(ImageProvider(bitmap))
    }

    val action = when {
        // A revival day: open the app straight into today's revival (dev guide screen 37).
        state.hasHabit && state.comeback -> actionStartActivity(
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_RITUAL, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        state.hasHabit && !state.todayLogged -> actionRunCallback<LogTodayAction>()
        else -> actionStartActivity<MainActivity>()
    }

    val pending = state.hasHabit && !state.todayLogged && !state.comeback
    val status = when {
        !state.hasHabit -> "Set up"
        state.todayLogged -> "Done today"
        state.comeback -> "Bring it back"
        else -> "Tap to log"
    }
    val statusColor = when {
        state.todayLogged -> pal.accent
        state.comeback -> pal.skipped
        else -> pal.textSecondary
    }
    val run = if (state.streak >= 2) "${state.streak} in a row" else state.label
    val count = if (state.hasHabit) state.totalBeats.toString() else "–"
    val secondary = ColorProvider(pal.textSecondary)
    val text = ColorProvider(pal.text)

    if (style == WidgetStyle.ARC) {
        Box(modifier = background.clickable(action).padding(8.dp), contentAlignment = Alignment.Center) {
            Image(
                provider = ImageProvider(state.art),
                contentDescription = "Your last 30 days",
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = GlanceModifier.width(96.dp)) {
                if (state.name.isNotEmpty()) {
                    Text(
                        text = state.name.uppercase(),
                        style = TextStyle(color = secondary, fontSize = 9.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                        maxLines = 1,
                    )
                }
                Text(text = count, style = TextStyle(color = text, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Text(
                    text = if (state.todayLogged && state.streak >= 2) run else status,
                    style = TextStyle(color = ColorProvider(if (pending) pal.highlight else statusColor), fontSize = 11.sp, textAlign = TextAlign.Center),
                    maxLines = 1,
                )
            }
        }
        return
    }

    Column(modifier = background.clickable(action).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.name.ifEmpty { "Heartbeat" },
                style = TextStyle(color = text, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            if (state.cue.isNotEmpty()) {
                Text(
                    text = "  ·  ${state.cue}",
                    style = TextStyle(color = secondary, fontSize = 13.sp),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
        if (style == WidgetStyle.BARS) {
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = GlanceModifier.width(104.dp)) {
                    Text(text = count, style = TextStyle(color = text, fontSize = 34.sp, fontWeight = FontWeight.Bold))
                    if (state.hasHabit) Text(text = "beats · $run", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(text = status, style = TextStyle(color = ColorProvider(if (pending) pal.highlight else statusColor), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
                Image(
                    provider = ImageProvider(state.art),
                    contentDescription = "Last 7 days",
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    contentScale = ContentScale.Fit,
                )
            }
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text = count, style = TextStyle(color = text, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    if (state.hasHabit) {
                        Text(text = "beats", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
                        Text(text = run, style = TextStyle(color = ColorProvider(pal.highlight), fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    }
                }
                if (pending) {
                    Box(
                        modifier = GlanceModifier.cornerRadius(16.dp).background(pal.accent).padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "Log today", style = TextStyle(color = ColorProvider(pal.onAccent), fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                } else {
                    Text(text = status, style = TextStyle(color = ColorProvider(statusColor), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
            Image(
                provider = ImageProvider(state.art),
                contentDescription = "Last 7 days",
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}
