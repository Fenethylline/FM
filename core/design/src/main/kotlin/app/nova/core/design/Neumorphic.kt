package app.nova.core.design

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** A raised surface. The light source stays top-left in both RTL and LTR. */
@Composable
fun NeuCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    corner: Dp = LocalNovaTokens.current.corner,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalNovaTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // A pressed card sinks: its shadows pull in towards the surface.
    val lift by animateFloatAsState(if (pressed) 0.2f else 1f, label = "lift")
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val hapticsOn = LocalNovaHaptics.current
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.97f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "press",
    )
    val press = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null) {
                if (hapticsOn) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }
    }
    Box(
        modifier = modifier
            .then(press)
            .drawWithCache {
                val offset = tokens.depth.toPx() * lift
                val radius = corner.toPx()
                fun paint(color: Color) = Paint().also {
                    it.asFrameworkPaint().apply {
                        isAntiAlias = true
                        this.color = color.toArgb()
                        if (offset > 0f) maskFilter = BlurMaskFilter(offset * 2, BlurMaskFilter.Blur.NORMAL)
                    }
                }
                val lightPaint = paint(tokens.lightShadow)
                val darkPaint = paint(tokens.darkShadow)
                // A slight top-to-bottom shade gives the surface its volume. Matte, never translucent.
                val face = Brush.verticalGradient(
                    listOf(lerp(tokens.background, Color.White, 0.045f), lerp(tokens.background, Color.Black, 0.03f)),
                )
                val dark = tokens.background.luminance() < 0.5f
                val ink = tokens.onBackground
                onDrawBehind {
                    val round = CornerRadius(radius, radius)
                    val hi = tokens.highlight
                    val acc = tokens.accent
                    val sec = if (tokens.secondary == Color.Unspecified) acc else tokens.secondary
                    fun raised(reach: Float) = drawIntoCanvas { canvas ->
                        val w = size.width
                        val h = size.height
                        canvas.drawRoundRect(-reach, -reach, w - reach, h - reach, radius, radius, lightPaint)
                        canvas.drawRoundRect(reach, reach, w + reach, h + reach, radius, radius, darkPaint)
                    }
                    fun drop(dy: Float, alpha: Float) = drawRoundRect(
                        Color.Black.copy(alpha = alpha),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, dy),
                        size = size,
                        cornerRadius = round,
                    )
                    fun rim(top: Float, width: Float = 1.2.dp.toPx()) = drawRoundRect(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = (top * hi).coerceIn(0f, 1f)), Color.Transparent)),
                        cornerRadius = round,
                        style = Stroke(width),
                    )
                    fun glass(fillA: Float, edgeA: Float) {
                        drawRoundRect(
                            Brush.linearGradient(listOf(Color.White.copy(alpha = fillA), Color.White.copy(alpha = fillA * 0.35f))),
                            cornerRadius = round,
                        )
                        drawRoundRect(
                            Brush.linearGradient(listOf(Color.White.copy(alpha = (edgeA * hi).coerceIn(0f, 1f)), Color.White.copy(alpha = 0.08f))),
                            cornerRadius = round,
                            style = Stroke(1.2.dp.toPx()),
                        )
                    }
                    when (tokens.style) {
                        1 -> glass(if (dark) 0.16f else 0.7f, if (dark) 0.5f else 0.9f)
                        2 -> {
                            drawRoundRect(lerp(tokens.background, ink, 0.06f), cornerRadius = round)
                            drawRoundRect(lerp(tokens.background, ink, 0.2f), cornerRadius = round, style = Stroke(1.dp.toPx()))
                        }
                        3 -> {
                            raised(offset * 1.5f)
                            drawRoundRect(face, cornerRadius = round)
                            rim(if (dark) 0.22f else 0.8f, 2.dp.toPx())
                        }
                        4 -> {
                            // Skeuomorphic: a leathery bevelled panel with a hard top light and a dark bottom edge.
                            drop(offset * 0.8f, 0.35f * lift)
                            drawRoundRect(
                                Brush.verticalGradient(listOf(lerp(tokens.background, Color.White, 0.14f), lerp(tokens.background, Color.Black, 0.12f))),
                                cornerRadius = round,
                            )
                            rim(if (dark) 0.25f else 0.9f)
                            drawRoundRect(Color.Black.copy(alpha = 0.28f), cornerRadius = round, style = Stroke(0.8.dp.toPx()))
                        }
                        5 -> {
                            // Liquid glass: glass with a coloured sheen sweeping from one corner.
                            glass(if (dark) 0.12f else 0.55f, if (dark) 0.6f else 0.95f)
                            drawRoundRect(
                                Brush.radialGradient(listOf(acc.copy(alpha = 0.22f), Color.Transparent), radius = size.maxDimension * 0.8f),
                                cornerRadius = round,
                            )
                        }
                        6 -> {
                            // Aurora: a two-colour wash with a glowing edge.
                            drawRoundRect(
                                Brush.linearGradient(listOf(acc.copy(alpha = 0.26f), sec.copy(alpha = 0.18f), Color.Transparent)),
                                cornerRadius = round,
                            )
                            drawRoundRect(
                                Brush.linearGradient(listOf(acc.copy(alpha = 0.8f), sec.copy(alpha = 0.5f))),
                                cornerRadius = round,
                                style = Stroke(1.2.dp.toPx()),
                            )
                        }
                        7 -> {
                            // Cyberpunk: near-black panel with a neon outline and a faint glow.
                            drawRoundRect(lerp(tokens.background, Color.Black, 0.35f), cornerRadius = round)
                            drawRoundRect(acc.copy(alpha = 0.18f), cornerRadius = round, style = Stroke(5.dp.toPx()))
                            drawRoundRect(acc, cornerRadius = round, style = Stroke(1.3.dp.toPx()))
                        }
                        8 -> {
                            // Fluent: acrylic fill with a thin border and a short, soft drop shadow.
                            drop(offset * 0.5f, 0.18f)
                            drawRoundRect(lerp(tokens.background, if (dark) Color.White else Color.Black, 0.07f).copy(alpha = 0.92f), cornerRadius = round)
                            drawRoundRect(lerp(tokens.background, ink, 0.18f), cornerRadius = round, style = Stroke(0.8.dp.toPx()))
                        }
                        9 -> {
                            // Material 3: a tonal container tinted by the accent, no shadow.
                            drawRoundRect(lerp(tokens.background, acc, if (dark) 0.14f else 0.1f), cornerRadius = round)
                        }
                        10 -> {
                            drawRoundRect(tokens.background, cornerRadius = round)
                            drawRoundRect(lerp(tokens.background, ink, 0.45f), cornerRadius = round, style = Stroke(1.dp.toPx()))
                        }
                        11 -> {
                            // 3D premium: deep layered shadow, gradient face and a coloured underglow.
                            drop(offset * 1.4f, 0.4f * lift)
                            raised(offset * 0.8f)
                            drawRoundRect(
                                Brush.linearGradient(listOf(lerp(tokens.background, Color.White, 0.10f), lerp(tokens.background, acc, 0.10f), lerp(tokens.background, Color.Black, 0.1f))),
                                cornerRadius = round,
                            )
                            rim(if (dark) 0.3f else 0.9f, 1.6.dp.toPx())
                        }
                        12 -> {
                            // Soft UI: very gentle, low-contrast raised surface.
                            raised(offset * 0.7f)
                            drawRoundRect(tokens.background, cornerRadius = round)
                        }
                        13 -> {
                            // Hybrid: neumorphic shadows under a glass pane.
                            raised(offset)
                            glass(if (dark) 0.10f else 0.45f, if (dark) 0.45f else 0.85f)
                        }
                        else -> {
                            raised(offset)
                            drawRoundRect(face, cornerRadius = round)
                        }
                    }
                }
            }
            .padding(padding),
        content = content,
    )
}
