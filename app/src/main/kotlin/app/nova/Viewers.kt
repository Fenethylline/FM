package app.nova

import android.app.PictureInPictureParams
import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.media3.common.Player
import kotlin.math.abs
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.dp
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import app.nova.core.design.LocalNovaTokens
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import app.nova.core.common.FileOps
import app.nova.core.common.Trash
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun decode(file: File, max: Int = 2048) = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > max || bounds.outHeight / sample > max) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageViewer(files: List<File>, start: Int, onEdit: (File) -> Unit, onDeleted: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    // Tap switches between the immersive view and the one with controls.
    var bars by remember { mutableStateOf(true) }
    // 0 full controls, 1 minimal, 2 information, 3 cinematic, 4 gallery strip. Tapping the picture hides everything.
    var layout by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<File?>(null) }
    var confirm by remember { mutableStateOf<File?>(null) }
    var turns by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var newName by remember { mutableStateOf("") }
    // The file and whether it is moved (true) or copied, while a folder is being chosen.
    var sending by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = start) { files.size }
    Box(Modifier.fillMaxSize()) {
    HorizontalPager(pager, Modifier.fillMaxSize().background(Color.Black)) { page ->
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val transform = rememberTransformableState { zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, 6f)
            offset = if (scale == 1f) Offset.Zero else offset + pan
        }
        val image by produceState<Result<androidx.compose.ui.graphics.ImageBitmap?>?>(null, files[page]) {
            value = Result.success(withContext(Dispatchers.IO) { decode(files[page]) })
        }
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { bars = !bars },
                        onDoubleTap = {
                            scale = if (scale > 1f) 1f else 3f
                            offset = Offset.Zero
                        },
                    )
                }
                .transformable(transform, canPan = { scale > 1f }),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = image?.getOrNull()
            if (bitmap != null) {
                Image(
                    bitmap,
                    contentDescription = files[page].name,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                        rotationZ = turns * 90f
                    },
                )
            } else {
                Text(
                    stringResource(if (image == null) R.string.loading else R.string.open_failed),
                    color = Color.White,
                )
            }
        }
    }
    val current = files[pager.currentPage.coerceIn(0, files.lastIndex)]
    LaunchedEffect(pager.currentPage) { turns = 0 }
    if (showInfo || (layout == 2 && bars)) {
        val info = remember(current) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(current.path, bounds)
            "${bounds.outWidth}×${bounds.outHeight}"
        }
        Column(
            Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(12.dp)
                .background(Color.Black.copy(alpha = 0.65f)).padding(12.dp),
        ) {
            Text(current.name, color = Color.White)
            Text("$info · ${sizeText(current.length())}", color = Color.White)
        }
    }
    if (bars && files.size > 1) {
        Text(
            "${pager.currentPage + 1} / ${files.size}",
            color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(12.dp)
                .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
    if (bars && layout == 3) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
        )
        Text(
            current.nameWithoutExtension,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 110.dp, end = 20.dp),
        )
    }
    if (bars && layout == 4 && files.size > 1) {
        androidx.compose.foundation.lazy.LazyRow(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 88.dp).background(Color.Black.copy(alpha = 0.55f)),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            items(files.indices.toList()) { index ->
                Thumbnail(
                    files[index],
                    Modifier.size(if (index == pager.currentPage) 64.dp else 52.dp).clickable {
                        scope.launch { pager.animateScrollToPage(index) }
                    },
                )
            }
        }
    }
    if (bars) {
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f))
                .safeDrawingPadding().horizontalScroll(rememberScrollState()),
        ) {
            VideoAction(R.drawable.ic_back, stringResource(R.string.back), onClose)
            VideoAction(R.drawable.ic_edit, stringResource(R.string.edit)) { onEdit(current) }
            VideoAction(R.drawable.ic_share, stringResource(R.string.share)) {
                if (!shareFiles(context, listOf(current))) toast(context, R.string.op_failed)
            }
            VideoAction(R.drawable.ic_grid, stringResource(R.string.layout)) { layout = (layout + 1) % 5 }
            VideoAction(R.drawable.ic_trash, stringResource(R.string.delete)) { confirm = current }
            if (layout != 1) {
            VideoAction(R.drawable.ic_info, stringResource(R.string.info)) { showInfo = !showInfo }
            VideoAction(R.drawable.ic_edit, stringResource(R.string.rename)) {
                newName = current.name
                renaming = current
            }
            VideoAction(R.drawable.ic_copy, stringResource(R.string.copy)) { sending = current to false }
            VideoAction(R.drawable.ic_move, stringResource(R.string.move)) { sending = current to true }
            VideoAction(R.drawable.ic_doc, stringResource(R.string.details)) { details = current }
            VideoAction(R.drawable.ic_rotate, "90°") { turns = (turns + 1) % 4 }
            VideoAction(R.drawable.ic_image, stringResource(R.string.set_wallpaper)) {
                if (!useAsWallpaper(context, current)) toast(context, R.string.op_failed)
            }
            VideoAction(R.drawable.ic_more, stringResource(R.string.open_with)) {
                if (!openWith(context, current)) toast(context, R.string.open_failed)
            }
            }
        }
    }
    }
    details?.let { DetailsDialog(it) { details = null } }
    renaming?.let { file ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    enabled = FileOps.isValidName(newName.trim()),
                    onClick = {
                        renaming = null
                        val name = newName.trim()
                        if (name != file.name) {
                            // The list the viewer was opened with is now stale, so it closes like after delete.
                            if (runCatching { FileOps.rename(file, name) }.isSuccess) onDeleted() else toast(context, R.string.op_failed)
                        }
                    },
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    sending?.let { (file, move) ->
        FolderPicker(file.parentFile ?: file, { sending = null }) { folder ->
            sending = null
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { if (move) FileOps.move(file, folder) else FileOps.copy(file, folder) }.isSuccess
                }
                toast(context, if (ok) R.string.saved else R.string.op_failed)
                if (ok && move) onDeleted()
            }
        }
    }
    confirm?.let { file ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(stringResource(R.string.trash_confirm, 1)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    val trash = Trash(File(android.os.Environment.getExternalStorageDirectory(), TRASH_DIR))
                    if (runCatching { trash.put(file) }.isSuccess) onDeleted() else toast(context, R.string.op_failed)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Audio and subtitle track choices come from the standard player controls. Position is remembered. */
@Composable
fun VideoViewer(session: VideoSession, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("video", Context.MODE_PRIVATE) }
    val file = session.file
    val player = session.player
    DisposableEffect(session) { onDispose { runCatching { session.save() } } }
    val activity = context as? ComponentActivity
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var resize by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var subtitleSize by remember { mutableFloatStateOf(prefs.getFloat("subtitle_size", 0.0533f)) }
    var subtitleLift by remember { mutableFloatStateOf(prefs.getFloat("subtitle_lift", 0.08f)) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var info by remember { mutableStateOf(false) }
    BackHandler(enabled = locked) { }
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    var hint by remember { mutableStateOf<String?>(null) }
    // While a finger is held down the video plays faster; the badge shows the speed.
    var fast by remember { mutableStateOf<String?>(null) }
    val skip = prefs.getInt("skip_seconds", 10)
    val holdSpeed = prefs.getFloat("hold_speed", 2f)
    val accent = MaterialTheme.colorScheme.primary
    val second = LocalNovaTokens.current.secondary.let { if (it == Color.Unspecified) accent else it }
    // 0 classic bar, 1 floating glass pill, 2 colourful gradient pill, 3 minimal.
    val barStyle = prefs.getInt("player_ui", 1)
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(900)
            hint = null
        }
    }
    DisposableEffect(Unit) {
        // Brightness changed by swiping only applies while the video is open.
        onDispose {
            activity?.window?.let { window -> window.attributes = window.attributes.apply { screenBrightness = -1f } }
        }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).videoSwipes(!locked, player, activity) { hint = it }
            .pointerInput(locked, player, skip, holdSpeed) {
                if (locked) return@pointerInput
                // The top and bottom strips belong to the player's own controls.
                fun inside(at: Offset) = at.y > size.height * 0.15f && at.y < size.height * 0.75f
                detectTapGestures(
                    onDoubleTap = { at ->
                        if (inside(at)) {
                            val third = size.width / 3f
                            when {
                                at.x < third -> {
                                    player.seekTo((player.currentPosition - skip * 1000L).coerceAtLeast(0))
                                    hint = "-$skip"
                                }
                                at.x > size.width - third -> {
                                    val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                                    player.seekTo((player.currentPosition + skip * 1000L).coerceAtMost(end))
                                    hint = "+$skip"
                                }
                                else -> if (player.isPlaying) player.pause() else player.play()
                            }
                        }
                    },
                    onPress = { at ->
                        if (inside(at)) {
                            val before = player.playbackParameters.speed
                            var held = false
                            coroutineScope {
                                val job = launch {
                                    delay(500)
                                    held = true
                                    player.setPlaybackSpeed(holdSpeed)
                                    fast = holdSpeed.toString().removeSuffix(".0") + "x"
                                }
                                tryAwaitRelease()
                                job.cancel()
                            }
                            if (held) {
                                player.setPlaybackSpeed(before)
                                fast = null
                            }
                        }
                    },
                )
            },
    ) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    keepScreenOn = true
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility -> controls = visibility == View.VISIBLE },
                    )
                }
            },
            update = {
                it.player = player
                it.useController = !locked
                it.resizeMode = resize
                it.subtitleView?.setFractionalTextSize(subtitleSize)
                it.subtitleView?.setBottomPaddingFraction(subtitleLift)
                // The progress bar takes the theme colour.
                it.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
                    setPlayedColor(accent.toArgb())
                    setScrubberColor(second.toArgb())
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        hint?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center).background(accent.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            )
        }
        fast?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 72.dp)
                    .background(accent.copy(alpha = 0.85f), RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
        if (locked) {
            Box(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(12.dp).clickable { locked = false }) {
                IconTile(R.drawable.ic_lock, accent)
            }
        } else if (controls) {
            val barModifier = when (barStyle) {
                0 -> Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).safeDrawingPadding()
                2 -> Modifier.safeDrawingPadding().padding(12.dp)
                    .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.9f), second.copy(alpha = 0.9f))), RoundedCornerShape(28.dp))
                3 -> Modifier.safeDrawingPadding().padding(8.dp)
                else -> Modifier.safeDrawingPadding().padding(12.dp)
                    .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
            }
            Row(
                Modifier.align(Alignment.TopCenter).then(barModifier).horizontalScroll(rememberScrollState()),
            ) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    VideoAction(R.drawable.ic_back, stringResource(R.string.back), onClose)
                    VideoAction(R.drawable.ic_lock, stringResource(R.string.lock)) { locked = true }
                    VideoAction(R.drawable.ic_rotate, stringResource(R.string.rotate_screen)) {
                        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                        activity?.requestedOrientation = if (landscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                    }
                    val aspect = when (resize) {
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> R.string.aspect_stretch
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> R.string.aspect_zoom
                        else -> R.string.aspect_fit
                    }
                    if (barStyle != 3) VideoAction(R.drawable.ic_grid, stringResource(aspect)) {
                        resize = when (resize) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                    if (barStyle != 3) VideoAction(R.drawable.ic_speed, "${speed}x") {
                        speed = if (speed >= 2f) 0.5f else speed + 0.25f
                        player.setPlaybackSpeed(speed)
                    }
                    if (barStyle != 3) VideoAction(R.drawable.ic_lyrics, stringResource(R.string.subtitle_size)) {
                        subtitleSize = if (subtitleSize >= 0.09f) 0.04f else subtitleSize + 0.0133f
                        prefs.edit().putFloat("subtitle_size", subtitleSize).apply()
                    }
                    if (barStyle != 3) VideoAction(R.drawable.ic_sort, stringResource(R.string.subtitle_position)) {
                        subtitleLift = if (subtitleLift >= 0.4f) 0.02f else subtitleLift + 0.1f
                        prefs.edit().putFloat("subtitle_lift", subtitleLift).apply()
                    }
                    VideoAction(R.drawable.ic_info, stringResource(R.string.info)) { info = true }
                    if (barStyle != 3) VideoAction(R.drawable.ic_copy, "PiP") {
                        runCatching { activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().build()) }
                    }
                }
            }
        }
    }
    if (info) {
        AlertDialog(
            onDismissRequest = { info = false },
            title = { Text(file.name) },
            text = {
                val size = player.videoSize
                Column {
                    Text("${size.width}×${size.height} · ${durationText(player.duration)}")
                    Text(sizeText(file.length()))
                    Text(file.path)
                }
            },
            confirmButton = { TextButton(onClick = { info = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun VideoAction(icon: Int, label: String, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Glyph(icon, tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Horizontal swipe seeks, vertical swipe changes brightness (left half) or volume (right half).
 * Taps still reach the player controls; the bottom strip is left to the seek bar.
 */
private fun Modifier.videoSwipes(
    enabled: Boolean,
    player: Player,
    activity: ComponentActivity?,
    onHint: (String?) -> Unit,
): Modifier = if (!enabled) this else pointerInput(player) {
    val audio = activity?.getSystemService(AudioManager::class.java)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.y > size.height * 0.75f || down.position.y < size.height * 0.15f) return@awaitEachGesture
        var axis = 0
        var target = player.currentPosition
        val startPosition = player.currentPosition
        val maximum = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
        val startVolume = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val startBrightness = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            // A second finger means this is not a swipe.
            if (!change.pressed || event.changes.size > 1) break
            val moved = change.position - down.position
            if (axis == 0 && moved.getDistance() > viewConfiguration.touchSlop * 2) {
                axis = if (abs(moved.x) > abs(moved.y)) 1 else 2
            }
            if (axis == 0) continue
            change.consume()
            if (axis == 1) {
                val length = player.duration.coerceAtLeast(0)
                target = (startPosition + (moved.x / size.width * 90_000).toLong()).coerceIn(0, length)
                onHint(durationText(target))
            } else {
                val amount = -moved.y / (size.height * 0.6f)
                if (down.position.x < size.width / 2) {
                    val value = (startBrightness + amount).coerceIn(0.02f, 1f)
                    activity?.window?.let { window ->
                        window.attributes = window.attributes.apply { screenBrightness = value }
                    }
                    onHint("${(value * 100).toInt()}%")
                } else if (audio != null && maximum > 0) {
                    val value = (startVolume + amount * maximum).toInt().coerceIn(0, maximum)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                    onHint("${value * 100 / maximum}%")
                }
            }
        }
        if (axis == 1) player.seekTo(target)
        onHint(null)
    }
}
