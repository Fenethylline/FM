package app.nova

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val FRAMES = 8

/** Frames from across the video; the parts outside [start]..[end] are dimmed. */
@Composable
fun Timeline(file: File, durationMillis: Long, start: Float, end: Float) {
    val frames by produceState(emptyList<Bitmap>(), file) {
        val found = mutableListOf<Bitmap>()
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                for (i in 0 until FRAMES) {
                    currentCoroutineContext().ensureActive()
                    val micros = durationMillis * 1000 * (2 * i + 1) / (2 * FRAMES)
                    retriever.getScaledFrameAtTime(micros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                        ?.let { found += it }
                }
            } catch (e: RuntimeException) {
                // An unreadable video simply has no preview strip; the sliders still work.
            } finally {
                runCatching { retriever.release() }
            }
        }
        value = found
    }
    // Time runs the same way as the sliders in both languages.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxWidth().height(48.dp)) {
        Row(Modifier.fillMaxSize()) {
            frames.forEach {
                Image(
                    it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val shade = Color.Black.copy(alpha = 0.65f)
            val before = size.width * start
            val after = size.width * (1f - end)
            val left = if (rtl) after else before
            val right = if (rtl) before else after
            drawRect(shade, size = size.copy(width = left))
            drawRect(shade, topLeft = androidx.compose.ui.geometry.Offset(size.width - right, 0f), size = size.copy(width = right))
        }
    }
}
