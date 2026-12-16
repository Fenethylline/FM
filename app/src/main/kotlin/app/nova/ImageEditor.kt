package app.nova

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.Cutout
import app.nova.core.common.FileOps
import java.io.File
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Positions and sizes are fractions of the picture, so preview and saved file match. */
private sealed interface Mark {
    data class Stroke(val points: List<Offset>, val color: Int) : Mark
    data class Label(val text: String, val at: Offset, val color: Int, val scale: Float) : Mark
    data class Sticker(val shape: Int, val at: Offset, val color: Int, val scale: Float) : Mark
}

private val shapes = listOf(R.string.shape_star, R.string.shape_heart, R.string.shape_arrow, R.string.shape_circle, R.string.shape_frame)

/** A sticker outline of radius [r] centred on [x], [y]. */
private fun shapePath(shape: Int, x: Float, y: Float, r: Float): Path = Path().apply {
    when (shape) {
        0 -> {
            for (i in 0 until 10) {
                val radius = if (i % 2 == 0) r else r * 0.45f
                val angle = Math.PI * (i / 5.0 - 0.5)
                val px = x + (radius * kotlin.math.cos(angle)).toFloat()
                val py = y + (radius * kotlin.math.sin(angle)).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        1 -> {
            moveTo(x, y + r)
            cubicTo(x - r * 1.6f, y - r * 0.1f, x - r * 0.7f, y - r * 1.3f, x, y - r * 0.45f)
            cubicTo(x + r * 0.7f, y - r * 1.3f, x + r * 1.6f, y - r * 0.1f, x, y + r)
            close()
        }
        2 -> {
            moveTo(x - r, y - r * 0.3f)
            lineTo(x + r * 0.1f, y - r * 0.3f)
            lineTo(x + r * 0.1f, y - r * 0.7f)
            lineTo(x + r, y)
            lineTo(x + r * 0.1f, y + r * 0.7f)
            lineTo(x + r * 0.1f, y + r * 0.3f)
            lineTo(x - r, y + r * 0.3f)
            close()
        }
        3 -> addCircle(x, y, r, Path.Direction.CW)
        else -> addRect(x - r, y - r, x + r, y + r, Path.Direction.CW)
    }
}

private val inks = listOf(0xFFFF3B30, 0xFFFFCC00, 0xFF34C759, 0xFF0A84FF, 0xFFFFFFFF, 0xFF000000).map { it.toInt() }

private fun drawMarks(canvas: Canvas, marks: List<Mark>, width: Float, height: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    for (mark in marks) {
        when (mark) {
            is Mark.Stroke -> {
                paint.color = mark.color
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.strokeWidth = width * 0.012f
                val path = Path()
                mark.points.forEachIndexed { index, point ->
                    if (index == 0) path.moveTo(point.x * width, point.y * height) else path.lineTo(point.x * width, point.y * height)
                }
                canvas.drawPath(path, paint)
            }
            is Mark.Label -> {
                paint.color = mark.color
                paint.style = Paint.Style.FILL
                paint.textSize = width * 0.07f * mark.scale
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(mark.text, mark.at.x * width, mark.at.y * height, paint)
            }
            is Mark.Sticker -> {
                paint.color = mark.color
                // Circle and frame are outlines so the picture stays visible inside them.
                paint.style = if (mark.shape >= 3) Paint.Style.STROKE else Paint.Style.FILL
                paint.strokeWidth = width * 0.012f
                canvas.drawPath(shapePath(mark.shape, mark.at.x * width, mark.at.y * height, width * 0.08f * mark.scale), paint)
            }
        }
    }
}

private data class Edit(
    val turns: Int = 0,
    val flip: Boolean = false,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    /** Negative is cooler, positive is warmer. */
    val warmth: Float = 0f,
    val filter: Int = 0,
    val marks: List<Mark> = emptyList(),
    /** Free crop in fractions of the rotated picture. */
    val crop: Rect? = null,
    /** Longest side of the saved copy; 0 keeps the original size. */
    val maxSide: Int = 0,
    /** Width divided by height of a centred crop; 0 keeps the whole picture. */
    val ratio: Float = 0f,
    /** Tapped background points, in fractions of the shown picture. */
    val cuts: List<Offset> = emptyList(),
    val tolerance: Int = 30,
    /** What shows through removed areas; 0 keeps them transparent. */
    val backdrop: Int = 0,
    val frame: Int = 0,
    /** Exposure in stops. */
    val exposure: Float = 0f,
) {
    /** Marks and cut points are placed on the shown picture, so its shape must not change under them. */
    val shapeFixed: Boolean get() = marks.isNotEmpty() || cuts.isNotEmpty()
}

private val frames = listOf(R.string.filter_none, R.string.frame_white, R.string.frame_black, R.string.frame_polaroid, R.string.frame_gold)

/** A frame painted over the edges, so the picture size and mark positions stay the same. */
private fun drawFrame(canvas: Canvas, frame: Int, width: Float, height: Float) {
    if (frame == 0) return
    val side = minOf(width, height) * 0.04f
    val bottom = if (frame == 3) side * 4 else side
    val paint = Paint().apply {
        color = when (frame) {
            2 -> android.graphics.Color.BLACK
            4 -> 0xFFC9A227.toInt()
            else -> android.graphics.Color.WHITE
        }
    }
    canvas.drawRect(0f, 0f, width, side, paint)
    canvas.drawRect(0f, height - bottom, width, height, paint)
    canvas.drawRect(0f, 0f, side, height, paint)
    canvas.drawRect(width - side, 0f, width, height, paint)
}

/** Applies the tapped background removals and, if chosen, a solid colour behind them. */
private fun cutOut(source: Bitmap, edit: Edit): Bitmap {
    if (edit.cuts.isEmpty()) return source
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    for (point in edit.cuts) {
        val x = (point.x * width).toInt().coerceIn(0, width - 1)
        val y = (point.y * height).toInt().coerceIn(0, height - 1)
        Cutout.erase(pixels, width, height, x, y, edit.tolerance)
    }
    if (edit.backdrop != 0) {
        for (i in pixels.indices) if (pixels[i] == 0) pixels[i] = edit.backdrop
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}


private val filters = listOf(
    R.string.filter_none,
    R.string.filter_mono,
    R.string.filter_sepia,
    R.string.filter_vivid,
    R.string.filter_fade,
    R.string.filter_invert,
)

private fun filterMatrix(filter: Int): ColorMatrix = when (filter) {
    1 -> ColorMatrix().apply { setSaturation(0f) }
    2 -> ColorMatrix(
        floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    3 -> ColorMatrix().apply { setSaturation(1.5f) }
    4 -> ColorMatrix(
        floatArrayOf(0.85f, 0f, 0f, 0f, 30f, 0f, 0.85f, 0f, 0f, 30f, 0f, 0f, 0.85f, 0f, 36f, 0f, 0f, 0f, 1f, 0f),
    )
    5 -> ColorMatrix(
        floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f),
    )
    else -> ColorMatrix()
}

private fun colorValues(edit: Edit): FloatArray {
    val matrix = ColorMatrix().apply { setSaturation(edit.saturation) }
    val gain = 2.0.pow(edit.exposure.toDouble()).toFloat()
    matrix.postConcat(ColorMatrix().apply { setScale(gain, gain, gain, 1f) })
    val c = edit.contrast
    val t = 128f * (1 - c) + edit.brightness
    matrix.postConcat(
        ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)),
    )
    val w = edit.warmth
    matrix.postConcat(
        ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, w, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, -w, 0f, 0f, 0f, 1f, 0f)),
    )
    matrix.postConcat(filterMatrix(edit.filter))
    return matrix.array
}

