package app.heartbeat.habit.ui.orbit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.heartbeat.habit.ui.theme.Accent

/**
 * The pill button at the bottom. Idle: accent with a lub-dub glow. After logging: surface with an
 * accent label and a dim outline; "Beat logged · undo" once the check-in has settled.
 *
 * @param timeline seconds into the check-in (read only while drawing).
 * @param clock seconds since the phase started (idle glow loop).
 * @param u pixels per reference unit.
 */
@Composable
internal fun CheckInButton(
    phase: CheckInPhase,
    timeline: () -> Float,
    clock: () -> Float,
    reduced: Boolean,
    u: Float,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idleLabel: String = "Log today’s beat",
) {
    val logged = phase != CheckInPhase.IDLE
    val background by animateColorAsState(
        targetValue = if (logged) Accent.surface else Accent.accent,
        animationSpec = tween(durationMillis = 350),
        label = "buttonBackground",
    )
    val content by animateColorAsState(
        targetValue = if (logged) Accent.accent else Accent.onAccent,
        animationSpec = tween(durationMillis = 350),
        label = "buttonContent",
    )
    val outline by animateColorAsState(
        targetValue = if (logged) Accent.dim else Accent.dim.copy(alpha = 0f),
        animationSpec = tween(durationMillis = 350),
        label = "buttonOutline",
    )
    val shape = RoundedCornerShape(percent = 50)
    val label = when (phase) {
        CheckInPhase.IDLE -> idleLabel
        CheckInPhase.RUNNING -> "Beat logged"
        CheckInPhase.SETTLED -> "Beat logged · undo"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                val s = if (phase == CheckInPhase.RUNNING) {
                    Timeline.press.at(Timeline.progress(timeline(), Timeline.PRESS_AT, Timeline.PRESS_DUR))
                } else {
                    1f
                }
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                if (phase == CheckInPhase.IDLE) {
                    val p = if (reduced) 0.5f else Timeline.loop(clock(), Timeline.LUB_LOOP)
                    drawLubGlow(
                        blur = Timeline.lubBlur.at(p) * u,
                        alpha = Timeline.lubAlpha.at(p),
                        dy = 6f * u,
                    )
                }
            }
            .clip(shape)
            .background(background, shape)
            .border(1.5.dp, outline, shape)
            .clickable(
                enabled = phase != CheckInPhase.RUNNING,
                onClickLabel = if (logged) "Undo today's beat" else "Log today's beat",
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = content,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** A soft accent shadow around the pill (CSS box-shadow 0 6px <blur>), as stacked low-alpha round rects. */
private fun DrawScope.drawLubGlow(blur: Float, alpha: Float, dy: Float) {
    val layers = 8
    val each = (alpha * 1.6f / layers).coerceIn(0f, 1f)
    for (i in layers downTo 1) {
        val spread = blur * 0.75f * i / layers
        drawRoundRect(
            color = Accent.accent,
            topLeft = Offset(-spread, -spread + dy),
            size = Size(size.width + 2f * spread, size.height + 2f * spread),
            cornerRadius = CornerRadius(size.height / 2f + spread, size.height / 2f + spread),
            alpha = each,
        )
    }
}

/**
 * The big count with its roll-up, kick, label and status line. Tapping the digits opens Stats.
 *
 * @param rollFrom the count before this check-in (rolls to rollFrom + 1 while RUNNING).
 */
@Composable
internal fun BeatCount(
    phase: CheckInPhase,
    timeline: () -> Float,
    total: Int,
    rollFrom: Int,
    countSize: TextUnit,
    boxWidth: Dp,
    boxHeight: Dp,
    status: String,
    statusColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusTint by animateColorAsState(
        targetValue = statusColor,
        animationSpec = tween(durationMillis = 500),
        label = "statusColor",
    )
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(boxWidth)
                .height(boxHeight)
                .graphicsLayer {
                    val k = if (phase == CheckInPhase.RUNNING) {
                        Timeline.kick.at(Timeline.progress(timeline(), Timeline.KICK_AT, Timeline.KICK_DUR))
                    } else {
                        1f
                    }
                    scaleX = k
                    scaleY = k
                    transformOrigin = TransformOrigin(0.5f, 0.6f)
                }
                .clipToBounds(),
        ) {
            // Only the digits are tappable (not the whole box), so the ring's inner tap band stays free.
            val tap = Modifier.clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Open stats",
                role = Role.Button,
                onClick = onClick,
            )
            if (phase == CheckInPhase.RUNNING) {
                CountLine(
                    value = rollFrom,
                    color = Accent.text,
                    size = countSize,
                    textModifier = tap,
                    modifier = Modifier.graphicsLayer {
                        val roll = Timeline.ROLL.transform(Timeline.progress(timeline(), Timeline.ROLL_AT, Timeline.ROLL_DUR))
                        translationY = -roll * boxHeight.toPx()
                    },
                )
                CountLine(
                    value = rollFrom + 1,
                    color = Accent.highlight2,
                    size = countSize,
                    textModifier = tap,
                    modifier = Modifier.graphicsLayer {
                        val roll = Timeline.ROLL.transform(Timeline.progress(timeline(), Timeline.ROLL_AT, Timeline.ROLL_DUR))
                        translationY = (1f - roll) * boxHeight.toPx()
                    },
                )
            } else {
                CountLine(
                    value = total,
                    color = if (phase == CheckInPhase.SETTLED) Accent.highlight2 else Accent.text,
                    size = countSize,
                    textModifier = tap,
                )
            }
        }
        Text(
            text = "beats",
            color = Accent.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = status,
            color = statusTint,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            maxLines = 2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun CountLine(
    value: Int,
    color: Color,
    size: TextUnit,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = value.toString(),
            color = color,
            fontSize = size,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.05).em,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .wrapContentHeight(unbounded = true)
                .wrapContentWidth(unbounded = true)
                .then(textModifier),
        )
    }
}
