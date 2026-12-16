package app.nova

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.platform.LocalConfiguration
import app.nova.core.design.NeuCard
import app.nova.core.design.Radius
import app.nova.core.design.Space
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.nova.core.common.Lrc
import app.nova.core.design.LocalNovaTokens
import java.io.File
import kotlinx.coroutines.delay

@Composable
fun rememberController(): MediaController? {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlayerService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { if (!future.isCancelled) controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            controller = null
            MediaController.releaseFuture(future)
        }
    }
    return controller
}

fun playQueue(player: Player, files: List<File>, start: Int) {
    val items = files.map {
        MediaItem.Builder()
            .setMediaId(it.path)
            .setUri(Uri.fromFile(it))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(it.nameWithoutExtension).build())
            .build()
    }
    player.setMediaItems(items, start, 0L)
    player.prepare()
    player.play()
}

/** Re-reads the player twice a second so progress and state stay current. */
@Composable
private fun rememberTick(player: Player): Int {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(player) {
        while (true) {
            tick++
            delay(500)
        }
    }
    return tick
}

private const val SONGS = 0
private const val ARTISTS = 1
private const val ALBUMS = 2
private const val FAVORITES = 3
private const val PLAYLISTS = 4
private const val GENRES = 5

/** Playlists are newline-separated file paths kept on this device. */
class Playlists(private val context: Context) {
    /** A chosen picture, stored privately. The name is encoded so any playlist name is a safe file name. */
    fun cover(name: String): File =
        File(context.filesDir, "cover-" + name.toByteArray().joinToString("") { "%02x".format(it) }.take(200) + ".jpg")

    fun setCover(name: String, uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val bytes = input.readBytes()
            check(bytes.size < 15_000_000)
            cover(name).writeBytes(bytes)
        }
        version++
    }.isSuccess

    fun remove(name: String, file: File) = put(name, paths(name) - file.path)

    /** Swaps a song with its neighbour among the songs that are currently available. */
    fun move(name: String, file: File, step: Int) {
        val visible = files(name).map { it.path }
        val other = visible.getOrNull(visible.indexOf(file.path) + step) ?: return
        val all = paths(name).toMutableList()
        val a = all.indexOf(file.path)
        val b = all.indexOf(other)
        if (a < 0 || b < 0) return
        all[a] = other
        all[b] = file.path
        put(name, all)
    }

    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    var version by mutableIntStateOf(0)
        private set

    fun names(): List<String> = prefs.all.keys.sorted()

    private fun paths(name: String): List<String> = prefs.getString(name, "").orEmpty().split("\n").filter { it.isNotEmpty() }

    fun files(name: String): List<File> = paths(name).map(::File).filter { it.isFile }

    private fun put(name: String, paths: List<String>) {
        prefs.edit().putString(name, paths.distinct().joinToString("\n")).apply()
        version++
    }

    fun add(name: String, file: File) = put(name, paths(name) + file.path)

    fun create(paths: List<String>) {
        var number = 1
        while (prefs.contains("Playlist $number")) number++
        put("Playlist $number", paths)
    }

    fun rename(old: String, new: String): Boolean {
        if (new.isBlank() || prefs.contains(new)) return false
        prefs.edit().putString(new, prefs.getString(old, "")).remove(old).apply()
        cover(old).takeIf { it.isFile }?.renameTo(cover(new))
        version++
        return true
    }

    fun delete(name: String) {
        prefs.edit().remove(name).apply()
        cover(name).delete()
        version++
    }
}

@Composable
fun rememberPlaylists(): Playlists {
    val context = LocalContext.current
    return remember { Playlists(context) }
}

