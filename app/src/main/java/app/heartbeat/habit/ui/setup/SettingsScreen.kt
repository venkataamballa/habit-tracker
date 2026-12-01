package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.heartbeat.habit.data.Habit

/** PLACEHOLDER written by the app-shell developer; replace with the real Settings screen. */
@Composable
fun SettingsScreen(habit: Habit, onSave: (Habit) -> Unit, onRestart: () -> Unit, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(habit.name) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
        Button(onClick = { onSave(habit.copy(name = name.trim())) }, enabled = name.isNotBlank()) { Text("Save") }
        TextButton(onClick = onRestart) { Text("Restart journey") }
    }
}
