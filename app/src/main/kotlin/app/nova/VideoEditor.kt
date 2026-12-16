package app.nova

import android.graphics.Color as AndroidColor
import android.media.MediaScannerConnection
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import app.nova.core.common.FileOps
import com.google.common.collect.ImmutableList
import java.io.File
import kotlinx.coroutines.delay

private data class VideoEdit(
    val startMs: Long,
    val endMs: Long,
    val rotation: Int,
    /** Output width divided by height; 0 keeps the source shape. */
    val ratio: Float,
    val filter: Int,
    val brightness: Float,
    val contrast: Float,
    val text: String,
    val textSize: Int,
    val mute: Boolean,
    val music: Uri?,
    val second: MediaEntry?,
    /** 0 none, 1 through black, 2 through white. */
    val fade: Int,
)

private const val FADE_US = 600_000L

/** Fades a clip in from and out to black. Times count from the first frame this clip shows. */
private class Fade(private val lengthUs: Long, private val white: Boolean) : RgbMatrix {
    private var first = Long.MIN_VALUE

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        if (first == Long.MIN_VALUE) first = presentationTimeUs
        val at = presentationTimeUs - first
        val length = minOf(FADE_US, lengthUs / 2).coerceAtLeast(1)
        val level = (minOf(at, lengthUs - at).toFloat() / length).coerceIn(0f, 1f)
        // Column-major 4x4; the fourth column adds the white that shows through while fading.
        val lift = if (white) 1f - level else 0f
        return floatArrayOf(level, 0f, 0f, 0f, 0f, level, 0f, 0f, 0f, 0f, level, 0f, lift, lift, lift, 1f)
    }
}

