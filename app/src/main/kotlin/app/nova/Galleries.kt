@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.nova

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nova.core.common.Trash
import app.nova.core.design.NeuCard
import app.nova.core.design.Radius
import app.nova.core.design.Space
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Order(val label: Int) { DATE(R.string.sort_date), NAME(R.string.sort_name), SIZE(R.string.sort_size) }

private const val WEEK = 7L * 24 * 3_600_000

private fun List<MediaEntry>.ordered(order: Order) = when (order) {
    Order.DATE -> sortedByDescending { it.modifiedMillis }
    Order.NAME -> sortedBy { it.title.lowercase() }
    Order.SIZE -> sortedByDescending { it.sizeBytes }
}

private fun Set<File>.toggled(file: File) = if (file in this) this - file else this + file

@Composable
private fun SortButton(order: Order, onPick: (Order) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Glyph(R.drawable.ic_sort, modifier = Modifier.padding(end = Space.s))
            Text(stringResource(order.label))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Order.entries.forEach {
                DropdownMenuItem(
                    text = { Text(stringResource(it.label)) },
                    onClick = {
                        onPick(it)
                        open = false
                    },
                )
            }
        }
    }
}

/** Actions for the current selection. Deleting moves to trash after confirmation. */
@Composable
private fun SelectionBar(
    selected: Set<File>,
    trash: Trash,
    onClear: () -> Unit,
    onChanged: () -> Unit,
    onEdit: ((File) -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites = rememberFavorites()
    var confirm by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<File?>(null) }
    BackHandler(onBack = onClear)
    NeuCard(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), padding = Space.xs) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_close, stringResource(R.string.cancel), onClick = onClear)
            Text("${selected.size}")
            LabeledAction(R.drawable.ic_share, stringResource(R.string.share)) {
                if (!shareFiles(context, selected.toList())) toast(context, R.string.op_failed)
            }
            LabeledAction(R.drawable.ic_trash, stringResource(R.string.delete)) { confirm = true }
            if (onEdit != null && selected.size == 1) {
                LabeledAction(R.drawable.ic_edit, stringResource(R.string.edit)) {
                    val file = selected.first()
                    onClear()
                    onEdit(file)
                }
            }
            MoreMenu(
                buildList {
                    add(stringResource(R.string.favorite_short) to { favorites.toggle(selected) })
                    if (selected.size == 1) add(stringResource(R.string.details) to { details = selected.first() })
                },
            )
        }
    }
    details?.let { DetailsDialog(it) { details = null } }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.trash_confirm, selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val files = selected.toList()
                    scope.launch {
                        val failures = withContext(Dispatchers.IO) { files.count { runCatching { trash.put(it) }.isFailure } }
                        if (failures > 0) toast(context, R.string.op_failed)
                        onClear()
                        onChanged()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SelectedMark() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        Glyph(R.drawable.ic_check, tint = Color.White, modifier = Modifier.size(32.dp))
    }
}

