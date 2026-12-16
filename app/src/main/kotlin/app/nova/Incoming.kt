package app.nova

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.nova.core.common.FileOps
import app.nova.core.common.Trash
import app.nova.core.design.LocalNovaTokens
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun uris(intent: Intent): List<Uri> {
    @Suppress("DEPRECATION")
    return when (intent.action) {
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        else -> emptyList()
    }
}

/** A name from another app is never trusted as a path. */
private fun safeName(context: Context, uri: Uri): String {
    val given = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()
    var name = File(given).name.takeIf { FileOps.isValidName(it) } ?: "shared-file"
    if ('.' !in name) {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri))
        if (extension != null) name = "$name.$extension"
    }
    return name
}

private fun copyInto(context: Context, uri: Uri, folder: File): File {
    // A file:// link must not be able to reach this app's private files (vault, settings).
    if (uri.scheme != "content") {
        val source = File(uri.path ?: throw IOException("No path")).canonicalFile
        if (source.path.startsWith(context.dataDir.canonicalPath)) throw IOException("Private file")
    }
    val target = FileOps.uniqueTarget(folder, safeName(context, uri))
    try {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read")
        input.use { from ->
            target.outputStream().use { to ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = from.read(buffer)
                    if (read < 0) break
                    if (folder.usableSpace < 50_000_000) throw IOException("Not enough space")
                    to.write(buffer, 0, read)
                }
            }
        }
    } catch (e: Exception) {
        target.delete()
        throw IOException("Cannot copy", e)
    }
    return target
}

/** The file behind a "open with" request: itself when it is on shared storage, else a temporary copy. */
private fun resolve(context: Context, uri: Uri): File {
    if (uri.scheme == "file") {
        val file = File(uri.path ?: throw IOException("No path")).canonicalFile
        if (file.path.startsWith(context.dataDir.canonicalPath) || !file.isFile) throw IOException("Not readable")
        return file
    }
    val cache = File(context.cacheDir, "incoming")
    cache.deleteRecursively()
    cache.mkdirs()
    return copyInto(context, uri, cache)
}

/** Handles files that other apps open with, or share to, FellasFile. */
@Composable
fun IncomingFiles(intent: Intent, ready: Boolean, onOpen: (File) -> Unit, onSaved: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val items = remember(intent) { uris(intent) }
    if (items.isEmpty()) {
        LaunchedEffect(intent) { onDone() }
        return
    }
    if (intent.action == Intent.ACTION_VIEW) {
        val file by produceState<Result<File>?>(null, intent) {
            value = withContext(Dispatchers.IO) { runCatching { resolve(context, items[0]) } }
        }
        val result = file
        if (result == null) {
            AlertDialog(onDismissRequest = {}, confirmButton = {}, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) })
        } else {
            // Music waits until the player service is connected.
            LaunchedEffect(result, ready) {
                val opened = result.getOrNull()
                if (opened == null) {
                    toast(context, R.string.open_failed)
                    onDone()
                } else if (ready || opened.extension.lowercase() !in Category.MUSIC.extensions) {
                    onOpen(opened)
                    onDone()
                }
            }
        }
        return
    }
    // Shared files: ask where to keep them.
    var folder by remember { mutableStateOf<File?>(null) }
    val target = folder
    if (target == null) {
        FolderPicker(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), onDone) { folder = it }
    } else {
        AlertDialog(onDismissRequest = {}, confirmButton = {}, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) })
        LaunchedEffect(target) {
            val failed = withContext(Dispatchers.IO) { items.count { runCatching { copyInto(context, it, target) }.isFailure } }
            toast(context, if (failed == 0) R.string.saved else R.string.op_failed)
            onSaved()
            onDone()
        }
    }
}

/** Another app asked for a file (ACTION_GET_CONTENT). */
@Composable
fun PickerScreen(intent: Intent) {
    val activity = LocalContext.current as ComponentActivity
    val root = remember { Environment.getExternalStorageDirectory() }
    var folder by remember { mutableStateOf(root) }
    val multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
    var selected by remember { mutableStateOf(emptyList<File>()) }
    val wanted = remember {
        intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList() ?: listOf(intent.type ?: "*/*")
    }
    fun accepts(file: File): Boolean {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()).orEmpty()
        return wanted.any { it == "*/*" || it == mime || (it.endsWith("/*") && mime.startsWith(it.dropLast(1))) }
    }
    fun give(files: List<File>) {
        val given = runCatching { files.map { FileProvider.getUriForFile(activity, "${activity.packageName}.files", it) } }
            .getOrNull() ?: return toast(activity, R.string.op_failed).let { }
        val result = Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        result.data = given.first()
        if (multiple) {
            val clip = ClipData.newRawUri(null, given.first())
            given.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            result.clipData = clip
        }
        activity.setResult(android.app.Activity.RESULT_OK, result)
        activity.finish()
    }
    val children = remember(folder) {
        folder.listFiles().orEmpty()
            .filter { !it.name.startsWith(".") && (it.isDirectory || accepts(it)) }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }
    BackHandler(enabled = folder != root) { folder = folder.parentFile ?: root }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        ScreenHeader(
            if (folder == root) stringResource(R.string.pick_file) else folder.name,
            { if (folder == root) activity.finish() else folder = folder.parentFile ?: root },
        )
        LazyColumn(Modifier.weight(1f)) {
            items(children, key = { it.path }) { file ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        when {
                            file.isDirectory -> folder = file
                            !multiple -> give(listOf(file))
                            else -> selected = if (file in selected) selected - file else selected + file
                        }
                    }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Thumbnail(file, Modifier.size(48.dp), directory = file.isDirectory)
                    Text(
                        file.name,
                        Modifier.weight(1f),
                        color = LocalNovaTokens.current.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (multiple && !file.isDirectory) Checkbox(checked = file in selected, onCheckedChange = null)
                }
            }
        }
        if (multiple && selected.isNotEmpty()) {
            Button(onClick = { give(selected) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.selected, selected.size))
            }
        }
    }
}

/** Empty folders are listed first; they go to the trash only after confirmation. */
@Composable
fun EmptyFoldersDialog(trash: Trash, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val root = remember { Environment.getExternalStorageDirectory() }
    val folders by produceState<List<File>?>(null, version) {
        value = withContext(Dispatchers.IO) { app.nova.core.common.emptyFolders(root) }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.empty_folders)) },
        text = {
            val list = folders
            when {
                list == null || busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text(stringResource(R.string.empty))
                else -> LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(list, key = { it.path }) {
                        Text(it.path.removePrefix(root.path + "/"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && !folders.isNullOrEmpty(), onClick = { busy = true }) {
                Text(stringResource(R.string.delete))
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (busy) {
        LaunchedEffect(Unit) {
            val failed = withContext(Dispatchers.IO) {
                // Only folders that are still empty at this moment are moved.
                folders.orEmpty().count { it.list()?.isEmpty() == true && runCatching { trash.put(it) }.isFailure }
            }
            if (failed > 0) toast(context, R.string.op_failed)
            busy = false
            version++
        }
    }
}
