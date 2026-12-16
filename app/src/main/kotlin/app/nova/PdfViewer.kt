package app.nova

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.design.LocalNovaTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The platform renderer allows one open page at a time, so every access is synchronised. */
private class Pdf(file: File) {
    private val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    private var closed = false
    val pages = renderer.pageCount

    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed) return null
        return renderer.openPage(index).use { page ->
            val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, 6000)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    @Synchronized
    fun close() {
        if (!closed) renderer.close()
        closed = true
    }
}

@Composable
fun PdfViewer(file: File, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    // Password-protected or damaged files fail here and are offered to another app.
    val pdf = remember(file) { runCatching { Pdf(file) }.getOrNull() }
    DisposableEffect(pdf) { onDispose { pdf?.close() } }
    var zoom by remember { mutableStateOf(1f) }
    val state = rememberLazyListState()

    Column(Modifier.fillMaxSize().background(LocalNovaTokens.current.background).safeDrawingPadding()) {
        ScreenHeader(file.name, onClose) {
            if (pdf != null) {
                Text("${state.firstVisibleItemIndex + 1}/${pdf.pages}")
                TextButton(onClick = { zoom = if (zoom >= 3f) 1f else zoom + 0.5f }) { Text("${zoom}x") }
            }
        }
        if (pdf == null) {
            Column(Modifier.padding(24.dp)) {
                Text(stringResource(R.string.open_failed))
                TextButton(onClick = { if (!openFile(context, file)) toast(context, R.string.open_failed) }) {
                    Text(stringResource(R.string.open_with))
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val pageWidth = maxWidth * zoom
                val pixels = constraints.maxWidth.coerceIn(1, 1600)
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    LazyColumn(Modifier.width(pageWidth).fillMaxHeight(), state = state) {
                        items(pdf.pages) { index ->
                            val wanted = (pixels * zoom).toInt().coerceAtMost(2400)
                            val bitmap by produceState<Bitmap?>(null, index, wanted) {
                                value = withContext(Dispatchers.IO) { runCatching { pdf.render(index, wanted) }.getOrNull() }
                            }
                            val current = bitmap
                            if (current == null) {
                                Box(Modifier.fillMaxWidth().aspectRatio(0.7f), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                Image(
                                    current.asImageBitmap(),
                                    contentDescription = "${index + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).background(Color.White),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
