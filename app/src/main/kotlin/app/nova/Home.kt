package app.nova

import android.content.Context
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nova.core.common.Responsive
import app.nova.core.design.IconSize
import app.nova.core.design.NeuCard
import app.nova.core.design.Space
import java.io.File

/** Where the dashboard can lead. */
enum class Target {
    SEARCH, SETTINGS, STORAGE, INTERNAL, SDCARD, PHOTOS, VIDEOS, MUSIC, DOCUMENTS, DOWNLOADS, APK, ARCHIVES,
    FAVORITES, TRASH, VAULT,
}

private data class Shortcut(val target: Target, val label: Int, val kind: Kind, val count: Int? = null)

/** The root of a removable card, or null when none is mounted. */
fun removableRoot(context: Context): File? = runCatching {
    context.getExternalFilesDirs(null)
        .filterNotNull()
        .firstOrNull { Environment.isExternalStorageRemovable(it) }
        ?.let { File(it.path.substringBefore("/Android/")) }
        ?.takeIf { it.canRead() }
}.getOrNull()

@Composable
fun HomeScreen(
    modifier: Modifier,
    library: MediaLibrary,
    resumeCount: Int,
    onOpen: (Target) -> Unit,
    onFile: (File) -> Unit,
) {
    val context = LocalContext.current
    val favorites = rememberFavorites()
    var details by remember { mutableStateOf<File?>(null) }
    val card = remember(resumeCount) { removableRoot(context) }
    val recent = remember(library) {
        (library.images + library.videos + library.audio).sortedByDescending { it.modifiedMillis }.take(8)
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 840.dp
        val paneWidth = if (wide) maxWidth / 2 else minOf(maxWidth, 720.dp)
        val columns = Responsive.columns(paneWidth.value.toInt() - 32, 84, 3, 5)

        val overview: @Composable () -> Unit = {
            NeuCard(Modifier.fillMaxWidth(), onClick = { onOpen(Target.SEARCH) }, corner = 28.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Glyph(R.drawable.ic_search)
                    Text(stringResource(R.string.search_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            StorageWidget(resumeCount) { onOpen(Target.STORAGE) }
            SectionHeader(stringResource(R.string.quick_access))
            val shortcuts = buildList {
                add(Shortcut(Target.PHOTOS, R.string.cat_images, kindOf("jpg", false), library.images.size))
                add(Shortcut(Target.VIDEOS, R.string.cat_videos, kindOf("mp4", false), library.videos.size))
                add(Shortcut(Target.MUSIC, R.string.cat_music, kindOf("mp3", false), library.audio.size))
                add(Shortcut(Target.DOCUMENTS, R.string.cat_documents, kindOf("pdf", false)))
                add(Shortcut(Target.DOWNLOADS, R.string.cat_downloads, Kind(R.drawable.ic_download, kindOf("apk", false).color)))
                add(Shortcut(Target.APK, R.string.cat_apk, kindOf("apk", false)))
                add(Shortcut(Target.ARCHIVES, R.string.cat_archives, kindOf("zip", false)))
                add(Shortcut(Target.FAVORITES, R.string.cat_favorites, Kind(R.drawable.ic_star, kindOf("", true).color), favorites.paths.size))
                add(Shortcut(Target.INTERNAL, R.string.internal_storage, Kind(R.drawable.ic_storage, kindOf("", false).color)))
                if (card != null) add(Shortcut(Target.SDCARD, R.string.sd_card, Kind(R.drawable.ic_storage, kindOf("zip", false).color)))
            }
            shortcuts.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    row.forEach { item ->
                        NeuCard(Modifier.weight(1f).fillMaxHeight(), onClick = { onOpen(item.target) }, padding = Space.s, corner = 20.dp) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                IconTile(item.kind.icon, item.kind.color, IconSize.tile)
                                Spacer(Modifier.height(Space.s))
                                Text(
                                    stringResource(item.label),
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                item.count?.let { Text("$it", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        val activity: @Composable () -> Unit = {
            SectionHeader(stringResource(R.string.recent_files))
            if (recent.isEmpty()) Text(stringResource(R.string.empty))
            recent.forEach { entry ->
                FileRow(
                    entry.file,
                    entry.file.name,
                    "${sizeText(entry.sizeBytes)} · ${relativeText(entry.modifiedMillis)}",
                    onClick = { onFile(entry.file) },
                ) {
                    val favorite = entry.file.path in favorites.paths
                    MoreMenu(
                        listOf(
                            stringResource(if (favorite) R.string.unfavorite else R.string.favorite_short) to
                                { favorites.toggle(listOf(entry.file)) },
                            stringResource(R.string.share) to {
                                if (!shareFiles(context, listOf(entry.file))) toast(context, R.string.op_failed)
                                Unit
                            },
                            stringResource(R.string.details) to { details = entry.file },
                        ),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                listOf(
                    Triple(Target.TRASH, R.string.trash, R.drawable.ic_trash),
                    Triple(Target.VAULT, R.string.vault, R.drawable.ic_lock),
                ).forEach { (target, label, icon) ->
                    NeuCard(Modifier.weight(1f), onClick = { onOpen(target) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            Glyph(icon)
                            Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Column(
            Modifier.widthIn(max = if (wide) 1200.dp else 720.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(bottom = Space.l),
        ) {
            PageHeader(
                R.drawable.ic_folder,
                kindOf("", true).color,
                stringResource(R.string.app_name),
                stringResource(R.string.tagline),
            ) {
                RoundButton(R.drawable.ic_settings, stringResource(R.string.settings)) { onOpen(Target.SETTINGS) }
            }
            val spacing = Arrangement.spacedBy(Space.l)
            if (wide) {
                Row(Modifier.padding(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
                    Column(Modifier.weight(1f), verticalArrangement = spacing) { overview() }
                    Column(Modifier.weight(1f), verticalArrangement = spacing) { activity() }
                }
            } else {
                Column(Modifier.padding(horizontal = Space.l), verticalArrangement = spacing) {
                    overview()
                    activity()
                }
            }
        }
    }
    details?.let { DetailsDialog(it) { details = null } }
}

@Composable
fun StorageWidget(resumeCount: Int, onClick: (() -> Unit)?) {
    val stats = remember(resumeCount) {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes to stat.availableBytes
        }.getOrNull()
    }
    NeuCard(Modifier.fillMaxWidth(), onClick = onClick) {
        if (stats == null) {
            Text(stringResource(R.string.storage_error))
        } else {
            val (total, free) = stats
            val target = if (total > 0) (total - free).toFloat() / total else 0f
            var start by remember { mutableStateOf(0f) }
            LaunchedEffect(target) { start = target }
            val fraction by animateFloatAsState(start, tween(900), label = "storage")
            val accent = MaterialTheme.colorScheme.primary
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                        val style = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(accent.copy(alpha = 0.18f), 0f, 360f, false, style = style)
                        drawArc(accent, -90f, 360f * fraction, false, style = style)
                    }
                    Text("${(fraction * 100).toInt()}%", fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.storage_used, sizeText(total - free)))
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
                    Text(stringResource(R.string.storage_free, sizeText(free)), style = MaterialTheme.typography.labelSmall)
                    Text(stringResource(R.string.storage_total, sizeText(total)), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Storage details: media breakdown plus the two cleanup tools. */
@Composable
fun StorageScreen(
    modifier: Modifier,
    library: MediaLibrary,
    resumeCount: Int,
    onLarge: () -> Unit,
    onDuplicates: () -> Unit,
    onExit: () -> Unit,
    onEmptyFolders: () -> Unit,
) {
    Centered(modifier) {
        ScreenHeader(stringResource(R.string.storage_title), onExit)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            StorageWidget(resumeCount, null)
            listOf(
                Triple(R.string.cat_images, library.images, kindOf("jpg", false)),
                Triple(R.string.cat_videos, library.videos, kindOf("mp4", false)),
                Triple(R.string.cat_music, library.audio, kindOf("mp3", false)),
            ).forEach { (label, list, kind) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    IconTile(kind.icon, kind.color, IconSize.tile)
                    Text(stringResource(label), Modifier.weight(1f))
                    Text(sizeText(list.sumOf { it.sizeBytes }))
                }
            }
            NeuCard(Modifier.fillMaxWidth(), onClick = onLarge) { Text(stringResource(R.string.cat_large)) }
            NeuCard(Modifier.fillMaxWidth(), onClick = onDuplicates) { Text(stringResource(R.string.duplicates)) }
            NeuCard(Modifier.fillMaxWidth(), onClick = onEmptyFolders) { Text(stringResource(R.string.empty_folders)) }
        }
    }
}
