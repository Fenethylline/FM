package app.nova

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nova.core.design.LocalNovaHaptics
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.NeuCard
import kotlin.math.roundToInt

class DockItem(val label: Int, val icon: Int)

/**
 * The bottom navigation. A round "well" sits under the active tab: it looks pressed into the bar,
 * slides to the next tab with a springy overshoot (also while dragging a finger across the bar),
 * and takes on the look of the current UI style.
 */
@Composable
fun NovaDock(items: List<DockItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalNovaTokens.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val hapticsOn = LocalNovaHaptics.current
    val position by animateFloatAsState(
        selected.toFloat(),
        spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow),
        label = "dock",
    )
    val count = items.size
    fun choose(index: Int) {
        if (index != selected && index in 0 until count) {
            if (hapticsOn) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelect(index)
        }
    }
    NeuCard(modifier.fillMaxWidth(), padding = 0.dp, corner = 36.dp) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(78.dp).pointerInput(count, selected, rtl) {
                detectHorizontalDragGestures { change, _ ->
                    val slot = (change.position.x / (size.width / count.toFloat())).toInt().coerceIn(0, count - 1)
                    choose(if (rtl) count - 1 - slot else slot)
                }
            },
        ) {
            val itemWidth = maxWidth / count
            val wellSize = 54.dp
            val slotPosition = if (rtl) (count - 1 - position) else position
            Canvas(
                Modifier.size(wellSize).align(Alignment.TopStart).padding(top = 0.dp)
                    .offset {
                        IntOffset(
                            (slotPosition * itemWidth.toPx() + (itemWidth.toPx() - wellSize.toPx()) / 2f).roundToInt(),
                            7.dp.roundToPx(),
                        )
                    },
            ) { drawWell(tokens, size.minDimension) }
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val active = index == selected
                    val tint by animateColorAsState(
                        if (active) wellIconColor(tokens) else tokens.onBackground.copy(alpha = 0.72f),
                        label = "tint",
                    )
                    val label by animateColorAsState(
                        if (active) tokens.accent else tokens.onBackground.copy(alpha = 0.6f),
                        label = "label",
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { choose(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 7.dp).size(wellSize), contentAlignment = Alignment.Center) {
                            Glyph(item.icon, tint = tint, modifier = Modifier.size(if (active) 26.dp else 24.dp))
                        }
                        Text(
                            stringResource(item.label),
                            color = label,
                            fontSize = 10.sp,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun wellIconColor(tokens: app.nova.core.design.NovaTokens): Color = when (tokens.style) {
    9 -> tokens.onBackground
    else -> tokens.accent
}

/** Draws the pressed-in circle in the look of the current style. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWell(
    tokens: app.nova.core.design.NovaTokens,
    d: Float,
) {
    val r = d / 2f
    val centre = Offset(r, r)
    val dark = tokens.background.luminance() < 0.5f
    val accent = tokens.accent
    val second = if (tokens.secondary == Color.Unspecified) accent else tokens.secondary
    val hi = tokens.highlight
    val stroke = 1.5.dp.toPx()
    // A deep shade at the top edge and a thin light rim at the bottom make the circle look sunk in.
    fun inset(fill: Color, shade: Float) {
        drawCircle(fill, r, centre)
        drawCircle(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = shade), Color.Transparent), 0f, d * 0.7f),
            r, centre,
        )
        drawCircle(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = ((if (dark) 0.16f else 0.9f) * hi).coerceIn(0f, 1f))),
                d * 0.35f, d,
            ),
            r - stroke / 2f, centre, style = Stroke(stroke),
        )
    }
    when (tokens.style) {
        1, 5, 13 -> {
            drawCircle(Color.White.copy(alpha = if (dark) 0.12f else 0.5f), r, centre)
            drawCircle(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent), 0f, d * 0.6f),
                r, centre,
            )
            drawCircle(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f * hi.coerceAtMost(1f)), accent.copy(alpha = 0.4f))),
                r - stroke / 2f, centre, style = Stroke(stroke),
            )
        }
        6 -> {
            inset(lerp(tokens.background, Color.Black, 0.3f), 0.5f)
            drawCircle(Brush.sweepGradient(listOf(accent, second, accent), centre), r - stroke, centre, style = Stroke(2.dp.toPx()))
        }
        7 -> {
            drawCircle(lerp(tokens.background, Color.Black, 0.5f), r, centre)
            drawCircle(accent.copy(alpha = 0.25f), r, centre, style = Stroke(6.dp.toPx()))
            drawCircle(accent, r - 1.dp.toPx(), centre, style = Stroke(1.6.dp.toPx()))
        }
        2, 10 -> {
            drawCircle(lerp(tokens.background, tokens.onBackground, 0.08f), r, centre)
            drawCircle(accent, r - 1.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
        }
        9 -> drawCircle(lerp(tokens.background, accent, if (dark) 0.35f else 0.25f), r, centre)
        4 -> {
            inset(lerp(tokens.background, Color.Black, 0.25f), 0.65f)
            drawCircle(Color.Black.copy(alpha = 0.35f), r - 0.5.dp.toPx(), centre, style = Stroke(1.dp.toPx()))
        }
        11 -> {
            inset(lerp(tokens.background, Color.Black, 0.4f), 0.7f)
            // A soft underglow in the accent colour inside the well.
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.32f), Color.Transparent), Offset(r, d * 0.78f), d * 0.55f),
                r, centre,
            )
        }
        else -> inset(lerp(tokens.background, Color.Black, if (dark) 0.3f else 0.1f), if (dark) 0.55f else 0.3f)
    }
}
