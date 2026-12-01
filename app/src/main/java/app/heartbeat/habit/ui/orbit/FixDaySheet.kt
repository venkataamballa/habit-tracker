package app.heartbeat.habit.ui.orbit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FIX_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "Tue 3 Dec". */
internal fun fixDayLabel(date: LocalDate): String = date.format(FIX_DATE)

/**
 * "Mark Tue 3 Dec as done?" with Mark done / Cancel. [onConfirm] runs after the sheet has slid away;
 * [onDismiss] runs whenever the sheet is gone (after confirm too), so the caller can forget the date.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FixDaySheet(
    date: LocalDate,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Ignore a second tap while the sheet slides away (no double fix).
    val closing = remember { mutableStateOf(false) }

    fun closeThen(action: () -> Unit) {
        if (closing.value) return
        closing.value = true
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            action()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Accent.surface,
        contentColor = Accent.text,
        scrimColor = Accent.background.copy(alpha = 0.6f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text(
                text = "Mark ${fixDayLabel(date)} as done?",
                color = Accent.text,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "It becomes a beat with a small dot, so the record stays honest.",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = { closeThen {} },
                    colors = ButtonDefaults.textButtonColors(contentColor = Accent.textSecondary),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel", fontSize = 15.sp)
                }
                Button(
                    onClick = { closeThen(onConfirm) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent.accent,
                        contentColor = Accent.onAccent,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Mark done", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
