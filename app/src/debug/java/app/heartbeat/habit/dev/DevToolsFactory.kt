package app.heartbeat.habit.dev

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Build
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.heartbeat.core.PulseCharacter
import app.heartbeat.core.PulseLanding
import app.heartbeat.core.Ritual
import app.heartbeat.habit.data.AppClock
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Debug builds: the real developer tools. */
object DevToolsFactory {
    fun create(): DevTools = RealDevTools
}

private const val PREFS = "heartbeat_dev_mode"
private const val KEY_ON = "on"
private const val KEY_OFFSET = "clock_offset"
private const val KEY_TIME = "clock_time"
private const val KEY_FAST_MIN = "clock_fast_seconds"
private const val KEY_FAST_REAL = "clock_fast_real"
private const val KEY_FAST_APP = "clock_fast_app"

private val DevBg = Color(0xF0101418)

/** The tools panel is nearly see-through so the screen under it stays visible. */
private val DevPanelBg = Color(0x33101418)
private val DevText = Color(0xFFE8EAED)
private val DevDim = Color(0xFF9AA0A6)
private val DevAccent = Color(0xFF4FC3F7)

internal object RealDevTools : DevTools {
    override val available: Boolean = true

    override fun isOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    override fun setOn(context: Context, on: Boolean) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val e = p.edit().putBoolean(KEY_ON, on)
        if (!on) e.remove(KEY_OFFSET).remove(KEY_TIME).remove(KEY_FAST_MIN).remove(KEY_FAST_REAL).remove(KEY_FAST_APP)
        e.commit()
        restart(context)
    }

    override fun install(app: Application) {
        if (!isOn(app)) {
            AppClock.reset()
            return
        }
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        AppClock.offsetDays = p.getLong(KEY_OFFSET, 0L)
        AppClock.fixedTime = p.getString(KEY_TIME, null)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val fast = p.getInt(KEY_FAST_MIN, 0)
        val fastApp = p.getString(KEY_FAST_APP, null)?.let { runCatching { java.time.LocalDateTime.parse(it) }.getOrNull() }
        if (fast > 0 && fastApp != null) {
            AppClock.daySeconds = fast
            AppClock.fastRealStart = p.getLong(KEY_FAST_REAL, System.currentTimeMillis())
            AppClock.fastAppStart = fastApp
        }
    }

    fun saveClock(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_OFFSET, AppClock.offsetDays)
            .putString(KEY_TIME, AppClock.fixedTime?.toString())
            .putInt(KEY_FAST_MIN, AppClock.daySeconds ?: 0)
            .putLong(KEY_FAST_REAL, AppClock.fastRealStart)
            .putString(KEY_FAST_APP, AppClock.fastAppStart?.toString())
            .apply()
    }

    fun restart(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }

    @Composable
    override fun Overlay(host: DevHost) {
        val context = LocalContext.current
        if (!isOn(context)) return
        DevOverlay(host, this)
    }
}

/** One saved test comment. */
internal data class DevComment(val id: String, val screen: String, val note: String, val state: Map<String, String>, val shot: File?)

