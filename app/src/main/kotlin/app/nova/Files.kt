package app.nova

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.nova.core.common.FileEntry
import app.nova.core.common.SortKey
import app.nova.core.common.sortedFor
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class Category(val extensions: Set<String>) {
    IMAGES(setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")),
    VIDEOS(setOf("mp4", "mkv", "webm", "avi", "mov", "3gp")),
    MUSIC(setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")),
    DOCUMENTS(setOf("pdf", "txt", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub", "md", "csv")),
    APK(setOf("apk")),
    ARCHIVES(setOf("zip", "rar", "7z", "tar", "gz")),
    LARGE(emptySet()),
    FAVORITES(emptySet()),
}

const val TRASH_DIR = ".FellasTrash"
private const val LARGE_BYTES = 50_000_000L

data class Item(val file: File, val entry: FileEntry)

private fun toItem(file: File, opened: Map<String, Int> = emptyMap()): Item {
    val directory = file.isDirectory
    val rank = opened[file.path] ?: Int.MAX_VALUE
    return Item(file, FileEntry(file.name, directory, if (directory) 0 else file.length(), file.lastModified(), rank))
}

/**
 * Lists one folder, or walks its subfolders when searching or filtering by category.
 * Returns null when the folder cannot be read.
 */
suspend fun loadItems(
    root: File,
    category: Category?,
    query: String,
    showHidden: Boolean,
    sort: SortKey,
    ascending: Boolean,
    favorites: Set<String> = emptySet(),
    opened: Map<String, Int> = emptyMap(),
): List<Item>? = withContext(Dispatchers.IO) {
    val found = mutableListOf<Item>()
    if (category == Category.FAVORITES) {
        favorites.map(::File)
            .filter { it.exists() && it.name.contains(query.trim(), ignoreCase = true) }
            .forEach { found += toItem(it, opened) }
    } else if (category == null && query.isBlank()) {
        val children = root.listFiles() ?: return@withContext null
        children.filter { it.name != TRASH_DIR }.filter { showHidden || !it.name.startsWith(".") }.forEach { found += toItem(it, opened) }
    } else {
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty() && found.size < 2000) {
            coroutineContext.ensureActive()
            for (child in pending.removeFirst().listFiles().orEmpty()) {
                if (!showHidden && child.name.startsWith(".")) continue
                if (child.name == TRASH_DIR) continue
                val directory = child.isDirectory
                // Android/ holds app-private data that the system mostly blocks.
                if (directory && child.name != "Android") pending.add(child)
                val matchesType = when (category) {
                    null -> true
                    Category.LARGE -> !directory && child.length() >= LARGE_BYTES
                    else -> !directory && child.extension.lowercase() in category.extensions
                }
                if (matchesType && child.name.contains(query.trim(), ignoreCase = true)) found += toItem(child, opened)
            }
        }
    }
    val byEntry = found.groupBy { it.entry }.mapValues { ArrayDeque(it.value) }
    found.map { it.entry }.sortedFor(sort, ascending).map { byEntry.getValue(it).removeFirst() }
}

private fun mimeOf(file: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"

private fun uriOf(context: Context, file: File) =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

fun openFile(context: Context, file: File): Boolean = runCatching {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriOf(context, file), mimeOf(file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // If FellasFile itself is the default for this type, ask which other app to use.
    if (context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName == context.packageName) {
        context.startActivity(otherApps(context, intent))
    } else {
        context.startActivity(intent)
    }
}.isSuccess

private fun otherApps(context: Context, intent: Intent) = Intent.createChooser(intent, null)
    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))

fun openWith(context: Context, file: File): Boolean = runCatching {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriOf(context, file), mimeOf(file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(otherApps(context, intent))
}.isSuccess

fun useAsWallpaper(context: Context, file: File): Boolean = runCatching {
    val intent = Intent(Intent.ACTION_ATTACH_DATA)
        .addCategory(Intent.CATEGORY_DEFAULT)
        .setDataAndType(uriOf(context, file), "image/*")
        .putExtra("mimeType", "image/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null))
}.isSuccess

fun shareFiles(context: Context, files: List<File>): Boolean = runCatching {
    val uris = ArrayList(files.map { uriOf(context, it) })
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).setType(mimeOf(files[0])).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    val clip = ClipData.newRawUri(null, uris[0])
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    intent.clipData = clip
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null))
}.isSuccess
