package app.heartbeat.habit.ui.ritual

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.heartbeat.core.Ritual
import app.heartbeat.habit.HomeState
import app.heartbeat.habit.ui.common.BackButton
import app.heartbeat.habit.ui.orbit.StoryCard
import app.heartbeat.habit.ui.theme.Accent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * One comeback ritual, full screen. Shared grammar for all of them (dev guide "Ritual host"):
 * - a header with Back and a "?" that replays the story card,
 * - the ritual's own canvas and one gesture (hold, or drag for Pluck and Stitch),
 * - "Tap instead of hold" in Settings turns every hold into one tap that plays by itself,
 * - "Just log today" always logs a plain beat and leaves,
 * - the shared ending: the done line, one heartbeat, then back to Orbit,
 * - replay mode (from home's "Replay") plays everything but logs nothing.
 */
@Composable
fun RitualHost(
    ritual: Ritual,
    replay: Boolean,
    home: HomeState,
    onRemember: (Ritual) -> Unit,
    onComplete: (Ritual) -> Unit,
    onSeen: (String) -> Unit,
    onFixDay: (LocalDate) -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tapMode = home.prefs.tapInsteadOfHold
    val progress = remember(ritual) { Animatable(0f) }
    var done by remember(ritual) { mutableStateOf(false) }
    var showCard by remember(ritual) { mutableStateOf("card:${ritual.key}" !in home.prefs.seen) }
    var introOpen by remember(ritual) { mutableStateOf("intro" !in home.prefs.seen && !replay) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var breaths by remember(ritual) { mutableIntStateOf(0) }
    /** "Hold a little longer" after letting go early; cleared on the next touch. */
    var early by remember(ritual) { mutableStateOf(false) }

    LaunchedEffect(ritual) { if (!replay) onRemember(ritual) }

    fun finish() {
        if (done) return
        done = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            progress.snapTo(1f)
            delay(1700)
            if (!replay) onComplete(ritual)
            onClose()
        }
    }

    val gesture = Modifier.pointerInput(ritual, tapMode, done) {
        if (done) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = down.position
            early = false
            dragX = 0f
            dragY = 0f
            when {
                tapMode -> {
                    // One tap plays the whole ritual by itself.
                    holdJob?.cancel()
                    holdJob = scope.launch {
                        progress.animateTo(1f, tween(1400, easing = FastOutSlowInEasing))
                        finish()
                    }
                }
                ritual == Ritual.PLUCK || ritual == Ritual.STITCH -> Unit
                else -> {
                    holdJob?.cancel()
                    val ms = holdMillis(ritual)
                    holdJob = scope.launch {
                        val left = ((1f - progress.value) * ms).toInt().coerceAtLeast(1)
                        progress.animateTo(1f, tween(left, easing = LinearEasing))
                        if (ritual == Ritual.BREATHE) {
                            breaths++
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (breaths >= 3) finish() else progress.snapTo(0f)
                        } else {
                            finish()
                        }
                    }
                }
            }
            var pointer = down
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointer.id } ?: break
                if (!change.pressed) break
                pointer = change
                if (!tapMode && (ritual == Ritual.PLUCK || ritual == Ritual.STITCH)) {
                    val d = change.position - start
                    dragX = d.x
                    dragY = d.y
                    change.positionChange()
                    val p = if (ritual == Ritual.PLUCK) (d.y / (size.height * 0.18f)) else (d.x / (size.width * 0.6f))
                    scope.launch { progress.snapTo(p.coerceIn(0f, 1f)) }
                }
            }
            // Released.
            if (!tapMode) {
                when (ritual) {
                    Ritual.PLUCK -> {
                        dragX = 0f; dragY = 0f
                        if (progress.value >= 0.95f) finish() else { early = progress.value > 0.05f; scope.launch { progress.animateTo(0f, tween(250)) } }
                    }
                    Ritual.STITCH -> {
                        if (progress.value >= 0.95f) finish() else { early = progress.value > 0.05f; scope.launch { progress.animateTo(0f, tween(250)) } }
                    }
                    Ritual.SHOCK -> {
                        // Shock fires on release once charged.
                        holdJob?.cancel()
                        if (progress.value >= 0.6f) finish() else { early = true; scope.launch { progress.animateTo(0f, tween(300)) } }
                    }
                    else -> {
                        if (!done) {
                            holdJob?.cancel()
                            // A finished breath snaps back to 0 while still held: that release is not "early".
                            early = progress.value > 0.02f
                            if (early) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { progress.animateTo(0f, tween(400)) }
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClose)
            Text(
                ritual.title + if (replay) " · replay" else "",
                color = Accent.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "?",
                color = Accent.textSecondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { introOpen = false; showCard = true }.padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
        Text(
            subtitle(home, ritual),
            color = Accent.textSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )

        Box(Modifier.weight(1f).fillMaxWidth().then(gesture), contentAlignment = Alignment.Center) {
            RitualCanvas(ritual, progress.value, done, breaths, dragX, dragY)
            // The first ritual ever opens with the Rituals intro, then the ritual's own story card.
            if (introOpen) {
                StoryCard(
                    title = "Comeback rituals",
                    text = "Everyone misses days. Coming back is the habit. After 2 or more quiet days, the check-in " +
                        "becomes a small ritual to welcome you back: a bigger gap, a slightly bigger moment. You can always just log today.",
                    onGotIt = {
                        introOpen = false
                        onSeen("intro")
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                )
            } else if (showCard) {
                StoryCard(
                    title = ritual.title,
                    text = ritual.card,
                    onGotIt = {
                        showCard = false
                        onSeen("card:${ritual.key}")
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                )
            }
        }

        Text(
            when {
                done -> ritual.doneCopy
                early && ritual == Ritual.STITCH -> "Carry the needle all the way across"
                early && ritual == Ritual.PLUCK -> "Pull a little further"
                early -> "Hold a little longer"
                else -> instruction(ritual, tapMode, breaths)
            },
            color = if (done) Accent.accent else Accent.text,
            fontSize = if (done) 22.sp else 15.sp,
            fontWeight = if (done) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        if (!done && !replay) {
            Text(
                "Just log today",
                color = Accent.textSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onComplete(ritual)
                        onClose()
                    }
                    .padding(12.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun holdMillis(r: Ritual): Int = when (r) {
    Ritual.LISTEN -> 1800
    Ritual.SHOCK -> 1200
    Ritual.DROP -> 1400
    Ritual.BREATHE -> 2200
    Ritual.LANTERN -> 1600
    Ritual.EMBER -> 2600
    else -> 1500
}

private fun subtitle(home: HomeState, r: Ritual): String {
    val gap = home.report.gap
    return when {
        r == Ritual.EMBER -> "$gap quiet days. Your ${home.report.totalBeats} beats are kept."
        gap > 0 -> "$gap quiet ${if (gap == 1) "day" else "days"}"
        else -> ""
    }
}

private fun instruction(r: Ritual, tap: Boolean, breaths: Int): String {
    if (tap) return "Tap to ${r.title.lowercase()}"
    return when (r) {
        Ritual.PLUCK -> "Pull the string down and let go"
        Ritual.LISTEN -> "Press and hold to listen for the pulse"
        Ritual.SHOCK -> "Hold to charge, let go to shock"
        Ritual.DROP -> "Hold to let one drop fall"
        Ritual.STITCH -> "Draw the needle across the gap"
        Ritual.BREATHE -> "Hold to breathe in, let go to breathe out (${breaths + 1} of 3)"
        Ritual.LANTERN -> "Hold to light the lantern"
        Ritual.PACEMAKER -> "Tap along with the beat"
        Ritual.EMBER -> "Hold to breathe on the ember"
    }
}

@Composable
private fun RitualCanvas(r: Ritual, p: Float, done: Boolean, breaths: Int, dragX: Float, dragY: Float) {
    val t = rememberInfiniteTransition(label = "ritual")
    val beat by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
        label = "beat",
    )
    val accent = Accent.accent
    val dim = Accent.dim2
    val line = Accent.line
    val gold = Accent.gold
    val text = Accent.text
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r0 = min(size.width, size.height) * 0.32f
        val pulse = if (done) lubDub(beat) else 0f
        when (r) {
            Ritual.PLUCK -> {
                val y = c.y + (if (done) sin(beat * 2 * PI.toFloat() * 4f) * 18f * (1f - beat) else dragY.coerceIn(0f, size.height * 0.2f))
                val path = Path().apply {
                    moveTo(size.width * 0.1f, c.y)
                    quadraticTo(c.x + dragX * 0.3f, y, size.width * 0.9f, c.y)
                }
                drawPath(path, if (done || p > 0.9f) accent else dim, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(accent, 5.dp.toPx(), Offset(size.width * 0.1f, c.y))
                drawCircle(accent, 5.dp.toPx(), Offset(size.width * 0.9f, c.y))
            }
            Ritual.LISTEN -> {
                for (i in 0..2) {
                    val k = ((beat + i / 3f) % 1f)
                    drawCircle(accent.copy(alpha = (1f - k) * p * 0.6f), r0 * (0.3f + k), c, style = Stroke(1.5.dp.toPx()))
                }
                drawHeartShape(c, r0 * (0.32f + 0.05f * pulse), if (p > 0.98f || done) accent else dim.copy(alpha = 0.3f + 0.7f * p))
            }
            Ritual.SHOCK -> {
                val gapW = r0 * 0.9f * (1f - p * 0.6f)
                drawRoundRect(dim, Offset(c.x - gapW - 40.dp.toPx(), c.y - 50.dp.toPx()), Size(40.dp.toPx(), 100.dp.toPx()))
                drawRoundRect(dim, Offset(c.x + gapW, c.y - 50.dp.toPx()), Size(40.dp.toPx(), 100.dp.toPx()))
                if (p > 0.6f || done) {
                    val path = Path().apply {
                        moveTo(c.x - gapW, c.y)
                        lineTo(c.x - gapW * 0.4f, c.y - 20f)
                        lineTo(c.x, c.y + 18f)
                        lineTo(c.x + gapW * 0.4f, c.y - 16f)
                        lineTo(c.x + gapW, c.y)
                    }
                    drawPath(path, accent.copy(alpha = if (done) 1f - beat * 0.5f else p), style = Stroke(2.dp.toPx()))
                }
                drawHeartShape(Offset(c.x, c.y + r0 * 1.1f), r0 * 0.18f * (1f + 0.08f * pulse), if (done) accent else line)
            }
            Ritual.DROP -> {
                val level = 0.2f + 0.6f * p
                drawCircle(line, r0, c, style = Stroke(2.dp.toPx()))
                drawRect(
                    accent.copy(alpha = 0.35f),
                    topLeft = Offset(c.x - r0 * 0.7f, c.y + r0 * (1f - 2f * level) * 0.7f),
                    size = Size(r0 * 1.4f, r0 * 1.4f * level),
                )
                val dropY = c.y - r0 * 1.4f + (r0 * 1.6f) * p
                if (!done) drawCircle(accent, 7.dp.toPx(), Offset(c.x, dropY))
                if (done) drawCircle(accent.copy(alpha = 1f - beat), r0 * (0.2f + beat), c, style = Stroke(2.dp.toPx()))
            }
            Ritual.STITCH -> {
                val left = size.width * 0.15f
                val right = size.width * 0.85f
                drawLine(accent, Offset(left - 40f, c.y), Offset(left, c.y), 3.dp.toPx(), StrokeCap.Round)
                drawLine(accent, Offset(right, c.y), Offset(right + 40f, c.y), 3.dp.toPx(), StrokeCap.Round)
                drawLine(line, Offset(left, c.y), Offset(right, c.y), 1.dp.toPx(), StrokeCap.Round)
                val reach = left + (right - left) * p
                val n = 7
                for (i in 0 until n) {
                    val x = left + (right - left) * (i + 0.5f) / n
                    if (x <= reach) {
                        drawLine(gold, Offset(x - 8f, c.y - 10f), Offset(x + 8f, c.y + 10f), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                drawLine(if (done) accent else dim, Offset(left, c.y), Offset(reach, c.y), 2.dp.toPx(), StrokeCap.Round)
                if (!done) drawCircle(text, 4.dp.toPx(), Offset(reach, c.y))
            }
            Ritual.BREATHE -> {
                val radius = r0 * (0.45f + 0.45f * p) * (1f + 0.04f * pulse)
                drawCircle(accent.copy(alpha = 0.15f + 0.2f * p), radius, c)
                drawCircle(accent, radius, c, style = Stroke(2.dp.toPx()))
                for (i in 0 until 3) {
                    drawCircle(if (i < breaths || done) accent else line, 4.dp.toPx(), Offset(c.x + (i - 1) * 18.dp.toPx(), c.y + r0 * 1.25f))
                }
            }
            Ritual.LANTERN -> {
                for (i in 0 until 5) {
                    val x = size.width * (0.18f + i * 0.16f)
                    val y = c.y + r0 * 0.9f - i * r0 * 0.12f
                    drawCircle(accent.copy(alpha = 0.5f), 5.dp.toPx(), Offset(x, y))
                }
                val glow = if (done) 1f else p
                drawCircle(accent.copy(alpha = 0.25f * glow), r0 * 0.6f * (1f + 0.05f * pulse), c)
                drawRoundRect(if (glow > 0.98f) accent else dim, Offset(c.x - 22.dp.toPx(), c.y - 32.dp.toPx()), Size(44.dp.toPx(), 64.dp.toPx()), style = Stroke(2.dp.toPx()))
                drawCircle(accent.copy(alpha = glow), 8.dp.toPx() * (0.4f + glow), c)
            }
            Ritual.PACEMAKER -> {
                drawHeartShape(c, r0 * 0.4f * (1f + 0.08f * lubDub(beat)), accent)
            }
            Ritual.EMBER -> {
                val heat = if (done) 1f else p
                drawCircle(gold.copy(alpha = 0.2f + 0.4f * heat), r0 * (0.2f + 0.5f * heat), c)
                drawCircle(accent.copy(alpha = 0.4f + 0.6f * heat), 10.dp.toPx() * (1f + heat), c)
                if (done) drawHeartShape(c, r0 * 0.4f * (1f + 0.08f * pulse), accent)
                for (i in 0 until 6) {
                    val a = (i / 6f + beat * 0.1f) * 2 * PI.toFloat()
                    val d = r0 * (0.5f + 0.4f * heat)
                    drawCircle(gold.copy(alpha = 0.3f * heat), 2.dp.toPx(), Offset(c.x + cos(a) * d, c.y + sin(a) * d - heat * 20f))
                }
            }
        }
    }
}

/** lub-dub: two quick swells per second. */
private fun lubDub(t: Float): Float {
    fun bump(x: Float, at: Float, w: Float) = (1f - abs(x - at) / w).coerceAtLeast(0f)
    return bump(t, 0.1f, 0.08f) + 0.6f * bump(t, 0.28f, 0.07f)
}

private fun DrawScope.drawHeartShape(c: Offset, r: Float, color: androidx.compose.ui.graphics.Color) {
    val path = Path().apply {
        moveTo(c.x, c.y + r * 0.9f)
        cubicTo(c.x - r * 1.4f, c.y - r * 0.1f, c.x - r * 0.7f, c.y - r * 1.2f, c.x, c.y - r * 0.45f)
        cubicTo(c.x + r * 0.7f, c.y - r * 1.2f, c.x + r * 1.4f, c.y - r * 0.1f, c.x, c.y + r * 0.9f)
        close()
    }
    drawPath(path, color)
}
