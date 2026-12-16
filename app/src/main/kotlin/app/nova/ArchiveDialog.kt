package app.nova

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.nova.core.common.Archives
import app.nova.core.common.FileOps
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Chooses a folder on the shared storage, optionally creating one. */
@Composable
fun FolderPicker(start: File, onDismiss: () -> Unit, onChosen: (File) -> Unit) {
    val context = LocalContext.current
    val root = remember { android.os.Environment.getExternalStorageDirectory() }
    var folder by remember { mutableStateOf(start.takeIf { it.isDirectory } ?: root) }
    var name by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val children = remember(folder, version) {
        folder.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(folder.name.takeIf { folder != root } ?: stringResource(R.string.internal_storage)) },
        text = {
            Column {
                if (folder != root) {
                    TextButton(onClick = { folder = folder.parentFile ?: root }) { Text(stringResource(R.string.back)) }
                }
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(children, key = { it.path }) { child ->
                        Text(child.name, Modifier.fillMaxWidth().clickable { folder = child }.padding(vertical = 12.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.new_folder)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = FileOps.isValidName(name.trim()),
                        onClick = {
                            runCatching { FileOps.createFolder(folder, name.trim()) }
                                .onSuccess {
                                    folder = File(folder, name.trim())
                                    name = ""
                                    version++
                                }
                                .onFailure { toast(context, R.string.op_failed) }
                        },
                    ) { Text(stringResource(R.string.ok)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onChosen(folder) }) { Text(stringResource(R.string.choose_here)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Shows what an archive holds and extracts all or the ticked entries into a chosen folder. */
@Composable
fun ArchiveDialog(archive: File, destination: File, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    // The password is only tried when the person presses the unlock button.
    var password by remember { mutableStateOf("") }
    val info by produceState<Result<Archives.Info>?>(null, archive, password) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { ArchiveKit.info(archive, password) } }
    }
    var parent by remember { mutableStateOf(destination) }
    var name by remember { mutableStateOf(Archives.baseName(archive)) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var choosing by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf<AtomicBoolean?>(null) }
    var progress by remember { mutableStateOf(0f) }
    // Leaving the screen stops the extraction, which then removes its partial folder.
    DisposableEffect(Unit) { onDispose { running?.set(true) } }

    if (choosing) {
        FolderPicker(parent, { choosing = false }) {
            parent = it
            choosing = false
        }
        return
    }
    val result = info?.getOrNull()
    AlertDialog(
        onDismissRequest = { if (running == null) onDismiss() },
        title = { Text(archive.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    info == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    result == null -> Text(stringResource(R.string.open_failed))
                    else -> {
                        Text(
                            stringResource(
                                R.string.archive_summary,
                                result.files,
                                result.folders,
                                sizeText(archive.length()),
                                sizeText(result.totalBytes),
                            ),
                        )
                        if (result.encrypted) {
                            Text(stringResource(if (password.isEmpty()) R.string.archive_encrypted else R.string.wrong_password), color = MaterialTheme.colorScheme.error)
                            OutlinedTextField(
                                value = typed,
                                onValueChange = { typed = it },
                                label = { Text(stringResource(R.string.password)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                            )
                            TextButton(enabled = typed.isNotEmpty(), onClick = { password = typed }) {
                                Text(stringResource(R.string.unlock))
                            }
                        }
                        LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(result.entries) { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = entry.name in selected,
                                        onCheckedChange = { selected = if (it) selected + entry.name else selected - entry.name },
                                        enabled = running == null,
                                    )
                                    val size = if (entry.directory || entry.size == 0L) "" else "  " + sizeText(entry.size)
                                    Text(entry.name + size, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(stringResource(R.string.folder_name)) },
                            singleLine = true,
                            enabled = running == null,
                        )
                        TextButton(onClick = { choosing = true }, enabled = running == null) {
                            Text(stringResource(R.string.extract_to, parent.name))
                        }
                        if (running != null) {
                            if (result.totalBytes > 0) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = running == null && result != null && !result.encrypted && FileOps.isValidName(name.trim()),
                onClick = {
                    val cancelled = AtomicBoolean(false)
                    running = cancelled
                    progress = 0f
                    val total = result?.totalBytes?.coerceAtLeast(1) ?: 1
                    val picked = selected.takeIf { it.isNotEmpty() }
                    var failure = ""
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            var done = 0L
                            runCatching {
                                ArchiveKit.extract(archive, parent, name.trim(), picked, password) {
                                    val before = done * 100 / total
                                    done += it
                                    if (done * 100 / total != before) progress = (done.toFloat() / total).coerceAtMost(1f)
                                    !cancelled.get()
                                }
                            }.also { failure = it.exceptionOrNull()?.message.orEmpty() }.isSuccess
                        }
                        running = null
                        if (ok) {
                            toast(context, R.string.saved)
                            onDone()
                        } else if (!cancelled.get()) {
                            toast(context, if (failure.contains("assword", ignoreCase = true)) R.string.wrong_password else R.string.op_failed)
                        }
                    }
                },
            ) { Text(stringResource(if (selected.isEmpty()) R.string.extract else R.string.extract_selected)) }
        },
        dismissButton = {
            TextButton(onClick = { running?.set(true) ?: onDismiss() }) { Text(stringResource(R.string.cancel)) }
        },
    )
}
