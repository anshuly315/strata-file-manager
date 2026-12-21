package app.strata.home

import androidx.compose.ui.graphics.graphicsLayer
import app.strata.feel.pinchSteps
import java.text.NumberFormat
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Image
import app.strata.skin.rememberPackIcon
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import app.strata.browser.rowTextColors
import app.strata.browser.selectedLook
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Apps
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.produceState
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.strata.vfs.AppSource
import app.strata.vfs.AppSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.browser.FileKind
import app.strata.browser.KindIcon
import app.strata.browser.color
import app.strata.browser.details
import app.strata.browser.icon
import app.strata.browser.openWithOtherApp
import app.strata.motion.LocalMotion
import app.strata.motion.entrance
import app.strata.motion.rememberEntrance
import app.strata.motion.rememberPressFeel
import app.strata.motion.squeeze
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.toShape
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import app.strata.skin.Joined
import app.strata.skin.joinedRow
import app.strata.skin.SkinBackdrop
import app.strata.skin.SkinColors
import app.strata.skin.skinBarColor
import app.strata.skin.skinCard
import app.strata.vfs.Category
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import app.strata.vfs.StorageScan
import kotlinx.coroutines.launch

/** The lists the home screen can open. */
enum class FilesView(val title: String, val category: Category? = null) {
    IMAGES("Images", Category.IMAGES),
    VIDEOS("Videos", Category.VIDEOS),
    AUDIO("Audio", Category.AUDIO),
    DOCUMENTS("Documents", Category.DOCUMENTS),
    APPS("APK files", Category.APPS),
    ARCHIVES("Archives", Category.ARCHIVES),
    RECENT("Recent files"),
    CLEANUP("Clean up"),
}

internal fun Category.kind(): FileKind = when (this) {
    Category.IMAGES -> FileKind.IMAGE
    Category.VIDEOS -> FileKind.VIDEO
    Category.AUDIO -> FileKind.AUDIO
    Category.DOCUMENTS -> FileKind.DOCUMENT
    Category.APPS -> FileKind.APP
    Category.ARCHIVES -> FileKind.ARCHIVE
}

private const val RECENT_ON_HOME = 14