@Composable
private fun EqualizerMenu(anchor: @Composable (() -> Unit) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    if (manual) EqualizerDialog { manual = false }
    Box {
        anchor { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.manual_eq)) },
                onClick = {
                    open = false
                    manual = true
                },
            )
            (listOf(stringResource(R.string.off)) + EqualizerHolder.presets()).forEachIndexed { index, name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        EqualizerHolder.choose(context, index - 1)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
fun MusicScreen(
    modifier: Modifier,
    songs: List<MediaEntry>,
    player: Player?,
    onChanged: () -> Unit,
    onSettings: () -> Unit,
) {
    var tagging by remember { mutableStateOf<File?>(null) }
    var tab by rememberSaveable { mutableStateOf(SONGS) }
    var query by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<File?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var covering by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val favorites = rememberFavorites()
    val playlists = rememberPlaylists()
    val unknown = stringResource(R.string.unknown)
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val name = covering
        if (uri != null && name != null && !playlists.setCover(name, uri)) toast(context, R.string.op_failed)
        covering = null
    }
    fun keyOf(song: MediaEntry) = when (tab) {
        ARTISTS -> song.artist
        GENRES -> song.genre
        else -> song.album
    }.ifBlank { unknown }
    val matching = remember(songs, query, byName) {
        songs.filter { "${it.title} ${it.artist} ${it.album}".contains(query.trim(), ignoreCase = true) }
            .let { list -> if (byName) list.sortedBy { it.title.lowercase() } else list }
    }
    val byPath = remember(songs) { songs.associateBy { it.file.path } }
    val playlistNames = remember(playlists.version) { playlists.names() }
    val shown = when {
        tab == FAVORITES -> matching.filter { it.file.path in favorites.paths }
        tab == PLAYLISTS -> group?.let { name -> playlists.files(name).mapNotNull { byPath[it.path] } }.orEmpty()
        (tab == ARTISTS || tab == ALBUMS || tab == GENRES) && group != null -> matching.filter { keyOf(it) == group }
        else -> matching
    }
    val current = player?.currentMediaItem?.mediaId
    val history = remember(songs, current) { History.get(context, "audio").mapNotNull { byPath[it] }.take(10) }
    val grouped = (tab == ARTISTS || tab == ALBUMS || tab == PLAYLISTS || tab == GENRES) && group == null
    BackHandler(enabled = group != null) { group = null }
    fun play(list: List<MediaEntry>, index: Int, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        player?.let {
            it.shuffleModeEnabled = shuffle
            playQueue(it, list.map { song -> song.file }, index)
        }
    }

    Centered(modifier) {
        PageHeader(
            R.drawable.ic_music,
            kindOf("mp3", false).color,
            group ?: stringResource(R.string.cat_music),
            stringResource(R.string.item_count, if (grouped) songs.size else shown.size),
        ) {
            EqualizerMenu { open -> RoundButton(R.drawable.ic_speed, "EQ", onClick = open) }
            RoundButton(R.drawable.ic_settings, stringResource(R.string.settings), onClick = onSettings)
        }
        SearchField(query, { query = it }, stringResource(R.string.search_music))
        val artistCount = remember(songs) { songs.map { it.artist }.distinct().size }
        val albumCount = remember(songs) { songs.map { it.album }.distinct().size }
        val genreCount = remember(songs) { songs.map { it.genre }.filter { it.isNotBlank() }.distinct().size }
        PillTabs(
            listOfNotNull(
                R.drawable.ic_music to "${stringResource(R.string.songs)} ${songs.size}",
                R.drawable.ic_info to "${stringResource(R.string.artists)} $artistCount",
                R.drawable.ic_image to "${stringResource(R.string.albums)} $albumCount",
                R.drawable.ic_star to "${stringResource(R.string.cat_favorites)} ${songs.count { it.file.path in favorites.paths }}",
                R.drawable.ic_list to "${stringResource(R.string.playlists)} ${playlistNames.size}",
                if (genreCount > 0) R.drawable.ic_music to "${stringResource(R.string.genres)} $genreCount" else null,
            ),
            tab,
        ) {
            tab = it
            group = null
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            if (tab == SONGS && query.isBlank() && history.isNotEmpty()) {
                item(key = "history") {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        SectionHeader(stringResource(R.string.recently_played))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            items(history, key = { it.file.path }) { song ->
                                Column(Modifier.width(128.dp).clickable { play(history, history.indexOf(song)) }) {
                                    Thumbnail(song.file, Modifier.size(128.dp).clip(RoundedCornerShape(Radius.medium)), 384)
                                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        song.artist.ifBlank { unknown },
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (tab == PLAYLISTS && group == null) {
                if (playlistNames.isEmpty()) item(key = "none") { Text(stringResource(R.string.no_playlists)) }
                items(playlistNames, key = { "list:$it" }) { name ->
                    val list = playlists.files(name).mapNotNull { byPath[it.path] }
                    NeuCard(Modifier.fillMaxWidth(), onClick = { group = name }, padding = Space.m, corner = Radius.medium) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val picture = playlists.cover(name)
                            if (picture.isFile) {
                                key(playlists.version) {
                                    Thumbnail(picture, Modifier.padding(end = Space.m).size(52.dp).clip(RoundedCornerShape(Radius.small)))
                                }
                            } else {
                                Glyph(R.drawable.ic_list, modifier = Modifier.padding(end = Space.m))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stringResource(R.string.item_count, list.size) + " · " + durationText(list.sumOf { it.durationMillis }),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            IconAction(R.drawable.ic_play, stringResource(R.string.play), enabled = list.isNotEmpty()) { play(list, 0) }
                            MoreMenu(
                                listOf(
                                    stringResource(R.string.rename) to { renaming = name },
                                    stringResource(R.string.choose_cover) to {
                                        covering = name
                                        pickCover.launch("image/*")
                                    },
                                    stringResource(R.string.delete) to { playlists.delete(name) },
                                ),
                            )
                        }
                    }
                }
            } else if (grouped) {
                val groups = matching.groupBy { keyOf(it) }.toList().sortedBy { it.first.lowercase() }
                items(groups, key = { "group:" + it.first }) { (name, list) ->
                    FileRow(list.first().file, name, stringResource(R.string.item_count, list.size), { group = name }) {
                        Glyph(R.drawable.ic_chevron)
                    }
                }
            } else {
                item(key = "actions") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = shown.isNotEmpty(), onClick = { play(shown, shown.indices.random(), true) }) {
                            Glyph(R.drawable.ic_shuffle, modifier = Modifier.padding(end = Space.s))
                            Text(stringResource(R.string.shuffle_all))
                        }
                        Spacer(Modifier.weight(1f))
                        IconAction(R.drawable.ic_sort, stringResource(R.string.sort_name), active = byName) { byName = !byName }
                    }
                }
                if (shown.isEmpty()) item(key = "empty") { Text(stringResource(R.string.empty)) }
                items(shown, key = { it.file.path }) { song ->
                    val line = listOf(song.artist.ifBlank { unknown }, song.album, durationText(song.durationMillis))
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    FileRow(song.file, song.title, line, { play(shown, shown.indexOf(song)) }) {
                        if (song.file.path == current) Glyph(R.drawable.ic_play, tint = MaterialTheme.colorScheme.primary)
                        val favorite = song.file.path in favorites.paths
                        MoreMenu(
                            buildList {
                                add(
                                    stringResource(if (favorite) R.string.unfavorite else R.string.favorite_short) to
                                        { favorites.toggle(listOf(song.file)) },
                                )
                                playlistNames.forEach { name ->
                                    add(stringResource(R.string.add_to, name) to { playlists.add(name, song.file) })
                                }
                                add(stringResource(R.string.new_playlist) to { playlists.create(listOf(song.file.path)) })
                                add(stringResource(R.string.details) to { details = song.file })
                                val list = group
                                if (tab == PLAYLISTS && list != null) {
                                    add(stringResource(R.string.layer_up) to { playlists.move(list, song.file, -1) })
                                    add(stringResource(R.string.layer_down) to { playlists.move(list, song.file, 1) })
                                    add(stringResource(R.string.remove_from_playlist) to { playlists.remove(list, song.file) })
                                }
                                if (song.file.extension.lowercase() in setOf("mp3", "flac", "m4a")) {
                                    add(stringResource(R.string.edit_tags) to { tagging = song.file })
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    details?.let { DetailsDialog(it) { details = null } }
    tagging?.let { file ->
        TagEditorDialog(file, { tagging = null }) {
            tagging = null
            onChanged()
        }
    }
    renaming?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (name != old && !playlists.rename(old, name.trim())) toast(context, R.string.op_failed)
                    renaming = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun MiniPlayer(player: Player, onExpand: () -> Unit) {
    val tick = rememberTick(player)
    if (tick < 0 || player.mediaItemCount == 0) return
    val path = player.currentMediaItem?.mediaId ?: return
    val duration = player.duration.coerceAtLeast(0)
    Column(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(12.dp, CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            .clickable(onClick = onExpand)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(File(path), Modifier.size(48.dp).clip(CircleShape))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artist = player.currentMediaItem?.mediaMetadata?.artist?.toString().orEmpty()
            if (artist.isNotBlank()) {
                Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        IconAction(if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play, stringResource(R.string.play)) {
            if (player.isPlaying) player.pause() else player.play()
        }
        IconAction(R.drawable.ic_next, stringResource(R.string.next)) { player.seekToNext() }
        IconAction(R.drawable.ic_close, stringResource(R.string.close)) {
            player.stop()
            player.clearMediaItems()
        }
    }
    LinearProgressIndicator(
        progress = { if (duration > 0) (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp).height(2.dp),
    )
    }
}

@Composable
fun NowPlaying(player: Player, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val tick = rememberTick(player)
    var dragging by remember { mutableStateOf<Float?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    val favorites = rememberFavorites()
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    // Keeps the cover small enough that the controls stay reachable on short or wide windows.
    val coverSize = if (landscape) configuration.screenHeightDp * 0.55f else minOf(configuration.screenWidthDp - 48, 420).toFloat()
    val sleepMinutes = if (tick >= 0) SleepTimer.minutes else 0
    val path = if (tick >= 0) player.currentMediaItem?.mediaId else null
    var lyricsVersion by remember { mutableIntStateOf(0) }
    var writing by remember { mutableStateOf(false) }
    val lyrics = remember(path, lyricsVersion) {
        path?.let { File(it.substringBeforeLast('.') + ".lrc") }
            ?.takeIf { it.isFile && it.length() < 500_000 }
            ?.let { runCatching { Lrc.parse(it.readText()) }.getOrNull() }
            .orEmpty()
    }
    val duration = player.duration.coerceAtLeast(0)
    val fraction = dragging ?: if (duration > 0) player.currentPosition.toFloat() / duration else 0f
    val accent = MaterialTheme.colorScheme.primary
    val scale by animateFloatAsState(if (player.isPlaying) 1f else 0.88f, label = "cover")

    Column(
        Modifier.fillMaxSize()
            .background(LocalNovaTokens.current.background)
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.18f), Color.Transparent)))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (landscape) (configuration.screenWidthDp / 6).dp else 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconAction(R.drawable.ic_close, stringResource(R.string.back), onClick = onClose)
            path?.let { current ->
                val favorite = current in favorites.paths
                IconAction(R.drawable.ic_star, stringResource(R.string.favorite_short), active = favorite) {
                    favorites.toggle(listOf(File(current)))
                }
            }
            PlaylistMenu(player)
        }
        Crossfade(path, label = "art") { current ->
            if (current != null) {
                Thumbnail(
                    File(current),
                    Modifier.size(coverSize.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .shadow(24.dp, RoundedCornerShape(32.dp), spotColor = accent)
                        .clip(RoundedCornerShape(32.dp)),
                    1024,
                )
            }
        }
        Text(
            player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
        )
        Text(player.mediaMetadata.artist?.toString().orEmpty(), style = MaterialTheme.typography.bodyMedium)
        if (showLyrics && lyrics.isNotEmpty()) Lyrics(lyrics, player.currentPosition) { player.seekTo(it) }
        Column {
            Slider(
                value = fraction.coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { player.seekTo((it * duration).toLong()) }
                    dragging = null
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(durationText(player.currentPosition), style = MaterialTheme.typography.labelSmall)
                Text("-" + durationText(duration - player.currentPosition), style = MaterialTheme.typography.labelSmall)
            }
        }
        Row(Modifier.fillMaxWidth().widthIn(max = 420.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            IconAction(R.drawable.ic_shuffle, stringResource(R.string.shuffle_all), active = player.shuffleModeEnabled) {
                player.shuffleModeEnabled = !player.shuffleModeEnabled
            }
            IconAction(R.drawable.ic_prev, stringResource(R.string.back)) { player.seekToPrevious() }
            val skip = LocalContext.current.getSharedPreferences("video", Context.MODE_PRIVATE).getInt("skip_seconds", 10)
            TextButton(onClick = { player.seekTo((player.currentPosition - skip * 1000L).coerceAtLeast(0)) }) { Text("-$skip") }
            Box(Modifier.clip(CircleShape).clickable { if (player.isPlaying) player.pause() else player.play() }) {
                IconTile(if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play, accent, 76.dp)
            }
            TextButton(onClick = { player.seekTo((player.currentPosition + skip * 1000L).coerceAtMost(player.duration.coerceAtLeast(0))) }) { Text("+$skip") }
            IconAction(R.drawable.ic_next, stringResource(R.string.next)) { player.seekToNext() }
            IconAction(
                if (player.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                stringResource(R.string.repeat),
                active = player.repeatMode != Player.REPEAT_MODE_OFF,
            ) { player.repeatMode = (player.repeatMode + 1) % 3 }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val speed = player.playbackParameters.speed
            LabeledAction(R.drawable.ic_speed, "${speed}x") {
                player.setPlaybackSpeed(if (speed >= 2f) 0.5f else speed + 0.25f)
            }
            LabeledAction(R.drawable.ic_timer, if (sleepMinutes == 0) stringResource(R.string.sleep) else "$sleepMinutes′") {
                SleepTimer.set(if (sleepMinutes >= 60) 0 else sleepMinutes + 15)
            }
            EqualizerMenu { open -> LabeledAction(R.drawable.ic_settings, "EQ", open) }
            if (lyrics.isNotEmpty()) {
                LabeledAction(R.drawable.ic_lyrics, stringResource(R.string.lyrics)) { showLyrics = !showLyrics }
            }
            if (path != null) {
                LabeledAction(R.drawable.ic_edit, stringResource(R.string.edit_lyrics)) { writing = true }
            }
            LabeledAction(R.drawable.ic_queue, stringResource(R.string.queue)) { showQueue = !showQueue }
        }
        if (writing && path != null) {
            key(path) {
                LyricsEditorDialog(File(path), { player.currentPosition }, { writing = false }) {
                    writing = false
                    showLyrics = true
                    lyricsVersion++
                }
            }
        }
        if (showQueue) {
            (0 until player.mediaItemCount).take(200).forEach { index ->
                val item = player.getMediaItemAt(index)
                Row(Modifier.fillMaxWidth().clickable { player.seekTo(index, 0L) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.mediaMetadata.title?.toString().orEmpty(),
                        Modifier.weight(1f).padding(vertical = 8.dp),
                        color = if (index == player.currentMediaItemIndex) accent else LocalNovaTokens.current.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconAction(R.drawable.ic_close, stringResource(R.string.delete)) { player.removeMediaItem(index) }
                }
            }
        }
    }
}

/** Saves the queue as a playlist, or plays a saved one. */
@Composable
private fun PlaylistMenu(player: Player) {
    val playlists = rememberPlaylists()
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_list, stringResource(R.string.save_playlist)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.save_playlist)) },
                onClick = {
                    playlists.create((0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
                    open = false
                },
            )
            playlists.names().forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        val files = playlists.files(name)
                        if (files.isNotEmpty()) playQueue(player, files, 0)
                        open = false
                    },
                )
            }
        }
    }
}
