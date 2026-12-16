package app.nova

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class MediaEntry(
    val file: File,
    val title: String,
    val artist: String,
    val album: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val durationMillis: Long,
    val width: Int,
    val height: Int,
    val genre: String = "",
)

data class MediaLibrary(val images: List<MediaEntry>, val videos: List<MediaEntry>, val audio: List<MediaEntry>)

/** Reads the system media index, newest first. Files that no longer exist are dropped. */
@Suppress("DEPRECATION")
private fun query(context: Context, uri: Uri, extra: List<String>): List<MediaEntry> {
    val columns = listOf(
        MediaStore.MediaColumns.DATA,
        MediaStore.MediaColumns.TITLE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_MODIFIED,
    ) + extra
    val result = mutableListOf<MediaEntry>()
    runCatching {
        context.contentResolver.query(uri, columns.toTypedArray(), null, null, "date_modified DESC")?.use { cursor ->
            fun text(name: String): String {
                val index = cursor.getColumnIndex(name)
                return if (index < 0) "" else cursor.getString(index).orEmpty()
            }
            fun number(name: String) = text(name).toLongOrNull() ?: 0L
            while (cursor.moveToNext()) {
                val path = text(MediaStore.MediaColumns.DATA)
                val file = File(path)
                if (path.isEmpty() || !file.isFile) continue
                result += MediaEntry(
                    file = file,
                    title = if ("artist" in extra) {
                        text(MediaStore.MediaColumns.TITLE).ifBlank { file.nameWithoutExtension }
                    } else {
                        file.nameWithoutExtension
                    },
                    artist = text("artist").takeUnless { it == "<unknown>" }.orEmpty(),
                    album = text("album").takeUnless { it == "<unknown>" }.orEmpty(),
                    sizeBytes = number(MediaStore.MediaColumns.SIZE),
                    modifiedMillis = number(MediaStore.MediaColumns.DATE_MODIFIED) * 1000,
                    durationMillis = number("duration"),
                    width = number("width").toInt(),
                    height = number("height").toInt(),
                    genre = text("genre"),
                )
            }
        }
    }
    return result.distinctBy { it.file.path }
}

suspend fun loadLibrary(context: Context): MediaLibrary = withContext(Dispatchers.IO) {
    MediaLibrary(
        images = query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, emptyList()),
        videos = query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, listOf("duration", "width", "height")),
        audio = query(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, listOfNotNull("artist", "album", "duration", "genre".takeIf { Build.VERSION.SDK_INT >= 30 })),
    )
}

fun durationText(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    val tail = String.format(Locale.US, "%02d:%02d", seconds / 60 % 60, seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:$tail" else tail
}

private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val decoders = Semaphore(4)

private fun decodeBytes(bytes: ByteArray, max: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > max || bounds.outHeight / sample > max) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** A picture, a video frame or the embedded album cover; null when the file has none. */
private fun preview(file: File, max: Int): Bitmap? = runCatching {
    val extension = file.extension.lowercase()
    if (extension in Category.IMAGES.extensions) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > max * 2 || bounds.outHeight / sample > max * 2) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    } else if (extension in Category.VIDEOS.extensions || extension in Category.MUSIC.extensions) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            if (extension in Category.VIDEOS.extensions) {
                retriever.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, max, max)
            } else {
                retriever.embeddedPicture?.let { decodeBytes(it, max) }
            }
        } finally {
            retriever.release()
        }
    } else {
        null
    }
}.getOrNull()

/** Shows the preview, or a tile with the file type icon while loading and when there is none. */
@Composable
fun Thumbnail(file: File, modifier: Modifier = Modifier.size(56.dp), max: Int = 256, directory: Boolean = false) {
    val key = "${file.path}:${file.lastModified()}:$max"
    val bitmap by produceState(cache.get(key), key) {
        value = cache.get(key) ?: if (directory) {
            null
        } else {
            decoders.withPermit { withContext(Dispatchers.IO) { preview(file, max)?.also { cache.put(key, it) } } }
        }
    }
    val current = bitmap
    if (current != null) {
        Image(current.asImageBitmap(), contentDescription = file.name, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        val kind = kindOf(file.extension, directory)
        BoxWithConstraints(modifier.background(kind.color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            IconTile(kind.icon, kind.color, minOf(maxWidth, maxHeight, 96.dp) * 0.7f)
        }
    }
}
