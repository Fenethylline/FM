package app.nova

import android.content.Intent
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.nova.core.common.Archives
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import app.nova.core.common.Responsive
import app.nova.core.design.NeuCard
import app.nova.core.design.Space
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.ThemeSpec
import app.nova.core.common.Trash
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.wantsGlow
import java.io.File
import kotlinx.coroutines.delay

private enum class Route { HOME, FILES, PHOTOS, VIDEOS, MUSIC, SETTINGS, STORAGE, TRASH, SECURITY, DUPLICATES, PLACE }

private val tabs = listOf(
    Triple(Route.HOME, R.string.home, R.drawable.ic_home),
    Triple(Route.FILES, R.string.files, R.drawable.ic_folder),
    Triple(Route.PHOTOS, R.string.cat_images, R.drawable.ic_image),
    Triple(Route.VIDEOS, R.string.cat_videos, R.drawable.ic_video),
    Triple(Route.MUSIC, R.string.cat_music, R.drawable.ic_music),
)

@Composable
fun AppScreen(
    resumeCount: Int,
    settings: AppSettings,
    onRequestAccess: () -> Unit,
    onThemeMode: (Int) -> Unit,
    onAccent: (Int) -> Unit,
    onPreset: (ThemeSpec) -> Unit,
    onStyle: (Int) -> Unit,
    haptics: Boolean = true,
    onHaptics: (Boolean) -> Unit = {},
    onFontScale: (Float) -> Unit,
    onColors: () -> Unit,
    onAnimations: (Boolean) -> Unit,
    onSwitchLanguage: () -> Unit,
    incoming: Intent? = null,
    onIncomingDone: () -> Unit = {},
) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var library by remember { mutableStateOf<MediaLibrary?>(null) }
    var splashDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(resumeCount, version) {
        library = loadLibrary(context)
        if (!splashDone) {
            // Long enough to see the entrance; skipped when animations are off.
            if (settings.animations) delay(1400)
            splashDone = true
        }
    }
    val media = library
    if (!splashDone || media == null) {
        SplashScreen(if (media == null) 0.6f else 1f)
        return
    }

    val root = remember { Environment.getExternalStorageDirectory() }
    val trash = remember { Trash(File(root, TRASH_DIR)) }
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var place by rememberSaveable { mutableStateOf(Target.DOWNLOADS) }
    var images by remember { mutableStateOf<Pair<List<File>, Int>?>(null) }
    var video by remember { mutableStateOf<VideoSession?>(null) }
    var videoFull by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf<Pair<File, File>?>(null) }
    var emptyFolders by remember { mutableStateOf(false) }
    var unknown by remember { mutableStateOf<File?>(null) }
    var editing by remember { mutableStateOf<File?>(null) }
    var document by remember { mutableStateOf<File?>(null) }
    var nowPlaying by remember { mutableStateOf(false) }
    val player = rememberController()
    val changed: () -> Unit = { version++ }

    val openImages: (List<File>, Int) -> Unit = { files, index -> images = files to index }
    fun closeVideo() {
        video?.release()
        video = null
        videoFull = false
    }
    val openVideo: (File) -> Unit = {
        History.add(context, "video", it.path)
        player?.pause()
        if (video?.file != it) {
            video?.release()
            video = VideoSession(context, it)
        }
        video?.player?.play()
        videoFull = true
    }
    val openAudio: (List<File>, Int) -> Unit = { files, index ->
        player?.let {
            closeVideo()
            playQueue(it, files, index)
        }
    }
    // Video stops when the app goes to the background (but not in picture-in-picture).
    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                video?.save()
                video?.player?.pause()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
            video?.release()
        }
    }
    val openAny: (File) -> Unit = { file ->
        History.add(context, "opened", file.path, 200)
        when (file.extension.lowercase()) {
            in Category.IMAGES.extensions -> openImages(listOf(file), 0)
            in Category.VIDEOS.extensions -> openVideo(file)
            in Category.MUSIC.extensions -> openAudio(listOf(file), 0)
            "pdf" -> document = file
            "apk" -> openFile(context, file)
            else -> if (ArchiveKit.supports(file)) {
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                // Files received from other apps sit in the cache, so they unpack into Downloads.
                val beside = file.parentFile?.takeIf { !it.path.startsWith(context.cacheDir.path) } ?: downloads
                archive = file to beside
            } else {
                unknown = file
            }
        }
    }

    BackHandler(enabled = route != Route.HOME) {
        route = if (route == Route.SECURITY) Route.SETTINGS else Route.HOME
    }

    val tokens = LocalNovaTokens.current
    Box(
        Modifier.fillMaxSize().then(
            if (tokens.gradient != Color.Unspecified) {
                Modifier.background(Brush.verticalGradient(listOf(tokens.background, tokens.gradient)))
            } else {
                Modifier.background(tokens.background)
            },
        ).then(
            if (tokens.wantsGlow()) {
                // Translucent styles need something colourful behind the panes to show through.
                val second = if (tokens.secondary == Color.Unspecified) tokens.accent else tokens.secondary
                Modifier.drawBehind {
                    val big = size.maxDimension
                    drawRect(Brush.radialGradient(listOf(tokens.accent.copy(alpha = 0.4f), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.1f), big * 0.6f))
                    drawRect(Brush.radialGradient(listOf(second.copy(alpha = 0.28f), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.8f), big * 0.55f))
                }
            } else {
                Modifier
            },
        ),
    ) {
        val rail = widthClass() != Responsive.Width.COMPACT
        Row(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (rail) {
            NavigationRail(containerColor = Color.Transparent, windowInsets = WindowInsets(0.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    tabs.forEach { (target, label, icon) ->
                        NavigationRailItem(
                            selected = route == target,
                            onClick = { route = target },
                            icon = { Glyph(icon, tint = if (route == target) Color.White else LocalNovaTokens.current.onBackground) },
                            label = { Text(stringResource(label), maxLines = 1) },
                            colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // Every screen is declared once and used by both the tab pager and the plain screen switcher.
            val screenFor: @Composable (Route) -> Unit = { current ->
                    val screen = Modifier.fillMaxSize()
                    when (current) {
                        Route.HOME -> HomeScreen(screen, media, resumeCount, onOpen = { target ->
                            when (target) {
                                Target.SETTINGS -> route = Route.SETTINGS
                                Target.STORAGE -> route = Route.STORAGE
                                Target.PHOTOS -> route = Route.PHOTOS
                                Target.VIDEOS -> route = Route.VIDEOS
                                Target.MUSIC -> route = Route.MUSIC
                                Target.TRASH -> route = Route.TRASH
                                Target.VAULT -> route = Route.SECURITY
                                Target.SEARCH -> route = Route.FILES
                                else -> {
                                    place = target
                                    route = Route.PLACE
                                }
                            }
                        }, onFile = openAny)
                        Route.FILES, Route.PLACE -> {
                            val target = if (current == Route.FILES) Target.SEARCH else place
                            val category = when (target) {
                                Target.DOCUMENTS -> Category.DOCUMENTS
                                Target.APK -> Category.APK
                                Target.ARCHIVES -> Category.ARCHIVES
                                Target.FAVORITES -> Category.FAVORITES
                                // STORAGE stands for the large-files list here.
                                Target.STORAGE -> Category.LARGE
                                else -> null
                            }
                            val folder = if (target == Target.SDCARD) {
                                removableRoot(context) ?: root
                            } else if (target == Target.DOWNLOADS) {
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            } else {
                                root
                            }
                            val title = when (target) {
                                Target.DOCUMENTS -> R.string.cat_documents
                                Target.APK -> R.string.cat_apk
                                Target.ARCHIVES -> R.string.cat_archives
                                Target.FAVORITES -> R.string.cat_favorites
                                Target.STORAGE -> R.string.cat_large
                                Target.DOWNLOADS -> R.string.cat_downloads
                                Target.INTERNAL -> R.string.internal_storage
                                Target.SDCARD -> R.string.sd_card
                                else -> R.string.cat_all
                            }
                            key(target) {
                                BrowserScreen(
                                    modifier = screen,
                                    start = folder,
                                    category = category,
                                    title = stringResource(title),
                                    resumeCount = resumeCount,
                                    trash = trash,
                                    onImages = openImages,
                                    onVideo = openVideo,
                                    onAudio = openAudio,
                                    onPdf = { document = it },
                                    onArchive = openAny,
                                    onExit = { route = Route.HOME },
                                )
                            }
                        }
                        Route.PHOTOS -> PhotosScreen(screen, media.images, media.videos, trash, changed, openImages) { editing = it }
                        Route.VIDEOS -> VideosScreen(screen, media.videos, trash, changed, openVideo)
                        Route.MUSIC -> MusicScreen(screen, media.audio, player, changed) { route = Route.SETTINGS }
                        Route.TRASH -> TrashScreen(screen, trash) {
                            changed()
                            route = Route.HOME
                        }
                        Route.SECURITY -> SecurityScreen(screen) { route = Route.HOME }
                        Route.DUPLICATES -> DuplicatesScreen(screen, trash) { route = Route.STORAGE }
                        Route.STORAGE -> StorageScreen(
                            screen,
                            media,
                            resumeCount,
                            onLarge = {
                                place = Target.STORAGE
                                route = Route.PLACE
                            },
                            onDuplicates = { route = Route.DUPLICATES },
                            onExit = { route = Route.HOME },
                            onEmptyFolders = { emptyFolders = true },
                        )
                        Route.SETTINGS -> SettingsScreen(
                            screen,
                            settings,
                            resumeCount,
                            onThemeMode,
                            onAccent,
                            onPreset,
                            onStyle,
                            haptics,
                            onHaptics,
                            onFontScale,
                            onColors,
                            onAnimations,
                            onSwitchLanguage,
                            onAccess = onRequestAccess,
                            onSecurity = { route = Route.SECURITY },
                            onStorage = { route = Route.STORAGE },
                            onExit = { route = Route.HOME },
                        )
                    }
            }
            val tabIndex = tabs.indexOfFirst { it.first == route }
            val pagerState = androidx.compose.foundation.pager.rememberPagerState(initialPage = tabIndex.coerceAtLeast(0)) { tabs.size }
            // Tapping a tab scrolls the pager; swiping the pager updates the selected tab once it settles.
            LaunchedEffect(tabIndex) {
                if (tabIndex >= 0 && tabIndex != pagerState.currentPage) {
                    if (settings.animations) pagerState.animateScrollToPage(tabIndex) else pagerState.scrollToPage(tabIndex)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.collect { page ->
                    val current = tabs.indexOfFirst { it.first == route }
                    if (current >= 0 && current != page) route = tabs[page].first
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    // All tab screens share one entry, so moving between tabs is the pager's job alone.
                    targetState = if (tabIndex >= 0) Route.HOME else route,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val time = if (settings.animations) 260 else 0
                        (fadeIn(tween(time)) + scaleIn(tween(time), initialScale = 0.96f) + slideInHorizontally(tween(time)) { it / 10 })
                            .togetherWith(fadeOut(tween(time / 2)))
                    },
                    label = "screens",
                ) { group ->
                    if (group == Route.HOME) {
                        androidx.compose.foundation.pager.HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                            key = { tabs[it].first },
                        ) { page -> screenFor(tabs[page].first) }
                    } else {
                        screenFor(group)
                    }
                }
            }
            if (player != null && video == null) MiniPlayer(player) { nowPlaying = true }
            video?.takeIf { !videoFull }?.let { session ->
                MiniVideoPlayer(session, onExpand = {
                    player?.pause()
                    videoFull = true
                }) { closeVideo() }
            }
            if (!rail) {
                NovaDock(
                    tabs.map { DockItem(it.second, it.third) },
                    tabs.indexOfFirst { it.first == route }.coerceAtLeast(0),
                    { route = tabs[it].first },
                    Modifier.padding(horizontal = Space.m, vertical = Space.s),
                )
            }
        }
        }
        if (emptyFolders) EmptyFoldersDialog(trash) { emptyFolders = false }
        if (nowPlaying && player != null && player.mediaItemCount > 0) {
            Overlay { NowPlaying(player) { nowPlaying = false } }
        }
        if (images != null || videoFull || editing != null || document != null) {
            Overlay(zoomIn = settings.animations && !videoFull) {
                images?.let { (files, index) ->
                    ImageViewer(files, index, onEdit = {
                        images = null
                        editing = it
                    }, onDeleted = {
                        images = null
                        changed()
                    }) { images = null }
                }
                video?.takeIf { videoFull }?.let { VideoViewer(it) { videoFull = false } }
                document?.let { PdfViewer(it) { document = null } }
                editing?.let {
                    ImageEditor(it) {
                        editing = null
                        changed()
                    }
                }
            }
        }
        archive?.let { (file, destination) ->
            ArchiveDialog(file, destination, { archive = null }) {
                archive = null
                changed()
            }
        }
        unknown?.let { file ->
            AlertDialog(
                onDismissRequest = { unknown = null },
                title = { Text(file.name) },
                text = { Text(sizeText(file.length())) },
                confirmButton = {
                    TextButton(onClick = {
                        if (!openWith(context, file)) toast(context, R.string.open_failed)
                        unknown = null
                    }) { Text(stringResource(R.string.open_with)) }
                },
                dismissButton = { TextButton(onClick = { unknown = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        incoming?.let { IncomingFiles(it, player != null, openAny, changed, onIncomingDone) }
    }
}

/** A full-screen layer that swallows touches so nothing behind it reacts. */
@Composable
private fun Overlay(zoomIn: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val shown = remember { Animatable(if (zoomIn) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(220)) }
    val grow = Modifier.graphicsLayer {
        alpha = shown.value
        scaleX = 0.85f + 0.15f * shown.value
        scaleY = scaleX
    }
    Box(Modifier.fillMaxSize().then(grow).pointerInput(Unit) { detectTapGestures { } }, content = content)
}
