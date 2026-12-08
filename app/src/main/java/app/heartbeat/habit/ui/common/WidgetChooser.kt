package app.heartbeat.habit.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.habit.R
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.widget.WidgetStyle

/** The picture of a widget style, as shown in the phone's add-widget sheet. */
internal fun widgetPicture(style: WidgetStyle): Int = when (style) {
    WidgetStyle.ARC -> R.drawable.widget_preview_arc
    WidgetStyle.BARS -> R.drawable.widget_preview_bars
    WidgetStyle.THREAD -> R.drawable.widget_preview_thread
}

/** Pick one of the three widgets; each row shows its picture. Used by Settings and by the home tip. */
@Composable
internal fun WidgetChooser(onPick: (WidgetStyle) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("Choose a widget", color = Accent.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (style in WidgetStyle.entries) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClickLabel = "Add the ${style.title} widget") { onPick(style) }
                            .padding(8.dp),
                    ) {
                        Image(
                            painter = painterResource(widgetPicture(style)),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(if (style == WidgetStyle.ARC) 120.dp else 96.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(style.title, color = Accent.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(style.about, color = Accent.textSecondary, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Accent.textSecondary) } },
    )
}
