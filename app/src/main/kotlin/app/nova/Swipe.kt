package app.nova

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableStateOf(1f) }
    var swiping by remember { mutableStateOf(false) }
    // Swiping towards the left shows the next tab in left-to-right layouts, the previous one in right-to-left.
    fun neighbour(delta: Float): Int = if (delta < 0f) (if (rtl) index - 1 else index + 1) else (if (rtl) index + 1 else index - 1)

    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .then(
                if (enabled && index >= 0) {
                    Modifier.pointerInput(index, rtl, animate) {
                        detectHorizontalDragGestures(
                            onDragStart = { scope.launch { offset.stop() } },
                            onDragCancel = { scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.8f)) } },
                            onDragEnd = {
                                val dragged = offset.value
                                val target = neighbour(dragged)
                                val far = abs(dragged) > width * 0.22f && target in 0 until count
                                scope.launch {
                                    if (far && animate) {
                                        val sign = if (dragged < 0f) -1f else 1f
                                        offset.animateTo(sign * width * 0.3f, tween(100))
                                        swiping = true
                                        onSelect(target)
                                        offset.snapTo(-sign * width * 0.25f)
                                        offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium))
                                        swiping = false
                                    } else if (far) {
                                        onSelect(target)
                                        offset.snapTo(0f)
                                    } else {
                                        offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                            },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                val hasTarget = neighbour(amount) in 0 until count
                                val move = if (hasTarget) amount else amount * 0.25f
                                scope.launch { offset.snapTo(offset.value + move) }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                val progress = (abs(offset.value) / width).coerceIn(0f, 1f)
                translationX = offset.value
                alpha = 1f - progress * 0.45f
                val scale = 1f - progress * 0.04f
                scaleX = scale
                scaleY = scale
            },
    ) {
        content(swiping)
    }
}