/** The start screen: how full the storage is, files by kind, cleanup and the latest files. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onOpenFolder: (String) -> Unit,
    onOpenFiles: (FilesView) -> Unit,
    onOpenSkins: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTransfers: () -> Unit = {},
    onOpenElevated: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenFeel: () -> Unit,
    onOpenApps: () -> Unit = {},
    onOpenAnalyzer: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    /** Opens an app's folder (WhatsApp, Telegram…) sorted onto shelves. */
    onOpenSource: (AppSource) -> Unit = { },
    /** Opens a file in one of Strata's own screens. False if it belongs to another app. */
    onOpenFile: (FileEntry) -> Boolean,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val operation by Operations.running.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    // A USB drive Android won't let apps read by path opens through its chooser, at the top of the drive. The
    // drive is then kept as a connection, so the next time it opens straight away.
    var pickingDrive by remember { mutableStateOf<Volume?>(null) }
    val drivePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val tree = result.data?.data
        val volume = pickingDrive
        pickingDrive = null
        if (tree != null && volume != null) {
            try {
                app.strata.net.Net.init(context)
                val store = app.strata.net.Net.store
                val config = app.strata.net.SharedFolderFileSystem.connect(context, tree, store.connections.map { it.name }.toSet())
                    .let { it.copy(name = volume.label.replace('/', ' ').takeIf { n -> store.connections.none { c -> c.name == n } } ?: it.name, label = volume.label) }
                store.save(config)
                onOpenFolder(app.strata.net.Net.folderOf(config))
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, "Couldn't open ${volume.label}: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    fun openDrive(volume: Volume) {
        app.strata.net.Net.init(context)
        val known = volume.uuid?.let { app.strata.net.SharedFolderFileSystem.forDrive(app.strata.net.Net.store.connections, it) }
        if (known != null) {
            onOpenFolder(app.strata.net.Net.folderOf(known))
            return
        }
        val intent = vm.pickerFor(volume)
        if (intent == null) {
            android.widget.Toast.makeText(context, "${volume.label} isn't connected any more", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        pickingDrive = volume
        android.widget.Toast.makeText(context, "Tap \"Use this folder\" to let Strata into the whole drive", android.widget.Toast.LENGTH_LONG).show()
        runCatching { drivePicker.launch(intent) }.onFailure { pickingDrive = null }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val entrance = rememberEntrance()
    var more by remember { mutableStateOf(false) }
    var arranging by remember { mutableStateOf(false) }
    var addingSource by remember { mutableStateOf(false) }
    var sourcesFound by remember { mutableStateOf(emptyList<AppSource>()) }
    HomeArrange.load(context)
    HomeSources.load(context)
    val pinned = remember { app.strata.Prefs(context).bookmarks }
    val pinnedGroups = remember { app.strata.Prefs(context).bookmarkGroups }

    DisposableEffect(Unit) {
        vm.setVisible(true)
        onDispose { vm.setVisible(false) }
    }
    LaunchedEffect(Unit) { Operations.finished.collect { snackbar.showSnackbar(it) } }

    // A large title that folds into the bar as the page scrolls, as in Lede.
    val collapse = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    SkinBackdrop {
        Scaffold(
            modifier = Modifier.nestedScroll(collapse.nestedScrollConnection),
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column {
                    // A plain bar: the tall one left a third of the first screen empty.
                    androidx.compose.material3.TopAppBar(
                        colors = skinTopBarColors(),
                        scrollBehavior = collapse,
                        title = { Text(barTitle("Strata"), fontWeight = FontWeight.SemiBold) },
                        actions = {
                            IconButton(onClick = onOpenNetwork) { Icon(Icons.Filled.Router, contentDescription = "Network") }
                            // The recycle bin is among the categories below, so it has no button here.
                            // Elevated access is a Power user tool. In Simple mode it is only in the side panel's Tools (while it is on).
                            if (app.strata.settings.AppSettings.power) {
                                IconButton(onClick = onOpenElevated) { Icon(Icons.Filled.Security, contentDescription = "Elevated access") }
                            }
                            IconButton(onClick = { more = true }) { PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More") }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(
                                    text = { Text("Transfers") },
                                    leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null) },
                                    onClick = { more = false; onOpenTransfers() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Scan again") },
                                    leadingIcon = { PackIcon(IconRole.REFRESH, Icons.Filled.Refresh, contentDescription = null) },
                                    onClick = { more = false; vm.refresh() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Arrange Home") },
                                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                                    onClick = { more = false; arranging = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Skins") },
                                    leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                                    onClick = { more = false; onOpenSkins() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    onClick = { more = false; onOpenFeel() },
                                )
                            }
                        },
                    )
                    if (state.scanning || operation != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = Color.Transparent)
                    }
                }
            },
        ) { padding ->
            val scan = state.scan
            val recent = remember(scan) { scan?.recent.orEmpty().take(RECENT_ON_HOME) }
            // Looked up off the main thread; the folders are few, so this is quick.
            val storage = state.volumes.firstOrNull { !it.needsPicker }?.path
            val found by produceState(emptyList<AppSource>(), storage) {
                value = if (storage == null) emptyList() else withContext(Dispatchers.IO) {
                    AppSources.find(storage) { java.io.File(it).isDirectory }
                }
            }
            val pinchOn = app.strata.feel.LocalFeel.current.pinchView
            val pinchHaptics = app.strata.feel.LocalHaptics.current
            var pinchStretch by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
            val pinchSwell by androidx.compose.animation.core.animateFloatAsState(
                (1f + (pinchStretch - 1f) * 0.22f).coerceIn(0.94f, 1.06f), LocalMotion.current.press(), label = "home pinch swell",
            )
            // Pull down to scan again, as in a folder. The spinner goes once the drives are read; the longer scan
            // of what is on them carries on with its own progress line.
            var homePulled by remember { mutableStateOf(false) }
            val homePull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = homePulled,
                onRefresh = {
                    homePulled = true
                    vm.refresh()
                    scope.launch { kotlinx.coroutines.delay(700); homePulled = false }
                },
                state = homePull,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                        state = homePull,
                        isRefreshing = homePulled,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
                        containerColor = colors.card,
                        color = colors.accent,
                    )
                },
            ) {
            // On a tablet or a wide window Home's cards sit in two columns, each card going to the shorter one.
            val homeColumns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840) 2 else 1
            val homeGrid = androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState()
            // Recent files arrive a moment after the rest and go in near the top. Left alone the list would keep
            // its place on the card below and open part-way down; if nobody has scrolled yet, stay at the top.
            LaunchedEffect(recent.isEmpty()) {
                if (homeGrid.firstVisibleItemIndex <= 2) homeGrid.scrollToItem(0)
            }
            val transfers by app.strata.ops.TransferLog.records.collectAsStateWithLifecycle()
            var seenStopped by remember { mutableStateOf(context.getSharedPreferences("home", android.content.Context.MODE_PRIVATE).getLong("seenStopped", 0L)) }
            androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid(
                state = homeGrid,
                columns = androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells.Fixed(homeColumns),
                // Two fingers apart make the badges on Home's cards fewer to a row and larger; together, the other way.
                // The cards swell or shrink a little under the fingers, as files do in a folder, so the size is felt
                // before it changes; a tick marks each change and a firmer one the end of the range.
                modifier = Modifier.fillMaxSize().padding(padding)
                    .graphicsLayer { scaleX = pinchSwell; scaleY = pinchSwell }
                    .pinchSteps(pinchOn, onStretch = { pinchStretch = it }) { step, _ ->
                        val before = HomeArrange.columns
                        HomeArrange.setColumns(context, before - step)
                        if (HomeArrange.columns != before) pinchHaptics.tick() else pinchHaptics.reject()
                    },
                contentPadding = PaddingValues(16.dp),
                verticalItemSpacing = 12.dp,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Each section of Home, by name; they are laid out in the order the person arranged them.
                val parts = LinkedHashMap<String, () -> Unit>()
                parts["storage"] = {
                itemsIndexed(state.volumes, key = { _, v -> "volume:${v.path}" }) { index, volume ->
                    VolumeCard(
                        volume = volume,
                        // The split by kind covers every volume together, so only show it when there is one.
                        scan = scan.takeIf { state.volumes.size == 1 },
                        onClick = {
                            if (!volume.needsPicker) {
                                onOpenFolder(volume.path)
                            } else {
                                openDrive(volume)
                            }
                        },
                        modifier = Modifier.entrance(entrance, index),
                    )
                }
                }
                // The newest files as a strip of pictures to swipe through, as in Samsung's My Files.
                parts["recent"] = {
                if (recent.isNotEmpty()) {
                    item(key = "recent") {
                        Column(Modifier.fillMaxWidth().entrance(entrance, 1).skinCard().padding(top = 6.dp, bottom = 12.dp)) {
                            val recentFolded = HomeFolds.folded(context, "recent")
                            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                FoldTitle("Recent files", recentFolded, Modifier.weight(1f)) { HomeFolds.toggle(context, "recent") }
                                TextButton(onClick = { onOpenFiles(FilesView.RECENT) }) { Text("Show all") }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !recentFolded,
                                enter = androidx.compose.animation.expandVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeOut(),
                            ) {
                            // When a newer file arrives the row goes back to its start, so it isn't hidden off to the left.
                            val recentRow = androidx.compose.foundation.lazy.rememberLazyListState()
                            LaunchedEffect(recent.first().path) { recentRow.scrollToItem(0) }
                            androidx.compose.foundation.lazy.LazyRow(
                                state = recentRow,
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(recent.size, key = { recent[it].path }) { i ->
                                    val file = recent[i]
                                    val press = rememberPressFeel(rest = 16.dp, held = 10.dp, squeezeTo = 0.93f)
                                    Column(
                                        Modifier
                                            .width(88.dp)
                                            .squeeze(press)
                                            .clip(RoundedCornerShape(press.corner))
                                            .clickable(interactionSource = press.interaction, indication = LocalIndication.current) {
                                                if (!onOpenFile(file)) {
                                                    openWithOtherApp(context, file)?.let { problem -> scope.launch { snackbar.showSnackbar(problem) } }
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        app.strata.browser.KindIcon(file, selected = false, base = 64.dp)
                                        Spacer(Modifier.height(6.dp))
                                        app.strata.browser.FileNameText(
                                            file.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.text,
                                            maxLines = 2,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        )
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                }
                parts["categories"] = {
                item(key = "categories") {
                    Column(Modifier.entrance(entrance, 2), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val kinds = HomeArrange.categories.arrange(Category.entries.toList()) { it.name }.map { category ->
                            val total = scan?.total(category)
                            Tile(
                                // "Installation files" doesn't fit under a badge.
                                label = if (category == Category.APPS) "APK files" else category.label,
                                note = when {
                                    total == null -> "Counting…"
                                    total.count == 0 -> "None"
                                    else -> "${NumberFormat.getIntegerInstance().format(total.count)} · ${app.strata.settings.Sizes.short(context, total.bytes)}"
                                },
                                icon = category.kind().icon(LocalSkin.current.skin.layout.iconSet),
                                tint = category.kind().color(colors),
                                onClick = { onOpenFiles(FilesView.valueOf(category.name)) },
                                role = when (category) {
                                    Category.IMAGES -> IconRole.IMAGE
                                    Category.VIDEOS -> IconRole.VIDEO
                                    Category.AUDIO -> IconRole.AUDIO
                                    Category.DOCUMENTS -> IconRole.WORD
                                    Category.APPS -> IconRole.APK
                                    Category.ARCHIVES -> IconRole.ARCHIVE
                                },
                                vivid = when (category) {
                                    Category.IMAGES -> Color(0xFF4FB6FF) to Color(0xFF1F7AEC)
                                    Category.VIDEOS -> Color(0xFFFF8A5C) to Color(0xFFF2512A)
                                    Category.AUDIO -> Color(0xFFFF6FA5) to Color(0xFFE0267A)
                                    Category.DOCUMENTS -> Color(0xFFFFC53D) to Color(0xFFF68B0B)
                                    Category.APPS -> Color(0xFF5FD67B) to Color(0xFF239B4E)
                                    Category.ARCHIVES -> Color(0xFFA98BF5) to Color(0xFF6C47D9)
                                },
                                symbol = when (category) {
                                    Category.IMAGES -> Icons.Rounded.Image
                                    Category.VIDEOS -> Icons.Rounded.PlayArrow
                                    Category.AUDIO -> Icons.Rounded.MusicNote
                                    Category.DOCUMENTS -> Icons.Rounded.Description
                                    Category.APPS -> Icons.Rounded.Android
                                    Category.ARCHIVES -> Icons.Rounded.Inventory2
                                },
                            )
                        }
                        // Downloads and the recycle bin sit with the kinds of file, as in Samsung's My Files.
                        val downloadsPath = Paths.join(state.volumes.firstOrNull()?.path ?: "/storage/emulated/0", "Download")
                        val downloadsCount by produceState<Int?>(null, downloadsPath, scan) {
                            value = withContext(Dispatchers.IO) { java.io.File(downloadsPath).list()?.count { !it.startsWith(".") } }
                        }
                        val places = listOf(
                            Tile(
                                label = "Downloads",
                                note = downloadsCount?.let { if (it == 1) "1 item" else "${NumberFormat.getIntegerInstance().format(it)} items" } ?: "Folder",
                                icon = Icons.Filled.Download,
                                tint = colors.accent,
                                // A skin's own icons draw it like the kinds beside it, not as the one boxed tile.
                                role = IconRole.FOLDER_DOWNLOAD,
                                vivid = Color(0xFF35C9C1) to Color(0xFF0E9AA7),
                                symbol = Icons.Rounded.Download,
                                onClick = { onOpenFolder(downloadsPath) },
                            ),
                            Tile(
                                label = "Recycle bin",
                                note = "Kept 30 days",
                                icon = Icons.Filled.Delete,
                                tint = colors.textSecondary,
                                role = IconRole.TRASH,
                                vivid = Color(0xFFFF7B7B) to Color(0xFFD93C3C),
                                symbol = Icons.Rounded.Delete,
                                onClick = onOpenTrash,
                            ),
                        )
                        // The kinds of file sit together on one card as round badges, four to a row so two rows are even.
                        Column(Modifier.fillMaxWidth().skinCard().padding(horizontal = 4.dp, vertical = 8.dp)) {
                            for (row in (kinds + places).chunked(fitColumns())) {
                                CentredRow(row.size) { for (tile in row) TileBadge(tile, Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                }
                // Where chat, camera and sharing apps keep their media, one tap away.
                parts["sources"] = {
                if (storage != null) {
                    item(key = "sources") {
                        // The found folders and the person's own, then a tile for adding one more.
                        val sources = HomeSources.shown(found)
                        SideEffect { sourcesFound = found }
                        Column(Modifier.fillMaxWidth().entrance(entrance, 3).skinCard().padding(top = 12.dp, bottom = 10.dp)) {
                            // Adding a folder is a small button by the title, so the rows hold only apps.
                            val sourcesFolded = HomeFolds.folded(context, "sources")
                            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                FoldTitle("From apps", sourcesFolded, Modifier.weight(1f)) { HomeFolds.toggle(context, "sources") }
                                TextButton(onClick = { addingSource = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add")
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !sourcesFolded,
                                enter = androidx.compose.animation.expandVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeOut(),
                            ) {
                            Column {
                            // With nothing found yet, say what the card is for rather than show a title alone.
                            if (sources.isEmpty()) {
                                Text(
                                    "Folders of apps such as WhatsApp, Telegram or your camera show here once they hold files. Add any folder of your own.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                                )
                            }
                            // Each folder its own colour, unlike any tile above it or beside it.
                            val ownColours = remember(colors, sources.size) { ownColours(colors, sources.size) }
                            // Four to a row, every row full or centred: the same spacing as the categories above.
                            for (row in sources.chunked(fitColumns())) {
                                CentredRow(row.size, Modifier.padding(horizontal = 6.dp)) {
                                    for (source in row) {
                                        SourceItem(
                                            source, colors.text, Modifier.weight(1f),
                                            own = ownColours.getOrElse(sources.indexOf(source)) { colors.folder },
                                            onRemove = { HomeSources.remove(context, source) },
                                        ) {
                                            // Camera and screenshots are one folder of pictures: they open as they are.
                                            if (source.packageName != null) onOpenSource(source) else onOpenFolder(source.path)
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
                parts["shortcuts"] = {
                item(key = "shortcuts") {
                    Column(Modifier.entrance(entrance, 3), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val tiles = listOf(
                            Tile(
                                label = "Clean up",
                                vivid = Color(0xFF5CC8FF) to Color(0xFF2A8DF0),
                                symbol = Icons.Rounded.CleaningServices,
                                note = "Free up space",
                                icon = Icons.Filled.CleaningServices,
                                tint = colors.accent2,
                                onClick = { onOpenFiles(FilesView.CLEANUP) },
                            ),
                            Tile(
                                label = "Installed apps",
                                vivid = Color(0xFF8C9BFF) to Color(0xFF4B5BE0),
                                symbol = Icons.Rounded.Apps,
                                note = "Back up, remove",
                                icon = Icons.Filled.Apps,
                                tint = colors.accent3,
                                onClick = onOpenApps,
                            ),
                            Tile(
                                label = "Analyser",
                                vivid = Color(0xFFFFA24D) to Color(0xFFEE6A1B),
                                symbol = Icons.Rounded.DonutLarge,
                                note = "Space by folder",
                                icon = Icons.Filled.DonutLarge,
                                tint = colors.accent,
                                onClick = onOpenAnalyzer,
                            ),
                            Tile(
                                label = "Vault",
                                vivid = Color(0xFF8FA3B8) to Color(0xFF55697F),
                                symbol = Icons.Rounded.Lock,
                                note = "Locked files",
                                icon = Icons.Filled.Lock,
                                tint = colors.accent2,
                                onClick = onOpenVault,
                            ),
                        )
                        for (pair in HomeArrange.shortcuts.arrange(tiles) { it.label }.chunked(2)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                // An odd one out at the end takes the whole row rather than leaving a hole.
                                for (tile in pair) TileCard(tile, Modifier.weight(1f))
                            }
                        }
                    }
                }
                }
                // Cloud drives and network places: those saved, or a way to add the usual ones.
                parts["cloud"] = {
                item(key = "cloud") { CloudCard(onOpenFolder = onOpenFolder, onOpenNetwork = onOpenNetwork, modifier = Modifier.entrance(entrance, 4)) }
                }
                // Folders bookmarked in the browser, one tap away.
                parts["bookmarks"] = {
                item(key = "bookmarks") {
                    Column(Modifier.fillMaxWidth().entrance(entrance, 4).skinCard().padding(vertical = 12.dp)) {
                        Text(
                            "Bookmarks",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        if (pinned.isEmpty()) {
                            // Said once, here, so the section is not a mystery while it is empty.
                            Text(
                                "Folders you bookmark show here. Open a folder, then More, then Bookmark this folder.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                            )
                        } else {
                            // Loose bookmarks on one row, then a row for each named group under its name.
                            val byGroup = pinned.groupBy { pinnedGroups[it] }
                            val order = listOf<String?>(null) + pinned.mapNotNull { pinnedGroups[it] }.distinct()
                            for (group in order) {
                            val paths = byGroup[group] ?: continue
                            if (group != null) {
                                Text(
                                    group,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (path in paths) {
                                    AssistChip(
                                        onClick = { onOpenFolder(path) },
                                        label = { Text(Paths.name(path).ifEmpty { "Device" }, maxLines = 1) },
                                        leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        shape = RoundedCornerShape(50),
                                        colors = AssistChipDefaults.assistChipColors(labelColor = colors.text, leadingIconContentColor = colors.accent),
                                    )
                                }
                            }
                        }
                            }
                    }
                }
                }
                // A copy or move the phone stopped part way, offered first so it isn't forgotten.
                val stopped = transfers.firstOrNull { it.state == app.strata.ops.TransferState.INTERRUPTED && it.id > seenStopped }
                if (stopped != null) item(key = "interrupted") {
                    InterruptedCard(
                        count = transfers.count { it.state == app.strata.ops.TransferState.INTERRUPTED && it.id > seenStopped },
                        title = stopped.title,
                        into = Paths.name(stopped.target).ifEmpty { stopped.target },
                        onGoOn = { app.strata.ops.Operations.resume(context, stopped) },
                        onSee = onOpenTransfers,
                        onLater = {
                            val newest = transfers.filter { it.state == app.strata.ops.TransferState.INTERRUPTED }.maxOf { it.id }
                            seenStopped = newest
                            context.getSharedPreferences("home", android.content.Context.MODE_PRIVATE).edit().putLong("seenStopped", newest).apply()
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
                for (part in HomeArrange.sections.arrange(HomeArrange.SECTIONS) { it.id }) parts[part.id]?.invoke()
            }
            }
        }
    }
    if (addingSource) {
        AddSourceDialog(
            storage = android.os.Environment.getExternalStorageDirectory().path,
            found = sourcesFound,
            onDismiss = { addingSource = false },
        )
    }
    if (arranging) {
        ArrangeHomeDialog(
            categories = Category.entries.map { HomePart(it.name, it.label) },
            shortcuts = SHORTCUTS.map { HomePart(it, it) },
            onDismiss = { arranging = false },
        )
    }
}

/**
 * An app's icon as a picture that fills its square edge to edge, so Home can cut every one to the same
 * rounded shape. Android hands out icons already cut to the phone maker's shape (square on some phones,
 * round on others); a layered icon is drawn from its layers instead. The flag says whether it fills the square.
 */
private fun appIconFor(context: android.content.Context, packageName: String, px: Int): Pair<androidx.compose.ui.graphics.ImageBitmap, Boolean>? =
    runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val back = (drawable as? android.graphics.drawable.AdaptiveIconDrawable)?.background
        val front = (drawable as? android.graphics.drawable.AdaptiveIconDrawable)?.foreground
        if (back != null && front != null) {
            val bitmap = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            // The layers are half as big again as the part that shows, a quarter over on every side.
            val over = px / 4
            for (layer in listOf(back, front)) {
                layer.setBounds(-over, -over, px + over, px + over)
                layer.draw(canvas)
            }
            bitmap.asImageBitmap() to true
        } else {
            drawable.toBitmap(px, px).asImageBitmap() to false
        }
    }.getOrNull()

/**
 * [count] colours for Home's app folders, each unlike the kinds of file and the accent already on Home and
 * unlike each other, yet of the skin: each takes the typical strength and lightness of the skin's own file
 * colours, and a hue from the middle of the widest gap left between the hues in use.
 */
private fun ownColours(colors: app.strata.skin.SkinColors, count: Int): List<Color> {
    if (count <= 0) return emptyList()
    fun hsl(c: Color) = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(), it) }
    val kinds = listOf(colors.kindImage, colors.kindVideo, colors.kindAudio, colors.kindDocument, colors.kindApp, colors.kindArchive)
    val used = (kinds + colors.accent).map(::hsl).filter { it[1] > 0.15f }.map { it[0] }.toMutableList()
    val looks = kinds.map(::hsl)
    val sat = looks.map { it[1] }.sorted()[looks.size / 2].coerceAtLeast(0.35f)
    val light = looks.map { it[2] }.sorted()[looks.size / 2]
    return List(count) {
        val hue = if (used.isEmpty()) 210f else {
            val sorted = used.sorted()
            // The widest gap round the colour wheel, and its middle.
            var best = 0f
            var at = 0f
            for (i in sorted.indices) {
                val from = sorted[i]
                val to = if (i + 1 < sorted.size) sorted[i + 1] else sorted[0] + 360f
                if (to - from > best) { best = to - from; at = (from + (to - from) / 2f) % 360f }
            }
            at
        }
        used += hue
        Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hue, sat, light)))
    }
}

/** One app's media folder on Home: the app's own icon, or a badge for the camera, screenshots and the like. */
@Composable
private fun SourceItem(source: AppSource, textColor: Color, modifier: Modifier = Modifier, own: Color, onRemove: () -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = app.strata.feel.LocalHaptics.current
    val context = LocalContext.current
    val icon = remember(source.packageName) { source.packageName?.let { appIconFor(context, it, 168) } }
    val press = rememberPressFeel(rest = 16.dp, held = 10.dp, squeezeTo = 0.93f)
    val size = homeBadge() - 2.dp
    Column(
        modifier
            .squeeze(press)
            .clip(RoundedCornerShape(press.corner))
            .combinedClickable(
                interactionSource = press.interaction,
                indication = LocalIndication.current,
                onLongClick = { haptics.tap(); menu = true },
                onLongClickLabel = "More",
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            // The app's own icon keeps its colours, cut to the skin's badge shape like the badges beside it.
            val shape = LocalSkin.current.skin.layout.iconShape
                .let { if (it == app.strata.skin.IconShape.SKIN) app.strata.skin.IconShape.SQUIRCLE else it }
                .let { with(it) { toShape(size * 0.3f) } }
            Image(
                icon.first,
                contentDescription = null,
                modifier = if (icon.second) Modifier.size(size).shadow(size * 0.07f, shape).clip(shape) else Modifier.size(size),
            )
        } else {
            val (symbol, top, bottom) = when (source.label) {
                "Camera" -> Triple(Icons.Rounded.PhotoCamera, Color(0xFF4FB6FF), Color(0xFF1F7AEC))
                "Screenshots" -> Triple(Icons.Rounded.Screenshot, Color(0xFFA98BF5), Color(0xFF6C47D9))
                "Screen recordings" -> Triple(Icons.Rounded.Videocam, Color(0xFFFF8A5C), Color(0xFFF2512A))
                "Bluetooth" -> Triple(Icons.Rounded.Bluetooth, Color(0xFF5C9DFF), Color(0xFF2A5BE0))
                else -> Triple(Icons.Rounded.Folder, Color(0xFFFFC53D), Color(0xFFF68B0B))
            }
            // A colour of its own made from the skin's (see [ownColours]). A gradient skin keeps the bright pairs.
            val tint = own
            val gradient = LocalSkin.current.skin.layout.iconStyle == app.strata.skin.IconStyle.GRADIENT
            VividBadge(Tile(source.label, "", symbol, if (gradient) top else tint, {}, vivid = if (gradient) top to bottom else null, symbol = symbol), size)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            source.label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Remove from Home") },
                leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                onClick = { menu = false; onRemove() },
            )
        }
    }
}

/** The last tile of the card: add a folder of your own. */
@Composable
private fun AddSourceItem(tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val press = rememberPressFeel(rest = 16.dp, held = 10.dp, squeezeTo = 0.93f)
    val size = 52.dp
    Column(
        modifier
            .squeeze(press)
            .clip(RoundedCornerShape(press.corner))
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val shape = with(app.strata.skin.IconShape.SQUIRCLE) { toShape(size * 0.3f) }
        Box(Modifier.size(size).clip(shape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
        }
        Spacer(Modifier.height(6.dp))
        Text("Add", style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}


/** The shortcut tiles on Home, by their labels, for arranging them. */
// Nearby share left Home at the owner's wish: a selection's Quick Share uses the phone's own.
private val SHORTCUTS = listOf("Clean up", "Installed apps", "Analyser", "Vault")

private class Tile(
    val label: String,
    val note: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit,
    /** The icon pack picture shown instead of [icon] when the skin uses a pack. */
    val role: IconRole? = null,
    /** The two colours of the tile's badge, lighter then deeper; null means shades of [tint]. */
    val vivid: Pair<Color, Color>? = null,
    /** The white symbol on the badge, when a rounder one than [icon] suits it. */
    val symbol: ImageVector? = null,
)

/** The skin's icon pack picture for the tile, when the skin uses a pack that has one. */
@Composable
private fun tilePicture(tile: Tile): androidx.compose.ui.graphics.ImageBitmap? {
    val set = LocalSkin.current.skin.layout.iconSet
    // Downloads only takes the pack's own Downloads picture; its plain folder looks out of place among the kinds.
    return tile.role?.let { rememberPackIcon(set, it, exact = it == IconRole.FOLDER_DOWNLOAD) }
}

/** The skin draws its own icons (a pack), so a tile the pack has no picture for should be a bare symbol too. */
@Composable
private fun skinHasPack(): Boolean = rememberPackIcon(LocalSkin.current.skin.layout.iconSet, IconRole.FOLDER) != null

/**
 * A tile's badge, drawn the way the skin draws its file icons (Skins › Customise › icons), as Refile's Home
 * follows its skin:
 * - Tonal: a pale wash of the tile's colour with the symbol in that colour.
 * - Solid: the colour, flat, with the symbol in white.
 * - Ring: a thin ring and the symbol in the colour.
 * - None: the symbol alone, a little larger.
 * - Gradient: a vivid colour deepening toward one corner, the symbol in white, slightly raised, like the
 *   category icons of the OnePlus and Samsung file managers.
 * The shape is the skin's badge shape; "the skin's corners" keeps the rounded square.
 */
@Composable
private fun VividBadge(tile: Tile, size: Dp) {
    val active = LocalSkin.current
    val layout = active.skin.layout
    val dark = active.colors.isDark
    val (top, bottom) = tile.vivid ?: (lerp(tile.tint, Color.White, 0.18f) to lerp(tile.tint, Color.Black, 0.12f))
    val shape = layout.iconShape.let { if (it == app.strata.skin.IconShape.SKIN) app.strata.skin.IconShape.SQUIRCLE else it }
        .let { with(it) { toShape(size * 0.3f) } }
    val symbol = tile.symbol ?: tile.icon
    // The tile's colour as the skin gives it (a file kind's colour for the categories), made to read on the page.
    val ink = if (dark) lerp(tile.tint, Color.White, 0.25f) else lerp(tile.tint, Color.Black, 0.08f)
    when (layout.iconStyle) {
        app.strata.skin.IconStyle.GRADIENT -> Box(
            Modifier
                .size(size)
                .shadow(elevation = size * 0.07f, shape = shape, ambientColor = bottom, spotColor = bottom)
                .clip(shape)
                .background(Brush.linearGradient(listOf(top, bottom)))
                // A soft light from the top, so the tile reads as slightly raised rather than flat.
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(symbol, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
        }
        app.strata.skin.IconStyle.FILLED -> Box(
            Modifier.size(size).clip(shape).background(tile.tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(symbol, contentDescription = null, tint = if (tile.tint.luminance() > 0.6f) Color.Black else Color.White, modifier = Modifier.size(size * 0.5f))
        }
        app.strata.skin.IconStyle.OUTLINED -> Box(
            Modifier.size(size).clip(shape).border(1.5.dp, ink.copy(alpha = 0.7f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(symbol, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.46f))
        }
        app.strata.skin.IconStyle.PLAIN -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(symbol, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.72f))
        }
        else -> Box(
            // Tonal: Refile's look. How strong the wash is follows the skin's badge strength.
            Modifier.size(size).clip(shape)
                .background(tile.tint.copy(alpha = ((if (dark) 0.24f else 0.15f) * layout.badgeStrength).coerceIn(0.06f, 0.5f))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(symbol, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.46f))
        }
    }
}

/** The tile's icon: the skin's pack picture when it has one, else the symbol in the tile's colour. */
@Composable
private fun TileIcon(tile: Tile, size: Dp) {
    val picture = tilePicture(tile)
    if (picture != null) {
        Image(picture, contentDescription = null, modifier = Modifier.size(size * 1.3f))
    } else {
        Icon(tile.icon, contentDescription = null, tint = tile.tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun TileCard(tile: Tile, modifier: Modifier = Modifier) {
    val active = LocalSkin.current
    val colors = active.colors
    // The same corners as every other card on Home, so the page reads as one family of shapes.
    val corner = active.skin.shape.card.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.6f, squeezeTo = 0.95f)
    Row(
        modifier
            .squeeze(press)
            .skinCard(press.corner)
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = tile.onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val picture = tilePicture(tile)
        if (picture != null) {
            Image(picture, contentDescription = null, modifier = Modifier.size(40.dp))
        } else {
            VividBadge(tile, 40.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // Shrinks a step at a time to fit rather than cutting the title off ("Storage ana…").
            Text(
                tile.label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.bodyLarge.fontSize),
            )
            Text(tile.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One kind of file as a round badge with its name and count under it. */
@Composable
private fun TileBadge(tile: Tile, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    val press = rememberPressFeel(rest = 22.dp, held = 14.dp, squeezeTo = 0.93f)
    Column(
        modifier
            .squeeze(press)
            .clip(RoundedCornerShape(press.corner))
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = tile.onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val picture = tilePicture(tile)
        if (picture != null) {
            Image(picture, contentDescription = null, modifier = Modifier.size(homeBadge()))
        } else if (tile.role != null && skinHasPack()) {
            // Packs made from MiXplorer themes have no Downloads icon: a bare symbol in the accent sits with
            // the pack's bare icons instead of being the one boxed tile.
            Box(Modifier.size(homeBadge()), contentAlignment = Alignment.Center) {
                Icon(tile.symbol ?: tile.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(homeBadge() * 0.72f))
            }
        } else {
            VividBadge(tile, homeBadge())
        }
        Spacer(Modifier.height(8.dp))
        FitText(tile.label, MaterialTheme.typography.bodyMedium, colors.text)
        FitText(tile.note, MaterialTheme.typography.labelSmall, colors.textSecondary)
    }
}

/**
 * One line that shrinks a little, to 70% at most, rather than be cut short: at the largest text sizes
 * "Documents" and "Recycle bin" would otherwise end in "…" under their badges.
 */
@Composable
private fun FitText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color) {
    var scale by remember(text) { mutableStateOf(1f) }
    var ready by remember(text) { mutableStateOf(false) }
    Text(
        text,
        style = style.copy(fontSize = style.fontSize * scale),
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = if (scale <= 0.7f) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { layout ->
            if (layout.hasVisualOverflow && scale > 0.7f) scale = (scale - 0.06f).coerceAtLeast(0.7f) else ready = true
        },
        // Hidden while it finds its size, so it doesn't flicker through the steps.
        modifier = Modifier.graphicsLayer { alpha = if (ready) 1f else 0f },
    )
}

/** One volume: how much is used, counting up, over a bar split by kind of file. */
@Composable
private fun VolumeCard(volume: Volume, scan: StorageScan?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val motion = LocalMotion.current
    val corner = active.skin.shape.card.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.7f, squeezeTo = 0.98f)
    // 0 to 1 once: the number counts up and the bar fills while it runs.
    val grow by animateFloatAsState(if (volume.total > 0) 1f else 0f, motion.effect<Float>(900), label = "storage")
    val segments = remember(volume, scan, colors) { segments(volume, scan, colors) }
    Column(
        modifier
            .fillMaxWidth()
            .squeeze(press)
            .skinCard(press.corner)
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(volume.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                if (volume.needsPicker) "Tap to open" else "${app.strata.settings.Sizes.short(context, volume.free)} free",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                if (volume.needsPicker) "Plugged in" else app.strata.settings.Sizes.short(context, (volume.used * grow).toLong()),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.text,
            )
            if (!volume.needsPicker) Text(
                "  used of ${app.strata.settings.Sizes.short(context, volume.total)}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        val track = colors.line.copy(alpha = 0.5f)
        Canvas(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50))) {
            drawRect(track)
            var x = 0f
            for ((fraction, color) in segments) {
                val width = size.width * fraction * grow
                drawRect(color, topLeft = Offset(x, 0f), size = Size(width, size.height))
                x += width
            }
        }
    }
}

/** The used part of the bar as fractions of the whole volume: each kind of file, then everything else. */
private fun segments(volume: Volume, scan: StorageScan?, colors: SkinColors): List<Pair<Float, Color>> {
    if (volume.total <= 0) return emptyList()
    val total = volume.total.toFloat()
    if (scan == null) return listOf(volume.used / total to colors.accent)
    val parts = Category.entries.map { scan.total(it).bytes to it.kind().color(colors) }.filter { it.first > 0 }
    val known = parts.sumOf { it.first }
    // Apps, system files and whatever belongs to no kind.
    val rest = (volume.used - known).coerceAtLeast(0)
    return parts.map { it.first / total to it.second } + (rest / total to colors.textSecondary.copy(alpha = 0.55f))
}

/** A file row for the home lists: icon, name, then size, date and where it is. */
@Composable
internal fun HomeFileRow(
    entry: FileEntry,
    selected: Boolean,
    modifier: Modifier = Modifier,
    showFolder: Boolean = false,
    /** The row's shape in a joined list. Null draws the row as a card of its own. */
    join: RoundedCornerShape? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val corner = active.skin.shape.card.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.6f, squeezeTo = 0.98f)
    val (nameColor, detailColor) = rowTextColors(selected)
    val details = remember(entry.path, entry.size, entry.lastModified, showFolder) {
        if (showFolder) "${entry.details(context)}\n${Paths.parent(entry.path) ?: "/"}" else entry.details(context)
    }
    Row(
        modifier
            .fillMaxWidth()
            .squeeze(press)
            .then(if (join != null) Modifier.joinedRow(join) else Modifier.skinCard(press.corner))
            .selectedLook(selected, join ?: RoundedCornerShape(press.corner))
            .pressable(press.interaction, onClick, onLongClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindIcon(entry, selected, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge,
                color = nameColor,
                fontWeight = if (active.skin.layout.boldNames) FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = detailColor,
                maxLines = if (showFolder) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.pressable(
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
): Modifier = combinedClickable(
    interactionSource = interaction,
    indication = LocalIndication.current,
    onClick = onClick,
    onLongClick = onLongClick,
)

/**
 * The badge columns chosen in Arrange Home, but no more than three when the phone's text is set very large,
 * so names such as "Documents" and "Recycle bin" still fit under their badges.
 */
@Composable
private fun fitColumns(): Int =
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) minOf(HomeArrange.columns, 3) else HomeArrange.columns

/** Dropbox's own five-diamond mark, so it isn't mistaken for OneDrive's cloud or the Archives box. */
private val DropboxMark: ImageVector by lazy {
    ImageVector.Builder("Dropbox", 24.dp, 24.dp, 30f, 30f).addGroup(translationX = 3f, translationY = 3f).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M6 1.807L0 5.629l6 3.822 6.001-3.822L6 1.807zM18 1.807l-6 3.822 6 3.822 6-3.822-6-3.822z" +
                "M0 13.274l6 3.822 6.001-3.822L6 9.452l-6 3.822zM18 9.452l-6 3.822 6 3.822 6-3.822-6-3.822z" +
                "M6 18.371l6.001 3.822 6-3.822-6-3.822L6 18.371z",
        ),
        fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
    ).clearGroup().build()
}

/** The look of each kind of connection on Home: a symbol and its two badge colours. */
private fun netLook(kind: app.strata.net.NetKind): Triple<ImageVector, Color, Color> = when (kind) {
    app.strata.net.NetKind.GDRIVE -> Triple(Icons.Rounded.AddToDrive, Color(0xFF4FB6FF), Color(0xFF1A73E8))
    app.strata.net.NetKind.DROPBOX -> Triple(DropboxMark, Color(0xFF5C9DFF), Color(0xFF0061FE))
    app.strata.net.NetKind.ONEDRIVE -> Triple(Icons.Rounded.Cloud, Color(0xFF52B4F5), Color(0xFF0A6CCB))
    app.strata.net.NetKind.DOCUMENTS -> Triple(Icons.Rounded.Cloud, Color(0xFF8C9BFF), Color(0xFF4B5BE0))
    app.strata.net.NetKind.S3 -> Triple(Icons.Rounded.Storage, Color(0xFFFFB04D), Color(0xFFE8730C))
    else -> Triple(Icons.Rounded.Dns, Color(0xFF9AA8B6), Color(0xFF5F6E7E))
}

/**
 * Cloud drives and network places on Home. Each saved one is a card like the phone's own storage, with
 * how full it is when the service says; the usual clouds not set up yet are badges that lead to setting one up.
 */
@Composable
private fun CloudCard(onOpenFolder: (String) -> Unit, onOpenNetwork: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val data by remember { app.strata.net.Net.init(context); app.strata.net.Net.store.data }.collectAsStateWithLifecycle()
    // Drives handed over by Android's chooser (USB, SD) are shown with Storage, not here.
    val saved = data.connections.filter { it.kind != app.strata.net.NetKind.DOCUMENTS || it.host.contains("cloud", true) || it.host.contains("drive", true) }
    // Colours of the skin's, each unlike the tiles above; the first few go to the app folders, so these start after.
    val gradient = LocalSkin.current.skin.layout.iconStyle == app.strata.skin.IconStyle.GRADIENT
    val own = remember(colors, saved.size) { ownColours(colors, 4 + saved.size + 4).drop(4) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Each connection's own "Show on Home" switch decides.
        for ((i, c) in saved.filter { it.showOnHome }.withIndex()) {
            CloudSpaceCard(c, own.getOrElse(i) { colors.accent }, gradient) { onOpenFolder(app.strata.net.Net.ROOT + "/" + c.name) }
        }
        val unsaved = listOf(
            app.strata.net.NetKind.GDRIVE to "Google Drive",
            app.strata.net.NetKind.DROPBOX to "Dropbox",
            app.strata.net.NetKind.ONEDRIVE to "OneDrive",
        ).filter { (kind, _) -> saved.none { it.kind == kind } }.mapIndexed { i, (kind, name) ->
            val (symbol, light, deep) = netLook(kind)
            val tint = own.getOrElse(saved.size + i) { colors.accent }
            Tile(label = name, note = "Sign in", icon = symbol, tint = if (gradient) deep else tint, vivid = if (gradient) light to deep else null, symbol = symbol, onClick = {
                // "Sign in" means sign in: the Network screen opens with the service's own page on its way.
                app.strata.net.Net.pendingSignIn.value = kind
                onOpenNetwork()
            })
        } + (if (saved.any { it.kind in setOf(app.strata.net.NetKind.SMB, app.strata.net.NetKind.FTP, app.strata.net.NetKind.SFTP, app.strata.net.NetKind.WEBDAV) }) emptyList() else {
            val (symbol, light, deep) = netLook(app.strata.net.NetKind.SMB)
            // A PC or NAS is plain kit: the skin's quiet colour, not one of the bright ones.
            val tint = colors.textSecondary
            listOf(Tile(label = "PC or NAS", note = "Network share", icon = symbol, tint = if (gradient) deep else tint, vivid = if (gradient) light to deep else null, symbol = symbol, onClick = onOpenNetwork))
        })
        Column(Modifier.fillMaxWidth().skinCard().padding(top = 12.dp, bottom = 10.dp)) {
            val cloudFolded = HomeFolds.folded(context, "cloud")
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FoldTitle(if (saved.isEmpty()) "Cloud and network" else "Add more", cloudFolded, Modifier.weight(1f)) {
                    HomeFolds.toggle(context, "cloud")
                }
                TextButton(onClick = onOpenNetwork, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = !cloudFolded,
                enter = androidx.compose.animation.expandVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeOut(),
            ) {
                Column {
                    for (row in unsaved.chunked(fitColumns())) {
                        CentredRow(row.size, Modifier.padding(horizontal = 4.dp)) { for (tile in row) TileBadge(tile, Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** One saved cloud or network place, drawn like the phone's storage: name, how much is used, and a bar. */
@Composable
private fun CloudSpaceCard(config: app.strata.net.NetConfig, own: Color, gradient: Boolean, onClick: () -> Unit) {
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val motion = LocalMotion.current
    val corner = active.skin.shape.card.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.7f, squeezeTo = 0.98f)
    val look = netLook(config.kind)
    val symbol = look.first
    // A gradient skin keeps the service's bright pair; any other draws the badge and bar in the skin's colour.
    val light = if (gradient) look.second else own
    val deep = if (gradient) look.third else own
    // Null while asking; a failed or unsupported answer is shown as such, never as an error.
    val space by produceState<Result<app.strata.vfs.StorageSpace?>?>(null, config.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { kotlinx.coroutines.withTimeout(15_000) { Operations.fs.space(app.strata.net.Net.ROOT + "/" + config.name) } }
        }
    }
    val known = space?.getOrNull()
    val total = known?.total?.takeIf { it > 0 }
    val grow by animateFloatAsState(if (known != null) 1f else 0f, motion.effect<Float>(900), label = "cloud space")
    Column(
        Modifier
            .fillMaxWidth()
            .squeeze(press)
            .skinCard(press.corner)
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VividBadge(Tile(config.name, "", symbol, deep, {}, vivid = if (gradient) light to deep else null, symbol = symbol), 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(config.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(
                when {
                    space == null -> "Checking…"
                    total != null -> "${app.strata.settings.Sizes.short(context, known.free ?: 0)} free"
                    known != null -> "No limit"
                    else -> config.kind.label
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                if (known != null) app.strata.settings.Sizes.short(context, (known.used * grow).toLong()) else "Open",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.text,
            )
            Text(
                when {
                    total != null -> "  used of ${app.strata.settings.Sizes.short(context, total)}"
                    known != null -> "  used"
                    space == null -> ""
                    else -> "  ${config.kind.label}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (total != null) {
            Spacer(Modifier.height(12.dp))
            val track = colors.line.copy(alpha = 0.5f)
            val fraction = (known.used.toFloat() / total).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50))) {
                drawRect(track)
                drawRect(Brush.horizontalGradient(listOf(light, deep)), size = Size(size.width * fraction * grow, size.height))
            }
        }
    }
}

/** Which of Home's cards are folded down to their title. Kept between visits. */
private object HomeFolds {
    private val state = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    private var loaded = false

    private fun prefs(context: android.content.Context) = context.getSharedPreferences("home_folds", android.content.Context.MODE_PRIVATE)

    fun folded(context: android.content.Context, key: String): Boolean {
        if (!loaded) {
            loaded = true
            prefs(context).all.forEach { (k, v) -> if (v is Boolean) state[k] = v }
        }
        return state[key] == true
    }

    fun toggle(context: android.content.Context, key: String) {
        val now = !folded(context, key)
        state[key] = now
        prefs(context).edit().putBoolean(key, now).apply()
    }
}

/** A card's title that folds the card away or opens it again, with a chevron that turns to show which. */
@Composable
private fun FoldTitle(title: String, folded: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (folded) -90f else 0f, LocalMotion.current.effect<Float>(200), label = "fold")
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = if (folded) "Show $title" else "Hide $title", onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Icon(
            Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = LocalSkin.current.colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp).size(20.dp).graphicsLayer { rotationZ = turn },
        )
    }
}

/** A row of up to four equal cells; a short row is centred, with the same cell width as a full one. */
@Composable
private fun CentredRow(count: Int, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth()) {
        val gap = (fitColumns() - count).coerceAtLeast(0) / 2f
        if (gap > 0f) Spacer(Modifier.weight(gap))
        content()
        if (gap > 0f) Spacer(Modifier.weight(gap))
    }
}

/** The badge size on Home's cards, gliding to its new value when a pinch changes how many sit in a row. */
@Composable
private fun homeBadge(): androidx.compose.ui.unit.Dp =
    androidx.compose.animation.core.animateDpAsState(HomeArrange.badge, LocalMotion.current.spatial(), label = "home badge").value


/** "1 copy was stopped part way", with Go on, a look at Transfers, and Later to put it away. */
@Composable
private fun InterruptedCard(count: Int, title: String, into: String, onGoOn: () -> Unit, onSee: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    Column(modifier.fillMaxWidth().skinCard().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Text(
            if (count == 1) "A transfer was stopped part way" else "$count transfers were stopped part way",
            style = MaterialTheme.typography.titleSmall, color = colors.text,
        )
        Text(
            "$title into $into. It can pick up where it stopped.",
            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onLater) { Text("Later") }
            if (count > 1) TextButton(onClick = onSee) { Text("See all") }
            TextButton(onClick = onGoOn) { Text("Go on") }
        }
    }
}
