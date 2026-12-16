package app.nova

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nova.core.common.FileOps
import app.nova.core.common.SortKey
import app.nova.core.common.Trash
import app.nova.core.common.Zips
import app.nova.core.design.LocalNovaTokens
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Listing {
    data object Loading : Listing
    data class Ready(val items: List<Item>?) : Listing
}

private data class Clip(val files: List<File>, val move: Boolean)

private sealed interface Dialog {
    data object NewFolder : Dialog
    data object NewFile : Dialog
    data class Compress(val files: List<File>, val directory: File) : Dialog
    data class Rename(val file: File) : Dialog
    data class Delete(val files: List<File>) : Dialog
    data class Protect(val files: List<File>, val vault: Vault) : Dialog
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(
    modifier: Modifier,
    start: File,
    category: Category?,
    title: String,
    resumeCount: Int,
    trash: Trash,
    onImages: (List<File>, Int) -> Unit,
    onVideo: (File) -> Unit,
    onAudio: (List<File>, Int) -> Unit,
    onPdf: (File) -> Unit,
    onArchive: (File) -> Unit,
    startGrid: Boolean = category == Category.IMAGES,
    onExit: () -> Unit,
) {
    var folder by remember { mutableStateOf(start) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(if (category == Category.LARGE) SortKey.SIZE else SortKey.NAME) }
    var ascending by remember { mutableStateOf(category != Category.LARGE) }
    var selected by remember { mutableStateOf(emptySet<File>()) }
    var clip by remember { mutableStateOf<Clip?>(null) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var busy by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    var listing by remember { mutableStateOf<Listing>(Listing.Loading) }

    val context = LocalContext.current
    var hidden by remember { mutableStateOf(Display.hidden(context)) }
    var view by remember { mutableIntStateOf(if (startGrid) 1 else Display.view(context)) }
    val grid = view == 1 || view == 3
    val large = view == 3
    var details by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("paths", emptySet()).orEmpty().toSet()) }
    val color = LocalNovaTokens.current.onBackground
    val failed = stringResource(R.string.op_failed)
    val cannotOpen = stringResource(R.string.open_failed)
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    LaunchedEffect(folder, query, sort, ascending, hidden, version, resumeCount, favorites, Transfers.finished) {
        listing = Listing.Loading
        val opened = History.get(context, "opened").withIndex().associate { it.value to it.index }
        listing = Listing.Ready(loadItems(folder, category, query, hidden, sort, ascending, favorites, opened))
    }

    fun run(files: List<File>, action: (File) -> Unit) {
        busy = true
        selected = emptySet()
        scope.launch {
            val failures = withContext(Dispatchers.IO) { files.count { runCatching { action(it) }.isFailure } }
            busy = false
            version++
            if (failures > 0) toast(failed)
        }
    }

    fun goBack() {
        when {
            busy -> Unit
            selected.isNotEmpty() -> selected = emptySet()
            folder != start -> {
                folder = folder.parentFile ?: start
                query = ""
            }
            else -> onExit()
        }
    }
    BackHandler { goBack() }

    fun toggle(file: File) {
        selected = if (file in selected) selected - file else selected + file
    }

    fun open(file: File) {
        History.add(context, "opened", file.path, 200)
        val siblings = (listing as? Listing.Ready)?.items.orEmpty().filter { !it.entry.isDirectory }.map { it.file }
        fun sameType(type: Category) = siblings.filter { it.extension.lowercase() in type.extensions }
        when (file.extension.lowercase()) {
            in Category.IMAGES.extensions -> sameType(Category.IMAGES).let { onImages(it, it.indexOf(file).coerceAtLeast(0)) }
            in Category.VIDEOS.extensions -> onVideo(file)
            in Category.MUSIC.extensions -> sameType(Category.MUSIC).let { onAudio(it, it.indexOf(file).coerceAtLeast(0)) }
            "pdf" -> onPdf(file)
            else -> if (ArchiveKit.supports(file)) {
                onArchive(file)
            } else if (!openFile(context, file)) {
                toast(cannotOpen)
            }
        }
    }

