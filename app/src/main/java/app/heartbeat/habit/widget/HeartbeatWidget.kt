package app.heartbeat.habit.widget

import app.heartbeat.habit.data.AppClock
import android.content.Context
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.heartbeat.core.BeatLog
import app.heartbeat.core.DayKind
import app.heartbeat.core.HeartState
import app.heartbeat.core.Journey
import app.heartbeat.habit.MainActivity
import app.heartbeat.habit.data.Habit
import app.heartbeat.habit.data.ServiceLocator
import app.heartbeat.habit.ui.theme.Accent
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

/** What the 2x2 widget shows. */
internal data class WidgetState(
    val hasHabit: Boolean,
    val totalBeats: Int,
    val todayLogged: Boolean,
    val ringBeats: Int,
    val ring: Bitmap,
    /** Heart FLATLINE (yesterday skipped, today pending): dim count, "Tap to revive". */
    val flatline: Boolean = false,
)

/**
 * 2x2 home-screen widget: the last 30 days as a small ring, total beats in the middle and today's state.
 * Tap logs today (or opens the app once today is logged / before first run).
 */
class HeartbeatWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext
        val repo = ServiceLocator.repository(app)
        val prefs = ServiceLocator.prefs(app)
        val ringPx = (RING_DP * app.resources.displayMetrics.density).roundToInt()
        val states: Flow<WidgetState> =
            combine(repo.habit, repo.logs, today(), prefs.beatScale, prefs.revivedDays) { habit, logs, day, scale, revived ->
                build(habit, logs, day, ringPx, scale, revived)
            }
                .flowOn(Dispatchers.Default)
        val initial = states.first()
        provideContent {
            val state by states.collectAsState(initial = initial)
            WidgetContent(state)
        }
    }

    private fun build(
        habit: Habit?,
        logs: List<BeatLog>,
        today: LocalDate,
        ringPx: Int,
        beatScale: Float,
        revived: Set<LocalDate>,
    ): WidgetState {
        if (habit == null) {
            return WidgetState(false, 0, false, 0, WidgetRenderer.ring(emptyList(), ringPx, beatScale))
        }
        val snap = Journey.snapshot(habit.startDate, logs, today, revived = revived)
        return WidgetState(
            hasHabit = true,
            totalBeats = snap.stats.totalBeats,
            todayLogged = snap.stats.todayLogged,
            ringBeats = snap.ring.count { it.kind == DayKind.BEAT },
            ring = WidgetRenderer.ring(snap.ring, ringPx, beatScale),
            flatline = snap.heart.state == HeartState.FLATLINE,
        )
    }

    /** Emits today's date now and again just after each local midnight. */
    private fun today(): Flow<LocalDate> = flow {
        while (true) {
            emit(AppClock.today())
            delay(Journey.millisUntilNextMidnight(ZonedDateTime.now()))
        }
    }

    private companion object {
        /** Ring bitmap side in dp before the [WidgetRenderer.MAX_RING_PX] cap. */
        const val RING_DP = 130f
    }
}

@Composable
private fun WidgetContent(state: WidgetState) {
    val size = LocalSize.current
    val context = LocalContext.current

    val base = GlanceModifier.fillMaxSize()
    val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        base.cornerRadius(22.dp).background(Accent.background)
    } else {
        // cornerRadius needs Android 12; draw the rounded background ourselves (same aspect ratio, so it scales evenly).
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density / 3f).roundToInt().coerceIn(24, 160)
        val h = (size.height.value * density / 3f).roundToInt().coerceIn(24, 160)
        val radius = 22f * density / 3f
        val bitmap = remember(w, h) { WidgetRenderer.roundedBackground(w, h, radius) }
        base.background(ImageProvider(bitmap))
    }

    val action = if (state.hasHabit && !state.todayLogged) {
        actionRunCallback<LogTodayAction>()
    } else {
        actionStartActivity<MainActivity>()
    }

    val status = when {
        !state.hasHabit -> "Set up"
        state.todayLogged -> "Beat logged"
        state.flatline -> "Tap to revive"
        else -> "Tap to log"
    }

    Column(
        modifier = background.clickable(action).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(state.ring),
                contentDescription = "${state.ringBeats} beats in the last 30 days",
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Text(
                text = if (state.hasHabit) state.totalBeats.toString() else "–",
                style = TextStyle(
                    color = ColorProvider(
                        when {
                            state.todayLogged -> Accent.accent
                            state.flatline -> Accent.textSecondary
                            else -> Accent.text
                        },
                    ),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Text(
            text = status,
            style = TextStyle(
                color = ColorProvider(
                    when {
                        state.todayLogged -> Accent.accent
                        state.flatline -> Accent.skipped
                        else -> Accent.textSecondary
                    },
                ),
                fontSize = 12.sp,
            ),
            maxLines = 1,
        )
    }
}