private fun shaped(source: Bitmap, edit: Edit): Bitmap {
    val matrix = Matrix().apply {
        postRotate(edit.turns * 90f)
        if (edit.flip) postScale(-1f, 1f)
    }
    val turned = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    if (edit.ratio <= 0f) return turned
    var width = turned.width
    var height = (width / edit.ratio).toInt()
    if (height > turned.height) {
        height = turned.height
        width = (height * edit.ratio).toInt()
    }
    width = width.coerceIn(1, turned.width)
    height = height.coerceIn(1, turned.height)
    return Bitmap.createBitmap(turned, (turned.width - width) / 2, (turned.height - height) / 2, width, height)
}

private fun transform(source: Bitmap, edit: Edit): Bitmap {
    val picture = shaped(source, edit)
    val crop = edit.crop ?: return picture
    val x = (crop.left * picture.width).toInt().coerceIn(0, picture.width - 1)
    val y = (crop.top * picture.height).toInt().coerceIn(0, picture.height - 1)
    val width = (crop.width * picture.width).toInt().coerceIn(1, picture.width - x)
    val height = (crop.height * picture.height).toInt().coerceIn(1, picture.height - y)
    return Bitmap.createBitmap(picture, x, y, width, height)
}

/** Saves a new JPEG copy (at most 4096 px per side); the original is never changed. */
private fun save(file: File, edit: Edit) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 4096) sample *= 2
    val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: error("Cannot read image")
    val shaped = cutOut(transform(decoded, edit), edit)
    val result = Bitmap.createBitmap(shaped.width, shaped.height, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(colorValues(edit)) }
    val canvas = Canvas(result)
    canvas.drawBitmap(shaped, 0f, 0f, paint)
    drawMarks(canvas, edit.marks, result.width.toFloat(), result.height.toFloat())
    drawFrame(canvas, edit.frame, result.width.toFloat(), result.height.toFloat())
    val transparent = edit.cuts.isNotEmpty() && edit.backdrop == 0
    val type = if (transparent) "png" else "jpg"
    val target = FileOps.uniqueTarget(file.parentFile ?: error("No folder"), "${file.nameWithoutExtension}-edited.$type")
    val longest = maxOf(result.width, result.height)
    val output = if (edit.maxSide in 1 until longest) {
        val factor = edit.maxSide.toFloat() / longest
        Bitmap.createScaledBitmap(result, (result.width * factor).toInt().coerceAtLeast(1), (result.height * factor).toInt().coerceAtLeast(1), true)
    } else {
        result
    }
    target.outputStream().use { check(output.compress(if (transparent) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)) }
}

