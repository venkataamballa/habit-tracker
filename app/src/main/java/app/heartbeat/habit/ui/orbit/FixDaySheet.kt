package app.heartbeat.habit.ui.orbit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
 * A skipped day: "Tue 3 Dec was missed" with two ways back. "I did it · mark done" (forgot to log: the
 * existing fix) and "Use CPR to revive (N left)" (really missed: a banked CPR bridges the streak). With no
 * CPR banked the second choice is disabled and says how to earn one. The chosen action runs after the sheet
 * has slid away; [onDismiss] runs whenever the sheet is gone (after a choice too).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FixDaySheet(
    date: LocalDate,
    cprLeft: Int,
    onMarkDone: () -> Unit,
    onRevive: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Ignore a second tap while the sheet slides away (no double fix / double CPR).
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
                text = "${fixDayLabel(date)} was missed",
                color = Accent.text,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Did it but forgot to log? Mark it done. Really missed it? A CPR keeps the streak alive.",
                color = Accent.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            Button(
                onClick = { closeThen(onMarkDone) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent.accent,
                    contentColor = Accent.onAccent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text("I did it \u00b7 mark done", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            val canRevive = cprLeft > 0
            OutlinedButton(
                onClick = { closeThen(onRevive) },
                enabled = canRevive,
                border = BorderStroke(1.dp, if (canRevive) Accent.highlight else Accent.line),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Accent.highlight,
                    disabledContentColor = Accent.textSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = if (canRevive) "Use CPR to revive ($cprLeft left)" else "Earn one with a 7-day streak",
                    fontSize = 15.sp,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { closeThen {} },
                    colors = ButtonDefaults.textButtonColors(contentColor = Accent.textSecondary),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel", fontSize = 15.sp)
                }
            }
        }
    }
}
