package app.heartbeat.habit.ui.orbit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.heartbeat.habit.ui.theme.Accent
import java.time.LocalDate

/** PLACEHOLDER written by the app-shell developer; replace with the real Orbit screen. */
@Composable
fun OrbitScreen(
    state: OrbitUiState,
    onLogToday: () -> Unit,
    onUndoToday: () -> Unit,
    onFixDay: (LocalDate) -> Unit,
    onUndoFix: (LocalDate) -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(state.habitName, color = Accent.text)
        Text("Day ${state.dayNumber} of ${state.journeyLength}", color = Accent.textSecondary)
        Text("${state.totalBeats} beats · streak ${state.currentStreak}", color = Accent.text)
        if (state.todayLogged) {
            TextButton(onClick = onUndoToday) { Text("Beat logged · undo") }
        } else {
            Button(onClick = onLogToday) { Text("Log today's beat") }
        }
        TextButton(onClick = onOpenStats) { Text("Stats") }
        TextButton(onClick = onOpenSettings) { Text("Settings") }
    }
}