internal object CommentStore {
    fun dir(context: Context): File = File(context.filesDir, "dev-comments").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name } ?: emptyList()

    fun save(context: Context, c: DevComment) {
        val json = buildString {
            append("{\n")
            append("  \"id\": \"").append(esc(c.id)).append("\",\n")
            append("  \"screen\": \"").append(esc(c.screen)).append("\",\n")
            append("  \"note\": \"").append(esc(c.note)).append("\",\n")
            append("  \"screenshot\": ").append(if (c.shot != null) "\"${c.shot.name}\"" else "null").append(",\n")
            append("  \"state\": {")
            append(c.state.entries.joinToString(",") { "\n    \"${esc(it.key)}\": \"${esc(it.value)}\"" })
            append("\n  }\n}\n")
        }
        File(dir(context), "${c.id}.json").writeText(json)
    }

    fun export(context: Context, summary: Map<String, String>): File {
        val out = File(context.cacheDir, "dev-export").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val zip = File(out, "heartbeat-report-$stamp.zip")
        ZipOutputStream(FileOutputStream(zip)).use { z ->
            val readme = buildString {
                append("Heartbeat developer report\n")
                append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                append("Exported: $stamp\n\nState now:\n")
                summary.forEach { (k, v) -> append("  $k: $v\n") }
                append("\nComments: ${list(context).size}\n")
            }
            z.putNextEntry(ZipEntry("README.txt")); z.write(readme.toByteArray()); z.closeEntry()
            dir(context).listFiles()?.forEach { f ->
                z.putNextEntry(ZipEntry("comments/${f.name}"))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        return zip
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}

private fun capture(view: View): Bitmap? = try {
    val root = view.rootView
    if (root.width <= 0 || root.height <= 0) null
    else Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(android.graphics.Canvas(it)) }
} catch (e: Exception) {
    null
}

private enum class Panel { NONE, TOOLS, CAPTURING, COMMENT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DevOverlay(host: DevHost, tools: RealDevTools) {
    val context = LocalContext.current
    val view = LocalView.current
    var panel by remember { mutableStateOf(Panel.NONE) }
    var shot by remember { mutableStateOf<Bitmap?>(null) }
    var shotState by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var shotScreen by remember { mutableStateOf("") }
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(panel) {
        if (panel == Panel.CAPTURING) {
            delay(250) // let the overlay disappear from the frame
            shotScreen = host.screenName
            shotState = host.stateSummary()
            shot = capture(view)
            panel = Panel.COMMENT
        }
    }
    LaunchedEffect(toast) {
        if (toast != null) { delay(2200); toast = null }
    }

    Box(Modifier.fillMaxSize()) {
        val caption = DevOverrides.showCaption
        if (caption != null && panel == Panel.NONE && !DevOverrides.cardOpen) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 36.dp, start = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(20.dp)).background(DevBg).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(caption, color = DevText, fontSize = 13.sp)
                Chip("Stop") { host.stopShow() }
            }
        }
        val tourTitle = DevOverrides.tourTitle
        if (tourTitle != null && panel == Panel.NONE && !DevOverrides.cardOpen) {
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp, start = 10.dp, end = 10.dp)
                    .clip(RoundedCornerShape(14.dp)).background(DevBg).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(tourTitle, color = DevText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(DevOverrides.tourHint, color = DevDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("‹ Back") { host.tourMove(-1) }
                    Chip("↺ Again") { host.tourMove(0) }
                    if (DevOverrides.tourNeedsGo) Chip("Go ▶", selected = true) { host.tourGo() }
                    Chip("Next ›") { host.tourMove(1) }
                    Chip("End") { host.stopTour() }
                }
            }
        }
        when (panel) {
            Panel.NONE -> Row(
                Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Bubble("DEV") { panel = Panel.TOOLS }
                Bubble("✎") { panel = Panel.CAPTURING }
            }
            Panel.CAPTURING -> Unit
            Panel.TOOLS -> ToolsPanel(
                host = host,
                tools = tools,
                onClose = { panel = Panel.NONE },
                onComment = { panel = Panel.CAPTURING },
                onToast = { toast = it },
            )
            Panel.COMMENT -> CommentEditor(
                shot = shot,
                onCancel = { panel = Panel.NONE; shot = null },
                onSave = { note, marked ->
                    val id = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    var file: File? = null
                    if (marked != null) {
                        file = File(CommentStore.dir(context), "$id.png")
                        FileOutputStream(file).use { marked.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    CommentStore.save(context, DevComment(id, shotScreen, note, shotState, file))
                    shot = null
                    panel = Panel.NONE
                    toast = "Comment saved (${CommentStore.list(context).size})"
                },
            )
        }
        toast?.let {
            Text(
                it,
                color = DevText,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
                    .clip(RoundedCornerShape(8.dp)).background(DevBg).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Bubble(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(DevBg).border(1.dp, DevAccent, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = DevAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolsPanel(host: DevHost, tools: RealDevTools, onClose: () -> Unit, onComment: () -> Unit, onToast: (String) -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val summary = remember(tick, host.screenName) { host.stateSummary() }
    Column(
        Modifier.fillMaxSize().background(DevPanelBg)
            // A tap anywhere that is not a button closes the panel (buttons take their own taps first).
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Developer mode", color = DevText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip("Close", onClick = onClose)
        }
        Text("Test data only. Your real beats are untouched.", color = DevDim, fontSize = 12.sp)

        Section("Step by step")
        Text("Sets up each interaction (first beat, pulses, Lub-dub, Full circle, Habit check, CPR moments, all nine revivals, Full heart) and waits for you to do it. Use ‹ and › to move, ↺ to set it up again.", color = DevDim, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("▶ Try each interaction") { host.startTour(); onClose() }
        }

        Section("Auto show")
        Text("Plays every interaction one after the other: daily pulses, Lub-dub, Full circle, CPR moments, all nine revivals, Full heart. About 3 minutes.", color = DevDim, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("▶ Play all interactions") { host.startShow(); onClose() }
        }

        Section("State · ${host.screenName}")
        summary.forEach { (k, v) -> Text("$k: $v", color = DevDim, fontSize = 12.sp) }

        Section("Clock (today is ${AppClock.today()})")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-7L, -1L, 1L, 2L, 4L, 7L, 30L).forEach { d ->
                Chip(if (d > 0) "+$d day" else "$d day") {
                    AppClock.shiftDays(d); tools.saveClock(context); host.clockChanged(); tick++
                }
            }
            Chip("23:59") { AppClock.fixedTime = LocalTime.of(23, 59); tools.saveClock(context); host.clockChanged(); tick++ }
            Chip("00:01") { AppClock.fixedTime = LocalTime.of(0, 1); tools.saveClock(context); host.clockChanged(); tick++ }
            Chip("Real clock") { AppClock.reset(); tools.saveClock(context); host.clockChanged(); tick++ }
        }

        fun dayLabel(sec: Int) = if (sec < 60) "$sec sec" else "${sec / 60} min"
        Section("Fast days (" + (AppClock.daySeconds?.let { "a day lasts " + dayLabel(it) } ?: "normal speed") + ")")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(30, 180, 300, 600).forEach { sec ->
                Chip("Day = " + dayLabel(sec), selected = AppClock.daySeconds == sec) {
                    AppClock.startFast(sec); tools.saveClock(context); host.clockChanged(); tick++
                    onToast("A day now lasts " + dayLabel(sec))
                }
            }
            Chip("Normal speed", selected = AppClock.daySeconds == null) {
                if (AppClock.daySeconds != null) AppClock.stopFast()
                tools.saveClock(context); host.clockChanged(); tick++
            }
        }

        Section("Fill history (B beat, S skip, P pause)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val patterns = linkedMapOf(
                "Fresh" to "",
                "7 straight" to "BBBBBBB",
                "Missed 1" to "BBBBBBS",
                "Missed 3" to "BBBBBBBSSS",
                "Missed 5" to "BBBBBBBBBBBBBBSSSSS",
                "Missed 7" to "BBBBBBBBBBSSSSSSS",
                "Missed 10" to "BBBBBBBBBBSSSSSSSSSS",
                "CPR x2 + miss 2" to "BBBBBBBBBBBBBBSS",
                "Paused 3" to "BBBBBPPPB",
                "Day 65 of 66" to "B".repeat(64),
                "Day 40, patchy" to (1..39).joinToString("") { if (it % 6 == 0) "S" else "B" },
                "Year+" to (1..400).joinToString("") { if (it % 9 == 0) "S" else "B" },
            )
            patterns.forEach { (label, p) ->
                Chip(label) { host.fillHistory(p, if (label == "Day 65 of 66") 66 else null); onToast("Filled: $label"); tick++ }
            }
            Chip("Endless") { host.fillHistory("BBBBBBBBBB", -1); tick++ }
        }

        Section("Daily pulse")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Seeded", selected = DevOverrides.character == null) { DevOverrides.character = null }
            PulseCharacter.entries.forEach { c ->
                Chip(c.title, selected = DevOverrides.character == c) { DevOverrides.character = c }
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Seeded landing", selected = DevOverrides.landing == null) { DevOverrides.landing = null }
            PulseLanding.entries.forEach { l ->
                Chip(l.title, selected = DevOverrides.landing == l) { DevOverrides.landing = l }
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Replay pulse") { host.replayPulse(); onClose() }
            Chip("Slow motion", selected = DevOverrides.slowMotion) { DevOverrides.slowMotion = !DevOverrides.slowMotion }
            Chip("Reduced motion", selected = DevOverrides.reducedMotion) { DevOverrides.reducedMotion = !DevOverrides.reducedMotion }
            Chip("Show seed", selected = DevOverrides.showSeed) { DevOverrides.showSeed = !DevOverrides.showSeed }
        }

        Section("Pulse strength (" + (DevOverrides.pulseStrength * 100).toInt() + "%)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Quiet" to 0.25f, "Soft" to 0.5f, "Medium" to 0.75f, "Bold" to 1f).forEach { (name, v) ->
                Chip(name, selected = DevOverrides.pulseStrength == v) { DevOverrides.pulseStrength = v }
            }
        }

        Section("Revivals")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Today's", selected = DevOverrides.ritual == null) { DevOverrides.ritual = null }
            Ritual.entries.forEach { r ->
                Chip(r.title, selected = DevOverrides.ritual == r) { DevOverrides.ritual = r }
            }
        }
        Spacer(Modifier.height(6.dp))
        Chip("Open revival") { host.openRitual(); onClose() }

        Section("Moments")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("lubdub" to "Lub-dub", "fullcircle" to "Full circle", "check" to "Habit check", "lastday" to "Full heart",
                "compressions" to "Compressions", "spark" to "Spark bridge", "spare" to "Spare beats", "kintsugi" to "Kintsugi").forEach { (k, label) ->
                Chip(label) {
                    host.trigger(k)
                    onToast(if (k in setOf("lubdub", "fullcircle", "check", "lastday")) "$label set up. Tap Log today\u2019s beat" else "$label plays now")
                    onClose()
                }
            }
            Chip("Reset first-time cards") { host.resetFirstTime(); onToast("Story cards will show again") }
        }

        Section("Look")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("amber" to "dark", "amber" to "light", "neon" to "dark", "neon" to "light", "amber" to "system").forEach { (p, m) ->
                Chip("$p · $m") { host.setLook(p, m) }
            }
            listOf(0.6f, 1f, 1.4f).forEach { s -> Chip("Beat ×$s") { host.setBeatScale(s) } }
        }

        Section("Reminders and widgets")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Send reminder now") { host.sendReminder(); onToast("Reminder sent") }
            Chip("Refresh widgets") { host.refreshWidgets(); onToast("Widgets refreshed") }
        }

        Section("Feedback (${CommentStore.list(context).size} comments)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Comment on this screen") { onComment() }
            Chip("Export report") {
                val zip = CommentStore.export(context, host.stateSummary())
                val uri = FileProvider.getUriForFile(context, context.packageName + ".devfiles", zip)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Chip("Clear comments") { CommentStore.clear(context); tick++; onToast("Comments cleared") }
        }

        Section("Reset")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Reset test data") { host.resetDevData(); DevOverrides.clear(); onToast("Test data cleared") }
            Chip("Turn developer mode off") { DevOverrides.clear(); tools.setOn(context, false) }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(18.dp))
    Text(title, color = DevText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.Black else DevText,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) DevAccent else Color(0xFF263238))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    )
}