private fun videoEffects(edit: VideoEdit, width: Int, height: Int): List<Effect> = buildList {
    if (edit.rotation != 0) {
        // The transformation counts counter-clockwise; the screen offers clockwise turns.
        add(ScaleAndRotateTransformation.Builder().setRotationDegrees(360f - edit.rotation).build())
    }
    if (edit.ratio > 0f) {
        add(Presentation.createForAspectRatio(edit.ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
    } else if (edit.second != null && width > 0 && height > 0) {
        // Joined clips need one common frame size.
        add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT))
    }
    if (edit.filter == 1) add(RgbFilter.createGrayscaleFilter())
    if (edit.filter == 2) add(RgbFilter.createInvertedFilter())
    if (edit.brightness != 0f) add(Brightness(edit.brightness))
    if (edit.contrast != 0f) add(Contrast(edit.contrast))
    if (edit.text.isNotBlank()) {
        val styled = SpannableString(edit.text)
        styled.setSpan(AbsoluteSizeSpan(edit.textSize), 0, styled.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        styled.setSpan(ForegroundColorSpan(AndroidColor.WHITE), 0, styled.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        add(OverlayEffect(ImmutableList.of<TextureOverlay>(TextOverlay.createStaticTextOverlay(styled))))
    }
}

private fun composition(source: MediaEntry, edit: VideoEdit): Composition {
    val shared = videoEffects(edit, source.width, source.height)
    fun item(file: File, clip: MediaItem.ClippingConfiguration?, lengthMs: Long) = EditedMediaItem.Builder(
        MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .apply { if (clip != null) setClippingConfiguration(clip) }
            .build(),
    ).setRemoveAudio(edit.mute || edit.music != null)
        .setEffects(Effects(emptyList(), if (edit.fade != 0 && lengthMs > 0) shared + Fade(lengthMs * 1000, edit.fade == 2) else shared))
        .build()

    val clip = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(edit.startMs)
        .setEndPositionMs(edit.endMs)
        .build()
    val items = listOfNotNull(
        item(source.file, clip, edit.endMs - edit.startMs),
        edit.second?.let { item(it.file, null, it.durationMillis) },
    )
    val video = EditedMediaItemSequence.Builder(items).build()
    val music = edit.music ?: return Composition.Builder(video).build()
    val track = EditedMediaItem.Builder(MediaItem.fromUri(music)).setRemoveVideo(true).build()
    // The music repeats until the picture ends.
    val audio = EditedMediaItemSequence.Builder(listOf(track)).setIsLooping(true).build()
    return Composition.Builder(video, audio).build()
}

@Composable
fun VideoEditorDialog(
    source: MediaEntry,
    others: List<MediaEntry>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val duration = source.durationMillis.coerceAtLeast(1)
    var start by remember { mutableStateOf(0f) }
    var end by remember { mutableStateOf(1f) }
    var rotation by remember { mutableStateOf(0) }
    var ratio by remember { mutableStateOf(0f) }
    var filter by remember { mutableStateOf(0) }
    var brightness by remember { mutableStateOf(0f) }
    var contrast by remember { mutableStateOf(0f) }
    var text by remember { mutableStateOf("") }
    var mute by remember { mutableStateOf(false) }
    var fade by remember { mutableStateOf(0) }
    var music by remember { mutableStateOf<Uri?>(null) }
    var second by remember { mutableStateOf<MediaEntry?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var transformer by remember { mutableStateOf<Transformer?>(null) }
    var output by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { music = it }
    val running = transformer != null
    val from = (start * duration).toLong()
    val to = (end * duration).toLong()

    fun stop() {
        transformer?.cancel()
        transformer = null
        output?.delete()
        output = null
    }
    // Closing the dialog must not leave an export running or a half-written file behind.
    DisposableEffect(Unit) { onDispose { stop() } }

    LaunchedEffect(transformer) {
        val active = transformer ?: return@LaunchedEffect
        val holder = ProgressHolder()
        while (true) {
            if (active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress = holder.progress / 100f
            delay(400)
        }
    }

    fun export() {
        val folder = source.file.parentFile ?: return
        if (folder.usableSpace < source.sizeBytes * 2) {
            error = context.getString(R.string.no_space)
            return
        }
        val target = FileOps.uniqueTarget(folder, "${source.file.nameWithoutExtension}-edited.mp4")
        val edit = VideoEdit(
            from, to, rotation, ratio, filter, brightness, contrast, text,
            (source.height / 14).coerceIn(32, 160), mute, music, second, fade,
        )
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                transformer = null
                output = null
                MediaScannerConnection.scanFile(context, arrayOf(target.path), null) { _, _ -> }
                toast(context, R.string.saved_copy)
                onSaved()
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                transformer = null
                output = null
                target.delete()
                error = context.getString(R.string.op_failed) + " (" + exportException.errorCodeName + ")"
            }
        }
        error = null
        progress = 0f
        runCatching {
            val built = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            output = target
            built.start(composition(source, edit), target.path)
            transformer = built
        }.onFailure {
            target.delete()
            output = null
            error = context.getString(R.string.op_failed)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(stringResource(R.string.edit_video)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Timeline(source.file, duration, start, end)
                Text(stringResource(R.string.trim_start, durationText(from)))
                Slider(start, { start = it.coerceAtMost(end) }, enabled = !running)
                Text(stringResource(R.string.trim_end, durationText(to)))
                Slider(end, { end = it.coerceAtLeast(start) }, enabled = !running)

                Choices(listOf("0°", "90°", "180°", "270°"), rotation / 90) { rotation = it * 90 }
                val ratios = listOf(0f, 1f, 16f / 9f, 9f / 16f)
                Choices(
                    listOf(stringResource(R.string.filter_none), "1:1", "16:9", "9:16"),
                    ratios.indexOf(ratio),
                ) { ratio = ratios[it] }
                Choices(
                    listOf(R.string.filter_none, R.string.filter_mono, R.string.filter_invert).map { stringResource(it) },
                    filter,
                ) { filter = it }
                Text(stringResource(R.string.brightness))
                Slider(brightness, { brightness = it }, valueRange = -0.5f..0.5f, enabled = !running)
                Text(stringResource(R.string.contrast))
                Slider(contrast, { contrast = it }, valueRange = -0.5f..0.5f, enabled = !running)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.video_text)) },
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mute), Modifier.weight(1f))
                    Switch(checked = mute, onCheckedChange = { mute = it }, enabled = !running)
                }
                Text(stringResource(R.string.fade))
                Choices(
                    listOf(R.string.filter_none, R.string.fade_black, R.string.fade_white).map { stringResource(it) },
                    fade,
                ) { fade = it }
                TextButton(onClick = { if (music == null) {
                        pickMusic.launch("audio/*")
                    } else {
                        music = null
                    } }, enabled = !running) {
                    Text(stringResource(if (music == null) R.string.add_music else R.string.remove_music))
                }
                Box {
                    TextButton(onClick = { if (second == null) choosing = true else second = null }, enabled = !running) {
                        Text(second?.let { stringResource(R.string.remove_clip, it.title) } ?: stringResource(R.string.add_clip))
                    }
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        others.filter { it.file != source.file }.take(30).forEach { video ->
                            DropdownMenuItem(
                                text = { Text(video.title, maxLines = 1) },
                                onClick = {
                                    second = video
                                    choosing = false
                                },
                            )
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (running) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !running && to - from >= 1000, onClick = ::export) {
                Text(stringResource(R.string.save_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = { if (running) stop() else onDismiss() }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun Choices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            FilterChip(selected = index == selected, onClick = { onSelect(index) }, label = { Text(label) })
        }
    }
}
