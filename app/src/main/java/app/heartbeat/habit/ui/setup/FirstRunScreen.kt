package app.heartbeat.habit.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.heartbeat.habit.data.Habit
import java.time.LocalDate

/** PLACEHOLDER written by the app-shell developer; replace with the real first-run screen. */
@Composable
fun FirstRunScreen(onDone: (Habit) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Name your habit")
        OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
        Button(
            onClick = { onDone(Habit(name.trim(), LocalDate.now(), null)) },
            enabled = name.isNotBlank(),
        ) { Text("Start") }
    }
}