@Composable
fun ImageEditor(file: File, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var history by remember { mutableStateOf(listOf(Edit())) }
    var position by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf<Edit?>(null) }
    var compare by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(0) } // 0 adjust, 1 draw, 2 text, 3 stickers, 4 layers, 5 crop, 6 background, 7 frame
    var ink by remember { mutableStateOf(inks[0]) }
    var label by remember { mutableStateOf("") }
    var stroke by remember { mutableStateOf(emptyList<Offset>()) }
    var shape by remember { mutableStateOf(0) }
    var scale by remember { mutableStateOf(1f) }
    var corner by remember { mutableStateOf(Offset.Zero) }
    var selection by remember { mutableStateOf<Rect?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val edit = draft ?: history[position]
    val preview by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    fun push(next: Edit) {
        history = history.take(position + 1) + next
        position++
        draft = null
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            IconAction(R.drawable.ic_back, stringResource(R.string.back), onClick = onClose)
            IconAction(R.drawable.ic_undo, "undo", enabled = position > 0) { position-- }
            IconAction(R.drawable.ic_redo, "redo", enabled = position < history.lastIndex) { position++ }
            IconAction(R.drawable.ic_rotate, "90°", enabled = !edit.shapeFixed && edit.crop == null) { push(edit.copy(turns = (edit.turns + 1) % 4)) }
            IconAction(R.drawable.ic_flip, "flip", enabled = !edit.shapeFixed && edit.crop == null) { push(edit.copy(flip = !edit.flip)) }
            listOf("Full" to 0f, "1:1" to 1f, "4:3" to 4f / 3f, "16:9" to 16f / 9f).forEach { (label, ratio) ->
                TextButton(onClick = { push(edit.copy(ratio = ratio)) }, enabled = !edit.shapeFixed && edit.crop == null) { Text(label) }
            }
            TextButton(onClick = { compare = !compare }) { Text(stringResource(R.string.compare)) }
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    val current = edit
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { save(file, current) }.isSuccess }
                        saving = false
                        val message = if (ok) R.string.saved_copy else R.string.op_failed
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                },
            ) { Text(stringResource(R.string.save_copy)) }
        }
        val source = preview
        if (source != null) {
            val shown = remember(source, edit.turns, edit.flip, edit.ratio, edit.crop, edit.cuts, edit.tolerance, edit.backdrop, compare) {
                (if (compare) source else cutOut(transform(source, edit), edit)).asImageBitmap()
            }
            val current by rememberUpdatedState(edit)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.aspectRatio(shown.width.toFloat() / shown.height)
                        .pointerInput(tool, ink, label, shape, scale) {
                            fun fraction(p: Offset) =
                                Offset((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                            if (tool == 1) {
                                detectDragGestures(
                                    onDragStart = { stroke = listOf(fraction(it)) },
                                    onDragEnd = {
                                        if (stroke.size > 1) push(current.copy(marks = current.marks + Mark.Stroke(stroke, ink)))
                                        stroke = emptyList()
                                    },
                                    onDragCancel = { stroke = emptyList() },
                                ) { change, _ ->
                                    change.consume()
                                    stroke = stroke + fraction(change.position)
                                }
                            } else if (tool == 2) {
                                detectTapGestures { position ->
                                    if (label.isNotBlank()) {
                                        push(current.copy(marks = current.marks + Mark.Label(label, fraction(position), ink, scale)))
                                    }
                                }
                            } else if (tool == 5 && !current.shapeFixed) {
                                detectDragGestures(
                                    onDragStart = {
                                        corner = fraction(it)
                                        selection = null
                                    },
                                ) { change, _ ->
                                    change.consume()
                                    val to = fraction(change.position)
                                    selection = Rect(
                                        minOf(corner.x, to.x), minOf(corner.y, to.y),
                                        maxOf(corner.x, to.x), maxOf(corner.y, to.y),
                                    )
                                }
                            } else if (tool == 6 && current.marks.isEmpty()) {
                                detectTapGestures { position ->
                                    push(current.copy(cuts = current.cuts + fraction(position)))
                                }
                            } else if (tool == 3) {
                                detectTapGestures { position ->
                                    push(current.copy(marks = current.marks + Mark.Sticker(shape, fraction(position), ink, scale)))
                                }
                            }
                        },
                ) {
                    Image(
                        shown,
                        contentDescription = file.name,
                        colorFilter = if (compare) {
                            null
                        } else {
                            ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(colorValues(edit)))
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!compare) {
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val pending = if (stroke.isEmpty()) emptyList() else listOf(Mark.Stroke(stroke, ink))
                            drawIntoCanvas {
                                drawMarks(it.nativeCanvas, edit.marks + pending, size.width, size.height)
                                drawFrame(it.nativeCanvas, edit.frame, size.width, size.height)
                            }
                            selection?.takeIf { tool == 5 }?.let { area ->
                                drawRect(
                                    androidx.compose.ui.graphics.Color.White,
                                    topLeft = Offset(area.left * size.width, area.top * size.height),
                                    size = androidx.compose.ui.geometry.Size(area.width * size.width, area.height * size.height),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(stringResource(R.string.loading))
        }

        val controlsHeight = (LocalConfiguration.current.screenHeightDp * 0.38f).dp
        Column(Modifier.heightIn(max = controlsHeight).verticalScroll(rememberScrollState())) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf(R.string.tool_adjust, R.string.tool_draw, R.string.tool_text, R.string.tool_stickers, R.string.tool_layers, R.string.tool_crop, R.string.tool_background, R.string.tool_frame).forEachIndexed { index, name ->
                    FilterChip(
                        selected = tool == index,
                        onClick = { tool = index },
                        label = { Text(stringResource(name)) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            if (tool in 1..3) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    inks.forEach { value ->
                        Box(
                            Modifier.size(44.dp).clickable { ink = value }.padding(if (ink == value) 4.dp else 10.dp)
                                .background(androidx.compose.ui.graphics.Color(value), CircleShape),
                        )
                    }
                }
                if (tool == 3) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        shapes.forEachIndexed { index, name ->
                            FilterChip(
                                selected = shape == index,
                                onClick = { shape = index },
                                label = { Text(stringResource(name)) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }
                if (tool >= 2) {
                    Text(stringResource(R.string.mark_size))
                    Slider(value = scale, onValueChange = { scale = it }, valueRange = 0.5f..3f)
                }
                if (tool == 2) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(stringResource(R.string.text_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (tool == 5) {
                Text(stringResource(if (!edit.shapeFixed) R.string.crop_help else R.string.crop_first))
                Row {
                    TextButton(
                        enabled = !edit.shapeFixed && selection?.let { it.width > 0.05f && it.height > 0.05f } == true,
                        onClick = {
                            selection?.let { area ->
                                val old = edit.crop ?: Rect(0f, 0f, 1f, 1f)
                                // The selection is relative to the picture as it is shown now.
                                val next = Rect(
                                    old.left + area.left * old.width,
                                    old.top + area.top * old.height,
                                    old.left + area.right * old.width,
                                    old.top + area.bottom * old.height,
                                )
                                push(edit.copy(crop = next))
                                selection = null
                            }
                        },
                    ) { Text(stringResource(R.string.apply_crop)) }
                    TextButton(
                        enabled = edit.crop != null && !edit.shapeFixed,
                        onClick = { push(edit.copy(crop = null)) },
                    ) { Text(stringResource(R.string.reset)) }
                }
            }
            if (tool == 6) {
                Text(stringResource(if (edit.marks.isEmpty()) R.string.background_help else R.string.crop_first))
                Text(stringResource(R.string.tolerance))
                Slider(
                    value = edit.tolerance.toFloat(),
                    valueRange = 5f..100f,
                    onValueChange = { draft = edit.copy(tolerance = it.toInt()) },
                    onValueChangeFinished = { draft?.let { push(it) } },
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = edit.backdrop == 0,
                        onClick = { push(edit.copy(backdrop = 0)) },
                        label = { Text(stringResource(R.string.transparent)) },
                    )
                    inks.forEach { value ->
                        Box(
                            Modifier.size(44.dp).clickable { push(edit.copy(backdrop = value)) }
                                .padding(if (edit.backdrop == value) 4.dp else 10.dp)
                                .background(androidx.compose.ui.graphics.Color(value), CircleShape),
                        )
                    }
                }
                Row {
                    // The four corners usually show the background; removing from all of them handles most plain backdrops.
                    TextButton(
                        enabled = edit.marks.isEmpty(),
                        onClick = {
                            val corners = listOf(Offset(0f, 0f), Offset(1f, 0f), Offset(0f, 1f), Offset(1f, 1f))
                            push(edit.copy(cuts = edit.cuts + corners))
                        },
                    ) { Text(stringResource(R.string.auto_background)) }
                    TextButton(enabled = edit.cuts.isNotEmpty(), onClick = { push(edit.copy(cuts = emptyList())) }) {
                        Text(stringResource(R.string.reset))
                    }
                }
            }
            if (tool == 7) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    frames.forEachIndexed { index, name ->
                        FilterChip(
                            selected = edit.frame == index,
                            onClick = { push(edit.copy(frame = index)) },
                            label = { Text(stringResource(name)) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
            }
            if (tool == 4) {
                if (edit.marks.isEmpty()) Text(stringResource(R.string.no_layers))
                // The top of the list is the top layer.
                edit.marks.indices.reversed().forEach { index ->
                    val mark = edit.marks[index]
                    val name = when (mark) {
                        is Mark.Stroke -> stringResource(R.string.tool_draw)
                        is Mark.Label -> mark.text
                        is Mark.Sticker -> stringResource(shapes[mark.shape])
                    }
                    fun swap(other: Int) {
                        val list = edit.marks.toMutableList()
                        list[index] = list[other].also { list[other] = list[index] }
                        push(edit.copy(marks = list))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}. $name", Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = { swap(index + 1) }, enabled = index < edit.marks.lastIndex) {
                            Text(stringResource(R.string.layer_up))
                        }
                        TextButton(onClick = { swap(index - 1) }, enabled = index > 0) {
                            Text(stringResource(R.string.layer_down))
                        }
                        IconAction(R.drawable.ic_close, stringResource(R.string.delete)) {
                            push(edit.copy(marks = edit.marks.filterIndexed { i, _ -> i != index }))
                        }
                    }
                }
            }

            @Composable
            fun adjust(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, apply: (Float) -> Edit) {
                Text(stringResource(label))
                Slider(
                    value = value,
                    valueRange = range,
                    onValueChange = { draft = apply(it) },
                    onValueChangeFinished = { draft?.let { push(it) } },
                )
            }
            if (tool == 0) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    filters.forEachIndexed { index, label ->
                        FilterChip(
                            selected = edit.filter == index,
                            onClick = { push(edit.copy(filter = index)) },
                            label = { Text(stringResource(label)) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
                Text(stringResource(R.string.export_size))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(0, 2048, 1280, 800).forEach { side ->
                        FilterChip(
                            selected = edit.maxSide == side,
                            onClick = { push(edit.copy(maxSide = side)) },
                            label = { Text(if (side == 0) stringResource(R.string.filter_none) else "$side px") },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
                adjust(R.string.exposure, edit.exposure, -1f..1f) { edit.copy(exposure = it) }
                adjust(R.string.brightness, edit.brightness, -100f..100f) { edit.copy(brightness = it) }
                adjust(R.string.contrast, edit.contrast, 0.5f..1.5f) { edit.copy(contrast = it) }
                adjust(R.string.saturation, edit.saturation, 0f..2f) { edit.copy(saturation = it) }
                adjust(R.string.warmth, edit.warmth, -50f..50f) { edit.copy(warmth = it) }
            }
        }
    }
}