/** Screenshot + finger markup + note. Markup is drawn in red and burnt into the saved PNG. */
@Composable
private fun CommentEditor(shot: Bitmap?, onCancel: () -> Unit, onSave: (String, Bitmap?) -> Unit) {
    var note by remember { mutableStateOf("") }
    val strokes = remember { mutableStateListOf<MutableList<Offset>>() }
    var tick by remember { mutableStateOf(0) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    Column(Modifier.fillMaxSize().background(DevBg).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Comment", color = DevText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip("Undo mark") { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex); tick++ }
            Spacer(Modifier.size(6.dp))
            Chip("Cancel", onClick = onCancel)
            Spacer(Modifier.size(6.dp))
            Chip("Save", selected = true) {
                val marked = shot?.let { burn(it, strokes, boxSize) }
                onSave(note.trim(), marked)
            }
        }
        Text("Draw on the screenshot to point at things.", color = DevDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = note,
            onValueChange = { note = it },
            textStyle = TextStyle(color = DevText, fontSize = 14.sp),
            cursorBrush = SolidColor(DevAccent),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF263238)).padding(10.dp),
            decorationBox = { inner ->
                if (note.isEmpty()) Text("What's wrong or what should change?", color = DevDim, fontSize = 14.sp)
                inner()
            },
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.weight(1f).fillMaxWidth().onSizeChanged { boxSize = it }
                .pointerInputMarkup(onStart = { strokes.add(mutableListOf(it)); tick++ }, onMove = { strokes.lastOrNull()?.add(it); tick++ }),
        ) {
            if (shot != null) {
                Image(shot.asImageBitmap(), contentDescription = "Screenshot", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Text("Screenshot not available", color = DevDim, modifier = Modifier.align(Alignment.Center))
            }
            Canvas(Modifier.fillMaxSize()) {
                if (tick < 0) return@Canvas
                strokes.forEach { s ->
                    for (i in 1 until s.size) drawLine(Color.Red, s[i - 1], s[i], 4.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

private fun Modifier.pointerInputMarkup(onStart: (Offset) -> Unit, onMove: (Offset) -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { onStart(it) },
                onDrag = { change, _ -> onMove(change.position) },
            )
        },
    )

/** Map the strokes from the Fit-scaled box back onto the bitmap and draw them in. */
private fun burn(src: Bitmap, strokes: List<List<Offset>>, box: IntSize): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, true)
    if (box.width == 0 || box.height == 0 || strokes.isEmpty()) return out
    val scale = minOf(box.width.toFloat() / src.width, box.height.toFloat() / src.height)
    val dx = (box.width - src.width * scale) / 2f
    val dy = (box.height - src.height * scale) / 2f
    val paint = Paint().apply {
        color = android.graphics.Color.RED
        strokeWidth = 10f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        isAntiAlias = true
    }
    val c = android.graphics.Canvas(out)
    strokes.forEach { s ->
        for (i in 1 until s.size) {
            c.drawLine((s[i - 1].x - dx) / scale, (s[i - 1].y - dy) / scale, (s[i].x - dx) / scale, (s[i].y - dy) / scale, paint)
        }
    }
    return out
}