/** All, albums, favorites and recent; the grid adapts to the width of the screen. */
@Composable
fun PhotosScreen(
    modifier: Modifier,
    photos: List<MediaEntry>,
    videos: List<MediaEntry>,
    trash: Trash,
    onChanged: () -> Unit,
    onView: (List<File>, Int) -> Unit,
    onEdit: (File) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var albumPath by rememberSaveable { mutableStateOf<String?>(null) }
    var zoom by rememberSaveable { mutableStateOf(1) }
    var order by rememberSaveable { mutableStateOf(Order.DATE) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<File>()) }
    val favorites = rememberFavorites()
    val cell = listOf(76, 96, 128, 180)[zoom]

    val albums = remember(photos) { photos.groupBy { it.file.parent.orEmpty() }.toList() }
    val since = remember(photos) { System.currentTimeMillis() - WEEK }
    val shown = remember(photos, tab, albumPath, order, query, favorites.paths) {
        val base = when {
            albumPath != null -> photos.filter { it.file.parent == albumPath }
            tab == 2 -> photos.filter { it.file.path in favorites.paths }
            tab == 3 -> photos.filter { it.modifiedMillis >= since }
            else -> photos
        }
        base.filter { it.file.name.contains(query.trim(), ignoreCase = true) }.ordered(order)
    }
    BackHandler(enabled = albumPath != null) { albumPath = null }

    Column(modifier) {
        PageHeader(
            R.drawable.ic_image,
            kindOf("jpg", false).color,
            albumPath?.let { File(it).name } ?: stringResource(R.string.gallery),
            stringResource(R.string.item_count, shown.size),
        ) {
            RoundButton(R.drawable.ic_search, stringResource(R.string.search), searching) {
                searching = !searching
                query = ""
            }
            RoundButton(R.drawable.ic_grid, stringResource(R.string.columns)) { zoom = (zoom + 1) % 4 }
        }
        if (searching) SearchField(query, { query = it }, stringResource(R.string.search))
        PillTabs(
            listOf(
                R.drawable.ic_image to stringResource(R.string.all),
                R.drawable.ic_folder to stringResource(R.string.albums),
                R.drawable.ic_star to stringResource(R.string.cat_favorites),
                R.drawable.ic_timer to stringResource(R.string.recent_files),
            ),
            tab,
        ) {
            tab = it
            albumPath = null
            selected = emptySet()
        }
        Box(Modifier.weight(1f)) {
            if (tab == 1 && albumPath == null) {
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(Space.l),
                    horizontalArrangement = Arrangement.spacedBy(Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    items(albums, key = { it.first }) { (path, entries) ->
                        AlbumCard(path, entries, Modifier.fillMaxWidth()) { albumPath = path }
                    }
                }
            } else {
                val locale = LocalContext.current.resources.configuration.locales[0]
                val groups = remember(shown, locale, order) {
                    if (order == Order.DATE) {
                        val format = DateFormat.getDateInstance(DateFormat.LONG, locale)
                        shown.groupBy { format.format(Date(it.modifiedMillis)) }.toList()
                    } else {
                        listOf("" to shown)
                    }
                }
                val files = remember(shown) { shown.map { it.file } }
                LazyVerticalGrid(
                    GridCells.Adaptive(cell.dp),
                    contentPadding = PaddingValues(horizontal = Space.s, vertical = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    if (tab == 0 && albumPath == null && query.isBlank()) {
                        item(key = "overview", span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.padding(horizontal = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                                val recentPhotos = photos.filter { it.modifiedMillis >= since }
                                val recentVideos = videos.count { it.modifiedMillis >= since }
                                recentPhotos.maxByOrNull { it.modifiedMillis }?.let { newest ->
                                    FileRow(
                                        newest.file,
                                        stringResource(R.string.last_week),
                                        stringResource(R.string.photo_video_count, recentPhotos.size, recentVideos),
                                        onClick = { tab = 3 },
                                    ) { Glyph(R.drawable.ic_chevron) }
                                }
                                SectionHeader(stringResource(R.string.albums), stringResource(R.string.see_all)) { tab = 1 }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                                    items(albums.take(12), key = { it.first }) { (path, entries) ->
                                        AlbumCard(path, entries, Modifier.width(128.dp)) { albumPath = path }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "sort", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.cat_images),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            SortButton(order) { order = it }
                        }
                    }
                    if (shown.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            Text(stringResource(R.string.empty), Modifier.padding(Space.xl))
                        }
                    }
                    groups.forEach { (day, entries) ->
                        if (day.isNotEmpty()) {
                            item(key = "day:$day", span = { GridItemSpan(maxLineSpan) }) {
                                Text(day, Modifier.padding(Space.s), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        items(entries, key = { it.file.path }) { entry ->
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedCornerShape(Radius.small)).combinedClickable(
                                    onLongClick = { selected = selected.toggled(entry.file) },
                                    onClick = {
                                        if (selected.isEmpty()) {
                                            onView(files, files.indexOf(entry.file))
                                        } else {
                                            selected = selected.toggled(entry.file)
                                        }
                                    },
                                ),
                            ) {
                                Thumbnail(entry.file, Modifier.fillMaxSize(), if (zoom >= 2) 384 else 192)
                                if (entry.file in selected) SelectedMark()
                            }
                        }
                    }
                }
            }
        }
        if (selected.isNotEmpty()) SelectionBar(selected, trash, { selected = emptySet() }, onChanged, onEdit)
    }
}

@Composable
private fun AlbumCard(path: String, entries: List<MediaEntry>, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(Radius.medium)).clickable(onClick = onClick)) {
        Thumbnail(entries.first().file, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radius.medium)), 384)
        Text(File(path).name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${entries.size}", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun VideosScreen(
    modifier: Modifier,
    videos: List<MediaEntry>,
    trash: Trash,
    onChanged: () -> Unit,
    onPlay: (File) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var order by rememberSaveable { mutableStateOf(Order.DATE) }
    var layout by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<File>()) }
    var details by remember { mutableStateOf<MediaEntry?>(null) }
    var trimming by remember { mutableStateOf<MediaEntry?>(null) }
    var editing by remember { mutableStateOf<MediaEntry?>(null) }
    val context = LocalContext.current
    val favorites = rememberFavorites()
    val shown = remember(videos, tab, order, query, favorites.paths) {
        val base = when (tab) {
            1 -> videos.filter { it.file.path in favorites.paths }
            2 -> {
                val byPath = videos.associateBy { it.file.path }
                History.get(context, "video").mapNotNull { byPath[it] }
            }
            else -> videos
        }
        base.filter { it.title.contains(query.trim(), ignoreCase = true) }
            .let { if (tab == 2) it else it.ordered(order) }
    }
    // Large cards, medium grid, small grid. The number of columns follows the screen width.
    val cell = listOf(300, 164, 110)[layout]

    Column(modifier) {
        PageHeader(
            R.drawable.ic_video,
            kindOf("mp4", false).color,
            stringResource(R.string.cat_videos),
            stringResource(R.string.item_count, shown.size),
        ) {
            SortButton(order) { order = it }
            RoundButton(R.drawable.ic_grid, stringResource(R.string.columns)) { layout = (layout + 1) % 3 }
        }
        SearchField(query, { query = it }, stringResource(R.string.search))
        PillTabs(
            listOf(
                R.drawable.ic_video to stringResource(R.string.all),
                R.drawable.ic_star to stringResource(R.string.cat_favorites),
                R.drawable.ic_timer to stringResource(R.string.recently_played),
            ),
            tab,
        ) { tab = it }
        Box(Modifier.weight(1f)) {
            if (shown.isEmpty()) Text(stringResource(R.string.empty), Modifier.padding(Space.xl))
            LazyVerticalGrid(
                GridCells.Adaptive(cell.dp),
                contentPadding = PaddingValues(Space.m),
                horizontalArrangement = Arrangement.spacedBy(Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                items(shown, key = { it.file.path }) { video ->
                    Column(
                        Modifier.combinedClickable(
                            onLongClick = { selected = selected.toggled(video.file) },
                            onClick = {
                                if (selected.isEmpty()) {
                                    details = video
                                } else {
                                    selected = selected.toggled(video.file)
                                }
                                Unit
                            },
                        ),
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(Radius.medium))) {
                            Thumbnail(video.file, Modifier.fillMaxSize(), if (layout == 0) 768 else 384)
                            Text(
                                durationText(video.durationMillis),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(Space.s)
                                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                            if (video.file in selected) SelectedMark()
                        }
                        Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (layout < 2) {
                            val resolution = if (video.height > 0) "${video.width}×${video.height} · " else ""
                            Text(
                                "$resolution${sizeText(video.sizeBytes)} · ${dateText(video.modifiedMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
        if (selected.isNotEmpty()) SelectionBar(selected, trash, { selected = emptySet() }, onChanged, null)
    }

    details?.let { video ->
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Thumbnail(video.file, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(Radius.medium)), 768)
                    Text("${durationText(video.durationMillis)} · ${video.width}×${video.height} · ${sizeText(video.sizeBytes)}")
                    Text(dateText(video.modifiedMillis))
                    Text(video.file.path, style = MaterialTheme.typography.labelSmall)
                    val favorite = video.file.path in favorites.paths
                    TextButton(onClick = { favorites.toggle(listOf(video.file)) }) {
                        Text(stringResource(if (favorite) R.string.unfavorite else R.string.favorite_short))
                    }
                    TextButton(onClick = {
                        details = null
                        trimming = video
                    }) { Text(stringResource(R.string.trim)) }
                    TextButton(onClick = {
                        details = null
                        editing = video
                    }) { Text(stringResource(R.string.edit_video)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    details = null
                    onPlay(video.file)
                }) { Text(stringResource(R.string.play)) }
            },
            dismissButton = { TextButton(onClick = { details = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    trimming?.let { video ->
        TrimDialog(video.file, video.durationMillis, { trimming = null }) {
            trimming = null
            onChanged()
        }
    }
    editing?.let { video ->
        VideoEditorDialog(video, videos, { editing = null }) {
            editing = null
            onChanged()
        }
    }
}
