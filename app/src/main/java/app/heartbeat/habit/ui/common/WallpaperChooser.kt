package app.heartbeat.habit.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.habit.data.PrefsState
import app.heartbeat.habit.ui.theme.Accent
import app.heartbeat.habit.wallpaper.HabitWallpaper
import app.heartbeat.habit.wallpaper.WallpaperStyle
import app.heartbeat.habit.wallpaper.WallpaperWhere

/**
 * Pick one of the four wallpaper designs (each drawn from the real habit), where it goes, and whether it
 * prints the habit name. Used by Settings.
 */
@Composable
internal fun WallpaperChooser(
    prefs: PrefsState,
    onSet: (WallpaperStyle, WallpaperWhere, Boolean) -> Unit,
    onTurnOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var styleKey by rememberSaveable { mutableStateOf(prefs.wallpaperStyle) }
    var whereKey by rememberSaveable { mutableStateOf(prefs.wallpaperWhere) }
    var showName by rememberSaveable { mutableStateOf(prefs.wallpaperName) }
    val style = WallpaperStyle.ofKey(styleKey)
    val where = WallpaperWhere.ofKey(whereKey)
    val canSet = HabitWallpaper.supported(context)
    var pictures by remember { mutableStateOf(emptyMap<WallpaperStyle, Bitmap>()) }
    LaunchedEffect(whereKey, showName) {
        pictures = try {
            HabitWallpaper.previews(context, (132 * density).toInt(), WallpaperWhere.ofKey(whereKey), showName)
        } catch (e: Exception) {
            emptyMap()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Accent.surface,
        title = { Text("Wallpaper and lock screen", color = Accent.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "A picture of every day of your habit. It redraws itself when you log and when the day ends.",
                    color = Accent.textSecondary,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (option in WallpaperStyle.entries) {
                        val selected = option == style
                        Column(
                            Modifier
                                .width(132.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(onClickLabel = "Choose the ${option.title} wallpaper") { styleKey = option.key }
                                .padding(4.dp),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(220f / 470f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Accent.background)
                                    .border(if (selected) 2.dp else 1.dp, if (selected) Accent.accent else Accent.line, RoundedCornerShape(16.dp)),
                            ) {
                                pictures[option]?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth()) }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(option.title, color = if (selected) Accent.accent else Accent.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(option.about, color = Accent.textSecondary, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Where", color = Accent.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in WallpaperWhere.entries) {
                        val selected = option == where
                        Text(
                            option.title,
                            color = if (selected) Accent.onAccent else Accent.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) Accent.accent else Accent.line)
                                .clickable(onClickLabel = "Put it on: ${option.title}") { whereKey = option.key }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (where.home) {
                        "This replaces your home wallpaper. Android does not let an app keep a copy of the old one, so if you turn this off you choose your wallpaper again in the phone's settings."
                    } else {
                        "Your home wallpaper is not touched. Turn this off and the lock screen shows your home wallpaper again."
                    },
                    color = Accent.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show habit name", color = Accent.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = showName,
                        onCheckedChange = { showName = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent.accent, checkedThumbColor = Accent.onAccent),
                    )
                }
                if (!canSet) {
                    Text("This phone does not let apps set the wallpaper.", color = Accent.skipped, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSet, onClick = { onSet(style, where, showName) }) {
                Text(if (prefs.wallpaperOn) "Update" else "Set wallpaper", color = if (canSet) Accent.accent else Accent.textSecondary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            if (prefs.wallpaperOn) {
                TextButton(onClick = onTurnOff) { Text("Turn off", color = Accent.textSecondary) }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel", color = Accent.textSecondary) }
            }
        },
    )
}
