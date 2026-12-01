package app.heartbeat.habit.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.heartbeat.core.Stats
import app.heartbeat.habit.ui.theme.Accent

/** PLACEHOLDER written by the app-shell developer; replace with the real Stats screen. */
@Composable
fun StatsScreen(stats: Stats, habitName: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(habitName, color = Accent.text)
        Text("Total beats: ${stats.totalBeats}", color = Accent.text)
        Text("Current streak: ${stats.currentStreak} · best ${stats.bestStreak}", color = Accent.text)
        Text("Hit rate: ${(stats.hitRate * 100).toInt()}%", color = Accent.textSecondary)
    }
}
