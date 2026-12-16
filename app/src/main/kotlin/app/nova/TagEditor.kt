package app.nova

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.FileOps
import app.nova.core.common.Flac
import app.nova.core.common.Id3
import app.nova.core.common.Mp4Tags
import app.nova.core.common.Tags
import app.nova.core.common.Trash
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads a chosen picture and shrinks it to a reasonably sized JPEG for the tag. */
private fun coverFrom(context: Context, uri: Uri): ByteArray? = runCatching {
    fun decode(options: BitmapFactory.Options) =
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
    val bitmap = decode(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}.getOrNull()

private fun isFlac(file: File) = file.extension.equals("flac", ignoreCase = true)

private fun isMp4(file: File) = file.extension.lowercase() in setOf("m4a", "mp4")

private fun readTags(file: File): Tags = when {
    isFlac(file) -> Flac.read(file)
    isMp4(file) -> Mp4Tags.read(file)
    else -> Id3.read(file)
}

private fun writeTags(file: File, target: File, tags: Tags) = when {
    isFlac(file) -> Flac.write(file, target, tags)
    isMp4(file) -> Mp4Tags.write(file, target, tags)
    else -> Id3.write(file, target, tags)
}

/** The new file takes the old name; the untouched original goes to the trash. */
private fun saveTags(file: File, tags: Tags) {
    val folder = file.parentFile ?: throw IOException("No folder")
    val temporary = FileOps.uniqueTarget(folder, ".${file.name}.tmp")
    writeTags(file, temporary, tags)
    try {
        Trash(File(android.os.Environment.getExternalStorageDirectory(), TRASH_DIR)).put(file)
        if (!temporary.renameTo(file)) throw IOException("Cannot replace file")
    } finally {
        // If the original is gone but the rename failed, the temporary file is kept, never deleted.
        if (file.exists()) temporary.delete()
    }
}

@Composable
fun TagEditorDialog(file: File, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val original = remember(file) { runCatching { readTags(file) }.getOrNull() }
    if (original == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text(stringResource(R.string.tags_unsupported)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
        )
        return
    }
    val values = remember(file) {
        mutableStateListOf(original.title, original.artist, original.album, original.year, original.genre, original.track)
    }
    var cover by remember { mutableStateOf<ByteArray?>(null) }
    var saving by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            cover = coverFrom(context, uri)
            if (cover == null) toast(context, R.string.op_failed)
        }
    }
    val labels = listOf(R.string.tag_title, R.string.tag_artist, R.string.tag_album, R.string.tag_year, R.string.tag_genre, R.string.tag_track)

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.edit_tags)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { index, label ->
                    OutlinedTextField(
                        value = values[index],
                        onValueChange = { values[index] = it },
                        label = { Text(stringResource(label)) },
                        singleLine = true,
                    )
                }
                TextButton(onClick = {
                    pick.launch("image/*")
                }) {
                    Text(stringResource(if (cover == null) R.string.choose_cover else R.string.cover_chosen))
                }
                Text(stringResource(R.string.tag_backup_note), style = MaterialTheme.typography.bodySmall)
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    val tags = Tags(values[0], values[1], values[2], values[3], values[4], values[5], cover)
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { saveTags(file, tags) }.isSuccess }
                        saving = false
                        if (ok) {
                            MediaScannerConnection.scanFile(context, arrayOf(file.path), null) { _, _ -> }
                            toast(context, R.string.saved)
                            delay(800)
                            onSaved()
                        } else {
                            toast(context, R.string.op_failed)
                        }
                    }
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