    Column(modifier.padding(horizontal = 16.dp)) {
        ScreenHeader(if (folder == start) title else folder.name, { goBack() }) {
            IconAction(if (view == 0) R.drawable.ic_list else R.drawable.ic_grid, stringResource(viewLabels[view])) {
                view = (view + 1) % 4
                Display.setView(context, view)
            }
            if (category == null && selected.isEmpty()) {
                IconAction(R.drawable.ic_folder_add, stringResource(R.string.new_folder), enabled = !busy) {
                    dialog = Dialog.NewFolder
                }
                IconAction(R.drawable.ic_file, stringResource(R.string.new_file), enabled = !busy) {
                    dialog = Dialog.NewFile
                }
            }
        }
        if (category == null && folder != start) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                val chain = generateSequence(folder) { if (it == start) null else it.parentFile }.toList().reversed()
                chain.forEachIndexed { index, part ->
                    if (index > 0) Glyph(R.drawable.ic_chevron)
                    TextButton(onClick = {
                        folder = part
                        query = ""
                        selected = emptySet()
                    }) { Text(if (part == start) title else part.name, maxLines = 1) }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                selected = emptySet()
            },
            label = { Text(stringResource(R.string.search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                SortKey.NAME to R.string.sort_name,
                SortKey.SIZE to R.string.sort_size,
                SortKey.DATE to R.string.sort_date,
                SortKey.TYPE to R.string.sort_type,
                SortKey.OPENED to R.string.sort_opened,
            ).forEach { (key, label) ->
                val active = key == sort
                FilterChip(
                    selected = active,
                    onClick = { if (active) ascending = !ascending else sort = key },
                    label = { Text(stringResource(label) + if (active) (if (ascending) " ↑" else " ↓") else "") },
                )
            }
            FilterChip(
                selected = hidden,
                onClick = { hidden = !hidden },
                label = { Text(stringResource(R.string.hidden)) },
            )
        }

        if (selected.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.selected, selected.size), color = color, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    selected = (listing as? Listing.Ready)?.items.orEmpty().map { it.file }.toSet()
                }) { Text(stringResource(R.string.select_all)) }
                TextButton(onClick = { selected = emptySet() }) { Text(stringResource(R.string.cancel)) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                LabeledAction(R.drawable.ic_copy, stringResource(R.string.copy)) { clip = Clip(selected.toList(), false); selected = emptySet() }
                LabeledAction(R.drawable.ic_move, stringResource(R.string.move)) { clip = Clip(selected.toList(), true); selected = emptySet() }
                if (selected.size == 1) {
                    LabeledAction(R.drawable.ic_edit, stringResource(R.string.rename)) { dialog = Dialog.Rename(selected.first()) }
                }
                if (selected.size == 1) {
                    LabeledAction(R.drawable.ic_info, stringResource(R.string.details)) { details = selected.first() }
                }
                LabeledAction(R.drawable.ic_trash, stringResource(R.string.delete)) { dialog = Dialog.Delete(selected.toList()) }
                LabeledAction(R.drawable.ic_archive, stringResource(R.string.compress)) {
                    val targets = selected.toList()
                    val directory = folder.takeIf { category == null && query.isBlank() } ?: targets[0].parentFile ?: start
                    dialog = Dialog.Compress(targets, directory)
                }
                LabeledAction(R.drawable.ic_star, stringResource(R.string.favorite_short)) {
                    val paths = selected.map { it.path }.toSet()
                    favorites = if (favorites.containsAll(paths)) favorites - paths else favorites + paths
                    prefs.edit().putStringSet("paths", favorites).apply()
                    selected = emptySet()
                }
                if (selected.none { it.isDirectory }) {
                    LabeledAction(R.drawable.ic_lock, stringResource(R.string.to_vault)) {
                        val vault = Vault(context)
                        dialog = Dialog.Protect(selected.toList(), vault)
                    }
                    LabeledAction(R.drawable.ic_share, stringResource(R.string.share)) { if (!shareFiles(context, selected.toList())) toast(failed) }
                }
            }
        }

        clip?.let { pending ->
            Row {
                if (category == null && query.isBlank()) {
                    TextButton(
                        enabled = !busy && Transfers.progress == null,
                        onClick = {
                            val target = folder
                            clip = null
                            Transfers.start(context, pending.files, target, pending.move)
                        },
                    ) { Text("${stringResource(R.string.paste)} (${pending.files.size})") }
                }
                TextButton(onClick = { clip = null }) { Text(stringResource(R.string.cancel)) }
            }
        }

        val amount = Transfers.progress
        if (amount != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(progress = { amount }, modifier = Modifier.weight(1f))
                Text(" ${(amount * 100).toInt()}% ", color = color)
                TextButton(onClick = { Transfers.cancel() }) { Text(stringResource(R.string.cancel)) }
            }
        } else if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        when (val current = listing) {
            Listing.Loading -> Text(stringResource(R.string.loading), color = color)
            is Listing.Ready -> {
                val items = current.items
                if (items == null) {
                    Text(stringResource(R.string.storage_error), color = color)
                } else if (items.isEmpty()) {
                    Text(stringResource(R.string.empty), color = color)
                } else {
                    LazyVerticalGrid(GridCells.Adaptive(if (large) 168.dp else if (grid) 108.dp else 320.dp), Modifier.weight(1f)) {
                        items(items, key = { it.file.path }) { item ->
                            val isSelected = item.file in selected
                            val locale = context.resources.configuration.locales[0]
                            val date = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
                                .format(Date(item.entry.modifiedMillis))
                            val rowModifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                                        } else {
                                            LocalNovaTokens.current.background
                                        },
                                    )
                                    .combinedClickable(
                                        enabled = !busy,
                                        onLongClick = { toggle(item.file) },
                                        onClick = {
                                            when {
                                                selected.isNotEmpty() -> toggle(item.file)
                                                item.entry.isDirectory && category == null -> {
                                                    folder = item.file
                                                    query = ""
                                                }
                                                else -> open(item.file)
                                            }
                                        },
                                    )
                                    .padding(vertical = if (view == 2) 4.dp else 12.dp, horizontal = 8.dp)
                            val info = if (item.entry.isDirectory) date else "${sizeText(item.entry.sizeBytes)} · $date"
                            if (grid) {
                                Column(rowModifier, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Thumbnail(
                                        item.file,
                                        Modifier.size(if (large) 156.dp else 96.dp).clip(RoundedCornerShape(20.dp)),
                                        directory = item.entry.isDirectory,
                                    )
                                    Text(item.entry.name, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                Row(
                                    rowModifier,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Thumbnail(
                                        item.file,
                                        Modifier.size(if (view == 2) 36.dp else 56.dp).clip(RoundedCornerShape(if (view == 2) 10.dp else 16.dp)),
                                        directory = item.entry.isDirectory,
                                    )
                                    Column {
                                        Text(item.entry.name, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (view != 2) {
                                            Text(
                                                info,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = color.copy(alpha = 0.7f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    details?.let { DetailsDialog(it) { details = null } }

    when (val current = dialog) {
        null -> Unit
        is Dialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = { Text(stringResource(R.string.trash_confirm, current.files.size)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    run(current.files) { trash.put(it) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
        is Dialog.Compress -> CompressDialog(current.files[0].nameWithoutExtension, { dialog = null }) { name, level, sevenZip, password ->
            dialog = null
            run(listOf(current.directory)) {
                if (sevenZip) ArchiveKit.create7z(current.files, it, "$name.7z", level) else ArchiveKit.createZip(current.files, it, "$name.zip", level, password)
            }
        }
        is Dialog.NewFile -> NameDialog(stringResource(R.string.new_file), ".txt", { dialog = null }) { name ->
            dialog = null
            run(listOf(folder)) { FileOps.createFile(it, name) }
        }
        is Dialog.Protect -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = { Text(stringResource(R.string.vault_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    run(current.files) { current.vault.add(it) }
                }) { Text(stringResource(R.string.to_vault)) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
        is Dialog.NewFolder -> NameDialog(stringResource(R.string.new_folder), "", { dialog = null }) { name ->
            dialog = null
            val target = folder
            run(listOf(target)) { FileOps.createFolder(it, name) }
        }
        is Dialog.Rename -> NameDialog(stringResource(R.string.rename), current.file.name, { dialog = null }) { name ->
            dialog = null
            if (name != current.file.name) run(listOf(current.file)) { FileOps.rename(it, name) }
        }
    }
}

@Composable
private fun CompressDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String, Int, Boolean, String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    // Deflate levels: store only, normal, smallest.
    var level by remember { mutableIntStateOf(-1) }
    var sevenZip by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compress)) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, suffix = { Text(if (sevenZip) ".7z" else ".zip") })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !sevenZip, onClick = { sevenZip = false }, label = { Text("ZIP") })
                    FilterChip(selected = sevenZip, onClick = { sevenZip = true }, label = { Text("7Z") })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to R.string.level_store, -1 to R.string.level_normal, 9 to R.string.level_best).forEach { (value, label) ->
                        FilterChip(selected = level == value, onClick = { level = value }, label = { Text(stringResource(label)) })
                    }
                }
                if (!sevenZip) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.password_optional)) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), level, sevenZip, password) }, enabled = FileOps.isValidName(name.trim())) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = FileOps.isValidName(name.trim())) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
