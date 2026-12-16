package app.nova

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.FileOps
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cuts without re-encoding, so quality is unchanged and the start snaps to the nearest earlier key frame.
 * Writes a new MP4 next to the source; the source is never modified.
 */
private suspend fun trim(source: File, startMs: Long, endMs: Long, onProgress: (Float) -> Unit): File =
    withContext(Dispatchers.IO) {
        val folder = source.parentFile ?: throw IOException("No folder")
        if (folder.usableSpace < source.length()) throw IOException("Not enough space")
        val target = FileOps.uniqueTarget(folder, "${source.nameWithoutExtension}-trim.mp4")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var finished = false
        try {
            extractor.setDataSource(source.path)
            val output = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = output
            val tracks = mutableMapOf<Int, Int>()
            var capacity = 4 * 1024 * 1024
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(index)
                    tracks[index] = output.addTrack(format)
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        capacity = maxOf(capacity, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                }
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(source.path)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull()?.let { output.setOrientationHint(it) }
            } finally {
                retriever.release()
            }
            output.start()
            extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val base = extractor.sampleTime.coerceAtLeast(0)
            val buffer = ByteBuffer.allocate(capacity)
            val info = MediaCodec.BufferInfo()
            var written = 0
            while (true) {
                ensureActive()
                val time = extractor.sampleTime
                if (time < 0 || time > endMs * 1000) break
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val track = tracks[extractor.sampleTrackIndex]
                if (track != null && time >= base) {
                    val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    info.set(0, size, time - base, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    output.writeSampleData(track, buffer, info)
                    written++
                    if (written % 60 == 0) {
                        onProgress(((time - base) / 1000f / (endMs - startMs).coerceAtLeast(1)).coerceIn(0f, 1f))
                    }
                }
                if (!extractor.advance()) break
            }
            if (written == 0) throw IOException("Nothing to write")
            output.stop()
            finished = true
            target
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
            if (!finished) target.delete()
        }
    }

@Composable
fun TrimDialog(file: File, durationMillis: Long, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var start by remember { mutableStateOf(0f) }
    var end by remember { mutableStateOf(1f) }
    var progress by remember { mutableStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    val from = (start * durationMillis).toLong()
    val to = (end * durationMillis).toLong()

    AlertDialog(
        onDismissRequest = { if (job == null) onDismiss() },
        title = { Text(stringResource(R.string.trim)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Timeline(file, durationMillis, start, end)
                Text(stringResource(R.string.trim_start, durationText(from)))
                Slider(start, { start = it.coerceAtMost(end) }, enabled = job == null)
                Text(stringResource(R.string.trim_end, durationText(to)))
                Slider(end, { end = it.coerceAtLeast(start) }, enabled = job == null)
                Text(stringResource(R.string.trim_note), style = MaterialTheme.typography.bodySmall)
                if (job != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = job == null && to - from >= 1000,
                onClick = {
                    job = scope.launch {
                        try {
                            val result = trim(file, from, to) { progress = it }
                            MediaScannerConnection.scanFile(context, arrayOf(result.path), null) { _, _ -> }
                            toast(context, R.string.saved_copy)
                            delay(800)
                            onSaved()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(context, R.string.op_failed)
                        } finally {
                            job = null
                        }
                    }
                },
            ) { Text(stringResource(R.string.save_copy)) }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = job == null && from >= 1000 && durationMillis - from >= 1000,
                    onClick = {
                        job = scope.launch {
                            val made = mutableListOf<File>()
                            try {
                                made += trim(file, 0, from) { progress = it / 2 }
                                made += trim(file, from, durationMillis) { progress = 0.5f + it / 2 }
                                MediaScannerConnection.scanFile(context, made.map { it.path }.toTypedArray(), null) { _, _ -> }
                                toast(context, R.string.saved_copy)
                                delay(800)
                                onSaved()
                            } catch (e: CancellationException) {
                                // Half a split is not useful: remove the finished part too.
                                made.forEach { it.delete() }
                                throw e
                            } catch (e: Exception) {
                                made.forEach { it.delete() }
                                toast(context, R.string.op_failed)
                            } finally {
                                job = null
                            }
                        }
                    },
                ) { Text(stringResource(R.string.split_here)) }
                TextButton(onClick = { job?.cancel() ?: onDismiss() }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
