package app.heartbeat.habit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.heartbeat.habit.ui.orbit.OrbitScreen
import app.heartbeat.habit.ui.setup.FirstRunScreen
import app.heartbeat.habit.ui.setup.SettingsScreen
import app.heartbeat.habit.ui.stats.StatsScreen
import app.heartbeat.habit.ui.theme.Accent

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        // Dark, edge-to-edge: transparent bars over Accent.background, light bar icons.
        val bars = SystemBarStyle.dark(Accent.background.copy(alpha = 0f).toArgb())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this, MainViewModel.Factory)[MainViewModel::class.java]
        setContent { HeartbeatRoot(viewModel) }
    }

    override fun onResume() {
        super.onResume()
        // The date may have changed while we were in the background (or the device slept).
        viewModel.refreshToday()
    }
}

/**
 * Root of the UI. Applies the dark Material theme (from [Accent]) and system-bar insets
 * (safeDrawing) once here, so screens should NOT add their own inset padding.
 */
@Composable
fun HeartbeatRoot(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val screen by viewModel.screen.collectAsStateWithLifecycle()

    HeartbeatTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Accent.background,
            contentColor = Accent.text,
        ) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when (val s = state) {
                    MainUiState.Loading -> Unit
                    MainUiState.FirstRun -> FirstRunScreen(onDone = viewModel::saveHabit)
                    is MainUiState.Ready -> {
                        BackHandler(enabled = screen != Screen.Orbit) { viewModel.back() }
                        when (screen) {
                            Screen.Orbit -> OrbitScreen(
                                state = s.orbit,
                                onLogToday = viewModel::logToday,
                                onUndoToday = viewModel::undoToday,
                                onFixDay = viewModel::fixDay,
                                onUndoFix = viewModel::undoFix,
                                onReviveDay = viewModel::reviveDay,
                                onUndoRevive = viewModel::unrevive,
                                onOpenStats = { viewModel.navigate(Screen.Stats) },
                                onOpenSettings = { viewModel.navigate(Screen.Settings) },
                            )
                            Screen.Stats -> StatsScreen(
                                stats = s.stats,
                                habitName = s.habit.name,
                                onBack = { viewModel.back() },
                            )
                            Screen.Settings -> SettingsScreen(
                                habit = s.habit,
                                onSave = viewModel::saveHabit,
                                onRestart = viewModel::restart,
                                onBack = { viewModel.back() },
                                beatScale = s.orbit.beatScale,
                                onBeatScaleChange = viewModel::setBeatScale,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Material3 theme mapped onto [Accent] so stock components (fields, sheets, snackbars, pickers) match. */
@Composable
fun HeartbeatTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Accent.accent,
        onPrimary = Accent.onAccent,
        primaryContainer = Accent.surface,
        onPrimaryContainer = Accent.accent,
        secondary = Accent.highlight,
        onSecondary = Accent.onAccent,
        secondaryContainer = Accent.surface,
        onSecondaryContainer = Accent.text,
        tertiary = Accent.skipped,
        onTertiary = Accent.background,
        background = Accent.background,
        onBackground = Accent.text,
        surface = Accent.surface,
        onSurface = Accent.text,
        surfaceVariant = Accent.surface,
        onSurfaceVariant = Accent.textSecondary,
        surfaceTint = Accent.surface,
        inverseSurface = Accent.lineStrong,
        inverseOnSurface = Accent.text,
        inversePrimary = Accent.accent,
        outline = Accent.lineStrong,
        outlineVariant = Accent.line,
        scrim = Accent.background,
        surfaceBright = Accent.lineStrong,
        surfaceDim = Accent.background,
        surfaceContainerLowest = Accent.background,
        surfaceContainerLow = Accent.surface,
        surfaceContainer = Accent.surface,
        surfaceContainerHigh = Accent.surface,
        surfaceContainerHighest = Accent.line,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
