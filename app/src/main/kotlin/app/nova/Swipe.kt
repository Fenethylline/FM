package app.nova

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Swipe between the main tabs. The page follows the finger (translation, a little fade and scale),
 * then settles into the neighbouring tab or springs back. Only transforms are animated, so no layout
 * work happens during the gesture. At the first and last tab the page resists and bounces back.
 * Children that scroll or drag consume the gesture first, so lists and sliders are never hijacked.
 * In right-to-left languages the direction is mirrored, as the tab bar is.
 */
@Composable
fun SwipePager(
    index: Int,
    count: Int,
    enabled: Boolean,
    animate: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (swiping: Boolean) -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    // The finger writes this directly (no coroutine per touch event), and only the draw layer reads it,
    // so dragging causes no recomposition and no layout work.
    var dragX by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var swiping by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // Swiping towards the left shows the next tab in left-to-right layouts, the previous one in right-to-left.
    fun neighbour(delta: Float): Int = if (delta < 0f) (if (rtl) index - 1 else index + 1) else (if (rtl) index + 1 else index - 1)

    suspend fun settle(to: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>) {
        Animatable(dragX).animateTo(to, spec) { dragX = value }
    }

    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .then(
                if (enabled && index >= 0) {
                    Modifier.pointerInput(index, rtl, animate) {
                        detectHorizontalDragGestures(
                            onDragCancel = { scope.launch { settle(0f, spring(dampingRatio = 0.8f)) } },
                            onDragEnd = {
                                val dragged = dragX
                                val target = neighbour(dragged)
                                val far = abs(dragged) > width * 0.18f && target in 0 until count
                                scope.launch {
                                    if (far && animate) {
                                        busy = true
                                        val sign = if (dragged < 0f) -1f else 1f
                                        // 1. The current page slides the rest of the way out.
                                        settle(sign * width, tween(140, easing = LinearOutSlowInEasing))
                                        // 2. The new page is composed while it is still off screen, so nothing flashes.
                                        swiping = true
                                        onSelect(target)
                                        withFrameNanos { }
                                        // 3. It slides in from the other side.
                                        dragX = -sign * width
                                        settle(0f, tween(200, easing = LinearOutSlowInEasing))
                                        swiping = false
                                        busy = false
                                    } else if (far) {
                                        onSelect(target)
                                        dragX = 0f
                                    } else {
                                        settle(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                            },
                            onHorizontalDrag = { change, amount ->
                                if (!busy) {
                                    change.consume()
                                    val hasTarget = neighbour(amount) in 0 until count
                                    dragX += if (hasTarget) amount else amount * 0.25f
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .graphicsLayer { translationX = dragX },
    ) {
        content(swiping)
    }
}
