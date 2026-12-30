package app.strata.home

import app.strata.browser.saysPicked
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.graphicsLayer
import app.strata.feel.pinchSteps
import app.strata.motion.MovingDialog
import app.strata.skin.Corner
import app.strata.skin.pillShape
import java.text.NumberFormat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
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
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asAndroidBitmap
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
    var arranging by remember { mutableStateOf(false) }
    // Arranging Home on the page itself: hold a card, then drag the cards and tap their eyes.
    var arrangeMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val homeDrag = remember { HomeDrag() }
    // Home's two pages: the files, and every tool.
    var tab by HomePage.shown
    // A tool that works on picked files, tapped in Tools: says where to find it.
    var toolHelp by remember { mutableStateOf<Pair<String, String>?>(null) }
    androidx.activity.compose.BackHandler(arrangeMode || tab == 1) { if (arrangeMode) arrangeMode = false else tab = 0 }
    var addingSource by remember { mutableStateOf(false) }
    var sourcesFound by remember { mutableStateOf(emptyList<AppSource>()) }
    HomeArrange.load(context)
    HomeSources.load(context)
    // The clouds and servers of Home, each a card of its own. Drives handed over by Android's chooser (USB, SD) are shown with Storage.
    val netData by remember { app.strata.net.Net.init(context); app.strata.net.Net.store.data }.collectAsStateWithLifecycle()
    val clouds = remember(netData) {
        netData.connections.filter { it.kind != app.strata.net.NetKind.DOCUMENTS || it.host.contains("cloud", true) || it.host.contains("drive", true) }
    }
    val homeParts = remember(clouds) {
        // New clouds get their place first, so they are never drawn at the end for a moment.
        HomeArrange.noticeClouds(context, clouds.map { it.id })
        HomeArrange.parts(clouds.map { it.id to it.name })
    }
    // Hidden by its eye in Arrange Home, or by "Show on Home" in the connection's own settings.
    fun hiddenOnHome(id: String) = id in HomeArrange.sections.hidden || clouds.any { HomeArrange.cloudId(it.id) == id && !it.showOnHome }
    fun showOnHome(id: String, show: Boolean) {
        val cloud = clouds.firstOrNull { HomeArrange.cloudId(it.id) == id }
        // One answer in both places: the connection's own switch follows the eye.
        if (cloud != null && cloud.showOnHome != show) app.strata.net.Net.store.save(cloud.copy(showOnHome = show))
        if (cloud == null || show) HomeArrange.setSections(context, HomeArrange.sections.shown(id, show))
    }
    val shownParts = HomeArrange.sections.sorted(homeParts) { it.id }.filter { !hiddenOnHome(it.id) }
    val pinned = remember { app.strata.Prefs(context).bookmarks }
    val pinnedGroups = remember { app.strata.Prefs(context).bookmarkGroups }

    DisposableEffect(Unit) {
        vm.setVisible(true)
        onDispose { vm.setVisible(false) }
    }
    val undoContext = LocalContext.current
    LaunchedEffect(Unit) { Operations.finished.collect { app.strata.ops.sayDone(undoContext, snackbar, it) } }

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
                        // Stays while arranging, so Done is always in reach.
                        scrollBehavior = if (arrangeMode) null else collapse,
                        // The same menu button as in folders: the sideways swipe still works, but needn't be known.
                        navigationIcon = {
                            if (!arrangeMode) app.strata.browser.LocalOpenPanel.current?.let { open ->
                                IconButton(onClick = open) { PackIcon(IconRole.MENU, Icons.Filled.Menu, contentDescription = "Menu") }
                            }
                        },
                        title = {
                            Text(barTitle(if (arrangeMode) "Arrange Home" else if (tab == 1) "Tools" else "Strata"), fontWeight = FontWeight.SemiBold)
                        },
                        actions = {
                            if (arrangeMode) {
                                TextButton(colors = app.strata.skin.barTextButtonColors(), onClick = { HomeArrange.reset(context); for (c in clouds) if (!c.showOnHome) app.strata.net.Net.store.save(c.copy(showOnHome = true)) }) { Text("Reset") }
                                TextButton(colors = app.strata.skin.barTextButtonColors(), onClick = { arrangeMode = false }) { Text("Done", fontWeight = FontWeight.SemiBold) }
                            } else {
                            if (app.strata.settings.Features.on(app.strata.settings.Feature.NETWORK)) {
                                IconButton(onClick = onOpenNetwork) { Icon(Icons.Filled.Router, contentDescription = "Network") }
                            }
                            // The recycle bin is among the categories below, so it has no button here.
                            // Elevated access is a Power user tool. In Simple mode it is only in the side panel's Tools (while it is on).
                            if (app.strata.settings.AppSettings.power && app.strata.settings.Features.on(app.strata.settings.Feature.ELEVATED)) {
                                IconButton(onClick = onOpenElevated) { Icon(Icons.Filled.Security, contentDescription = "Elevated access") }
                            }
                            // Transfers is the only thing Home's bar needs beyond these: Skins and Settings sit at the
                            // bottom of the side panel, Arrange Home at the end of the page, and pulling Home down scans again.
                            // A dot on it while something is copying or moving.
                            IconButton(onClick = onOpenTransfers) {
                                androidx.compose.material3.BadgedBox(badge = { if (operation != null) androidx.compose.material3.Badge(containerColor = colors.accent) }) {
                                    Icon(Icons.Filled.SyncAlt, contentDescription = if (operation != null) "Transfers, one running" else "Transfers")
                                }
                            }
                            }
                        },
                    )
                    if (state.scanning || operation != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = Color.Transparent)
                    }
                }
            },
            bottomBar = { if (!arrangeMode) HomeTabs(tab) { tab = it } },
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
            if (tab == 1 && !arrangeMode) {
                val storagePath = storage ?: android.os.Environment.getExternalStorageDirectory().path
                var aiNames by remember { mutableStateOf(false) }
                var localSend by remember { mutableStateOf(false) }
                if (localSend) app.strata.tools.LocalSendDialog(emptyList()) { localSend = false }
                if (aiNames) app.strata.ai.AiNamingDialog(onDismiss = { aiNames = false })
                fun needsFiles(tool: String, how: String): () -> Unit = { toolHelp = tool to how }
                val featureOn = app.strata.settings.Features::on
                val tools = buildList {
                    if (featureOn(app.strata.settings.Feature.CLEANUP)) add(Tile("Clean up", "Free up space", Icons.Filled.CleaningServices, colors.accent2, { onOpenFiles(FilesView.CLEANUP) }, vivid = Color(0xFF5CC8FF) to Color(0xFF2A8DF0), symbol = Icons.Rounded.CleaningServices))
                    if (featureOn(app.strata.settings.Feature.ANALYSER)) add(Tile("Analyser", "Space by folder", Icons.Filled.DonutLarge, colors.accent, onOpenAnalyzer, vivid = Color(0xFFFFA24D) to Color(0xFFEE6A1B), symbol = Icons.Rounded.DonutLarge))
                    if (featureOn(app.strata.settings.Feature.APPS)) add(Tile("Installed apps", "Back up, remove", Icons.Filled.Apps, colors.accent3, onOpenApps, vivid = Color(0xFF8C9BFF) to Color(0xFF4B5BE0), symbol = Icons.Rounded.Apps))
                    if (featureOn(app.strata.settings.Feature.VAULT)) add(Tile("Vault", "Locked files", Icons.Filled.Lock, colors.accent2, onOpenVault, vivid = Color(0xFF8FA3B8) to Color(0xFF55697F), symbol = Icons.Rounded.Lock))
                    add(Tile("Transfers", "Copy and move", Icons.Filled.SyncAlt, colors.accent, onOpenTransfers, vivid = Color(0xFF5FD67B) to Color(0xFF239B4E), symbol = Icons.Rounded.SyncAlt))
                    if (featureOn(app.strata.settings.Feature.SHARING)) add(
                        Tile(
                            "Share this phone", "Web, FTP, SFTP", Icons.Filled.Share, colors.accent3,
                            { app.strata.net.Net.pendingShare.value = true; onOpenNetwork() },
                            vivid = Color(0xFFFF8A5C) to Color(0xFFF2512A), symbol = Icons.Rounded.Share,
                        ),
                    )
                    if (featureOn(app.strata.settings.Feature.LOCALSEND)) add(Tile("LocalSend", "Nearby devices", Icons.Rounded.Devices, colors.accent2, { localSend = true }, vivid = Color(0xFF35C9C1) to Color(0xFF0E9AA7), symbol = Icons.Rounded.Devices))
                    if (featureOn(app.strata.settings.Feature.CAST)) add(
                        Tile(
                            "Play on a TV", app.strata.net.Casting.tv?.let { "On ${it.name}" } ?: "Over Wi-Fi", Icons.Rounded.Tv, colors.accent3,
                            { if (app.strata.net.Casting.tv != null) app.strata.net.Casting.open = true else toolHelp = "Play on a TV" to "Open a folder and select films, songs or photos. Then tap More and pick Play on a TV. The film, photo and music players have it too." },
                            vivid = Color(0xFF9C8CFF) to Color(0xFF6A4BE0), symbol = Icons.Rounded.Tv,
                        ),
                    )
                    if (featureOn(app.strata.settings.Feature.NETWORK)) add(Tile("Network", "Cloud and servers", Icons.Filled.Router, colors.accent, onOpenNetwork, vivid = Color(0xFF4FB6FF) to Color(0xFF1F7AEC), symbol = Icons.Rounded.Cloud))
                    add(Tile("Recycle bin", binNote(), Icons.Filled.Delete, colors.textSecondary, onOpenTrash, role = IconRole.TRASH, vivid = Color(0xFFFF7B7B) to Color(0xFFD93C3C), symbol = Icons.Rounded.Delete))
                    if (featureOn(app.strata.settings.Feature.COMPARE)) add(Tile("Compare", "Files or folders", Icons.Rounded.Compare, colors.accent2, needsFiles("Compare", "Open a folder and select two files or two folders. Then tap More and pick Compare."), vivid = Color(0xFFFF6FA5) to Color(0xFFE0267A), symbol = Icons.Rounded.Compare))
                    add(Tile("Rename all", "Many files at once", Icons.Rounded.FormatListNumbered, colors.accent3, needsFiles("Rename all", "Open a folder and select the files to rename. Then tap More and pick Rename all."), vivid = Color(0xFFFFC53D) to Color(0xFFF68B0B), symbol = Icons.Rounded.FormatListNumbered))
                    if (featureOn(app.strata.settings.Feature.JOIN_PDF)) add(Tile("Join PDFs", "Into one file", Icons.Rounded.PictureAsPdf, colors.error, needsFiles("Join PDFs", "Open a folder and select two or more PDFs. Then tap More and pick Join PDFs."), vivid = Color(0xFFFF7B7B) to Color(0xFFD93C3C), symbol = Icons.Rounded.PictureAsPdf))
                    if (featureOn(app.strata.settings.Feature.AI_NAMES)) add(Tile("AI names", "Suggest names", Icons.Rounded.AutoAwesome, colors.accent, { aiNames = true }, vivid = Color(0xFFA98BF5) to Color(0xFF6C47D9), symbol = Icons.Rounded.AutoAwesome))
                    add(Tile("Skins", "Looks and icons", Icons.Filled.Palette, colors.accent2, onOpenSkins, vivid = Color(0xFF35C9C1) to Color(0xFF0E9AA7), symbol = Icons.Rounded.Palette))
                    add(Tile("Settings", "App options", Icons.Rounded.Settings, colors.textSecondary, onOpenFeel, vivid = Color(0xFF8FA3B8) to Color(0xFF55697F), symbol = Icons.Rounded.Settings))
                    // Power user tools, as in the side panel.
                    if (app.strata.settings.AppSettings.power) {
                        if (featureOn(app.strata.settings.Feature.ELEVATED)) add(Tile("Elevated", "Root, Shizuku", Icons.Filled.Security, colors.accent, onOpenElevated, vivid = Color(0xFF6B7280) to Color(0xFF3F4652), symbol = Icons.Rounded.Security))
                        if (featureOn(app.strata.settings.Feature.TERMINAL)) add(Tile("Terminal", "Run commands", Icons.Rounded.Terminal, colors.accent2, { app.strata.shell.ShellNav.terminal(storagePath) }, vivid = Color(0xFF6B7280) to Color(0xFF3F4652), symbol = Icons.Rounded.Terminal))
                        if (featureOn(app.strata.settings.Feature.TERMINAL)) add(Tile("Logcat", "The phone's log", Icons.Rounded.BugReport, colors.accent3, { app.strata.shell.ShellNav.logcat() }, vivid = Color(0xFF6B7280) to Color(0xFF3F4652), symbol = Icons.Rounded.BugReport))
                    }
                }
                // Two tiles to a row on a phone, more on a wide screen; one when the phone's text is very large.
                val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
                val across = when {
                    androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f -> 1
                    wide >= 840 -> 4
                    wide >= 600 -> 3
                    else -> 2
                }
                Column(
                    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (row in tools.chunked(across)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (tile in row) TileCard(tile, Modifier.weight(1f))
                            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                toolHelp?.let { (tool, how) ->
                    MovingDialog(
                        onDismissRequest = { toolHelp = null },
                        title = { Text(tool) },
                        text = { Text(how) },
                        confirmButton = { TextButton(onClick = { toolHelp = null; onOpenFolder(storagePath) }) { Text("Open files") } },
                        dismissButton = { TextButton(onClick = { toolHelp = null }) { Text("Close") } },
                    )
                }
            } else {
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
            // A phone has two lanes, so a small card takes half the width, while arranging too; Lines is one list.
            val homeColumns = if (!arrangeMode && HomeArrange.view == HomeView.LINES) 1 else 2
            val holdClaim = remember { BooleanArray(1) }
            val homeGrid = rememberHomeLanesState()
            // A page that fits the screen can't be scrolled back to bring the title bar out again, so it comes by itself.
            val fits by remember { androidx.compose.runtime.derivedStateOf { homeGrid.scroll.maxValue == 0 } }
            LaunchedEffect(fits) {
                if (fits) {
                    collapse.state.heightOffset = 0f
                    collapse.state.contentOffset = 0f
                }
            }
            val transfers by app.strata.ops.TransferLog.records.collectAsStateWithLifecycle()
            var seenStopped by remember { mutableStateOf(context.getSharedPreferences("home", android.content.Context.MODE_PRIVATE).getLong("seenStopped", 0L)) }
            // Each size step zooms everything on the cards (text, badges, tiles) along with the badges to a row,
            // as a folder's pinch does. Very large phone text keeps the zoom at or below the usual size.
            val outer = androidx.compose.ui.platform.LocalDensity.current
            val zoomTo = if (outer.fontScale >= 1.5f) minOf(HomeArrange.zoom, 1f) else HomeArrange.zoom
            val zoom by androidx.compose.animation.core.animateFloatAsState(zoomTo, LocalMotion.current.spatial(), label = "home zoom")
            val zoomedPadding = PaddingValues(
                start = padding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) / zoom,
                top = padding.calculateTopPadding() / zoom,
                end = padding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) / zoom,
                bottom = padding.calculateBottomPadding() / zoom,
            )
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(outer.density * zoom, outer.fontScale),
                LocalHoldClaim provides holdClaim,
            ) {
            // The kinds of file, then Downloads and the recycle bin: Home's categories, as tiles.
            val categoryTiles: @Composable () -> List<Tile> = {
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
                                note = binNote(),
                                icon = Icons.Filled.Delete,
                                tint = colors.textSecondary,
                                role = IconRole.TRASH,
                                vivid = Color(0xFFFF7B7B) to Color(0xFFD93C3C),
                                symbol = Icons.Rounded.Delete,
                                onClick = onOpenTrash,
                            ),
                        )
                        kinds + places
            }
            val openVolume: (Volume) -> Unit = { volume -> if (!volume.needsPicker) onOpenFolder(volume.path) else openDrive(volume) }
            // The line of the Lines view that is open, if any.
            var openLine by remember { mutableStateOf<String?>(null) }
            val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 840
            val homeView = HomeArrange.view
            val slide = LocalMotion.current.spatial<androidx.compose.ui.unit.IntOffset>()
            val fade = LocalMotion.current.effect<Float>(200)
            HomeLanes(
                state = homeGrid,
                lanes = homeColumns,
                slide = slide,
                fade = fade,
                // Two fingers apart make the badges on Home's cards fewer to a row and larger; together, the other way.
                // The cards swell or shrink a little under the fingers, as files do in a folder, so the size is felt
                // before it changes; a tick marks each change and a firmer one the end of the range.
                modifier = Modifier.fillMaxSize().padding(zoomedPadding)
                    .graphicsLayer { scaleX = pinchSwell; scaleY = pinchSwell }
                    // Holding a card starts arranging, the way holding an icon does on the phone's home screen.
                    .holdToArrange(!arrangeMode, holdClaim) { pinchHaptics.tick(); homeGrid.keepPlace(); arrangeMode = true }
                    .pinchSteps(pinchOn && !arrangeMode, onStretch = { pinchStretch = it }) { step, _ ->
                        val before = HomeArrange.step
                        homeGrid.keepPlace()
                        HomeArrange.setStep(context, before + step)
                        val changed = HomeArrange.step != before
                        if (changed) pinchHaptics.tick() else { homeGrid.forgetPlace(); pinchHaptics.reject() }
                        changed
                    },
            ) {
                // Each section of Home, by name; they are laid out in the order the person arranged them.
                val parts = LinkedHashMap<String, () -> Unit>()
                // The sections below say "item" as usual. While arranging, what they would add to the page is
                // gathered instead, so each section can be drawn inside one card that moves as a whole.
                val grid = this
                var into: MutableList<@Composable () -> Unit>? = null
                // The section being laid out, for the size of its cards.
                var section: String? = null
                fun full(size: CardSize) = narrow && size != CardSize.S
                fun item(key: String, content: @Composable () -> Unit) {
                    val sink = into
                    val size = section?.let { HomeArrange.cardSize(it) } ?: CardSize.M
                    if (sink != null) sink += content else grid.item(key = key, section = section, full = full(size)) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalCardSize provides size) { content() }
                    }
                }
                fun <T> itemsIndexed(list: List<T>, key: (Int, T) -> String, content: @Composable (Int, T) -> Unit) {
                    list.forEachIndexed { i, each -> item(key(i, each)) { content(i, each) } }
                }
                parts["storage"] = {
                itemsIndexed(state.volumes, key = { _, v -> "volume:${v.path}" }) { index, volume ->
                    VolumeCard(
                        volume = volume,
                        // The split by kind covers every volume together, so only show it when there is one.
                        scan = scan.takeIf { state.volumes.size == 1 },
                        onClick = { openVolume(volume) },
                        modifier = Modifier.entrance(entrance, index),
                    )
                }
                }
                // The newest files as a strip of pictures to swipe through, as in Samsung's My Files.
                parts["recent"] = {
                if (recent.isNotEmpty()) {
                    item(key = "recent") {
                        val cardSize = LocalCardSize.current
                        if (cardSize != CardSize.M) {
                            RecentCard(
                                recent, cardSize, Modifier.entrance(entrance, 1),
                                onOpen = { file ->
                                    if (!onOpenFile(file)) {
                                        openWithOtherApp(context, file)?.let { problem -> scope.launch { snackbar.showSnackbar(problem) } }
                                    }
                                },
                                onAll = { onOpenFiles(FilesView.RECENT) },
                            )
                            return@item
                        }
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
                                    val press = rememberPressFeel(rest = Corner.TILE.size, held = Corner.TILE.size * 0.6f, squeezeTo = 0.93f)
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
                        val tiles = categoryTiles()
                        // The kinds of file sit together on one card as round badges, four to a row so two rows are even.
                        Column(Modifier.fillMaxWidth().skinCard().padding(horizontal = 4.dp, vertical = 8.dp)) {
                            for (row in tiles.chunked(fitColumns())) {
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
                                AddButton("Add a folder") { addingSource = true }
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
                                            // The phone's own folders take the skin's colours for what they hold, so they
                                            // sit with the kinds of file above; app folders get a colour of their own.
                                            own = when (source.label) {
                                                "Camera" -> colors.kindImage
                                                "Screenshots" -> colors.accent
                                                "Screen recordings" -> colors.kindVideo
                                                "Bluetooth" -> colors.kindDocument
                                                else -> ownColours.getOrElse(sources.indexOf(source)) { colors.folder }
                                            },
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
                // Cloud drives and network places: those saved, or a way to add the usual ones.
                clouds.forEachIndexed { i, cloud ->
                    val id = HomeArrange.cloudId(cloud.id)
                    parts[id] = {
                        item(key = id) {
                            CloudSpaceCard(cloud, cloudColour(i, clouds.size), Modifier.entrance(entrance, 4)) { onOpenFolder(app.strata.net.Net.ROOT + "/" + cloud.name) }
                        }
                    }
                }
                parts[HomeArrange.CLOUD] = {
                    if (CLOUDS_TO_ADD.any { (kind, _) -> clouds.none { it.kind == kind } }) {
                        item(key = "cloud") { AddCloudCard(clouds, onOpenNetwork = onOpenNetwork, modifier = Modifier.entrance(entrance, 4)) }
                    }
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
                                "Folders you bookmark show here. Open a folder, then More, then Bookmark.",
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
                            // The big card lists them, one to a line, with where each is.
                            if (LocalCardSize.current == CardSize.L) Column(Modifier.padding(top = 4.dp)) {
                                for (path in paths) {
                                    HomeLine(Icons.Filled.Bookmark, colors.accent, Paths.name(path).ifEmpty { "Device" }, Paths.parent(path).orEmpty()) { onOpenFolder(path) }
                                }
                            } else Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (path in paths) {
                                    AssistChip(
                                        onClick = { onOpenFolder(path) },
                                        label = { Text(Paths.name(path).ifEmpty { "Device" }, maxLines = 1) },
                                        leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        shape = pillShape,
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
                if (stopped != null && !arrangeMode) grid.item(key = "interrupted") {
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
                        modifier = Modifier,
                    )
                }
                if (arrangeMode) {
                    val ids = homeParts.map { it.id }
                    grid.item(key = "arrange:hint") {
                        app.strata.ui.ArrangeHint(showHide = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
                    }
                    val order = HomeArrange.sections.sorted(homeParts) { it.id }
                    homeDrag.places = order.map { it.id to full(HomeArrange.cardSize(it.id)) }
                    for (part in order) {
                        val hidden = hiddenOnHome(part.id)
                        val size = HomeArrange.cardSize(part.id)
                        val sink = ArrayList<@Composable () -> Unit>()
                        if (!hidden) {
                            into = sink
                            parts[part.id]?.invoke()
                            into = null
                        }
                        // At its true size, so what S, M and L do shows at once and small cards can be put side by side.
                        grid.item(key = "arrange:${part.id}", section = part.id, full = full(size), held = homeDrag.id == part.id) {
                            ArrangeFrame(
                                id = part.id,
                                label = part.label,
                                hidden = hidden,
                                empty = sink.isEmpty(),
                                drag = homeDrag,
                                grid = homeGrid,
                                onShow = { showOnHome(part.id, hidden) },
                                onMove = { by ->
                                    val before = HomeArrange.sections
                                    HomeArrange.setSections(context, before.moved(ids, part.id, by))
                                    if (HomeArrange.sections != before) pinchHaptics.tick()
                                    HomeArrange.sections != before
                                },
                                tools = { CardSizeChips(size, tight = !full(size)) { HomeArrange.setCardSize(context, part.id, it, ids); pinchHaptics.tick() } },
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    androidx.compose.runtime.CompositionLocalProvider(LocalCardSize provides size) { for (piece in sink) piece() }
                                }
                            }
                        }
                    }
                    grid.item(key = "arrange:more") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { arranging = true }) {
                                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Arrange the categories")
                            }
                        }
                    }
                } else if (homeView == HomeView.LINES) {
                // Lines: every section is a slim line or a few, so all of Home fits one screen. A section with
                // more than one thing to show opens in place when its line is tapped.
                for (part in shownParts) {
                    val sink = ArrayList<@Composable () -> Unit>()
                    into = sink
                    parts[part.id]?.invoke()
                    into = null
                    if (sink.isEmpty()) continue
                    grid.item(key = "line:${part.id}", section = part.id) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 4.dp)) {
                                when (part.id) {
                                    "storage" -> for (volume in state.volumes) {
                                        val used = if (volume.total > 0) "${volume.used * 100 / volume.total}% used" else "Tap to open"
                                        HomeLine(Icons.Rounded.Storage, colors.accent, volume.label, used) { openVolume(volume) }
                                    }
                                    "recent" -> HomeLine(Icons.Rounded.History, colors.accent2, "Recent files", "${recent.size} newest") { onOpenFiles(FilesView.RECENT) }
                                    "categories" -> for (tile in categoryTiles()) {
                                        HomeLine(null, tile.tint, tile.label, tile.note, tile = tile, onClick = tile.onClick)
                                    }
                                    else -> if (part.id.startsWith("${HomeArrange.CLOUD}:")) clouds.firstOrNull { HomeArrange.cloudId(it.id) == part.id }?.let { cloud ->
                                        val space = cloudSpace(cloud)
                                        val note = space?.getOrNull()?.free?.let { app.strata.settings.Sizes.short(context, it) + " free" } ?: cloud.kind.label
                                        HomeLine(netLook(cloud.kind).first, cloudColour(clouds.indexOf(cloud), clouds.size), cloud.name, note) { onOpenFolder(app.strata.net.Net.ROOT + "/" + cloud.name) }
                                    } else {
                                        val open = openLine == part.id
                                        val icon = when (part.id) {
                                            "sources" -> Icons.Filled.Apps
                                            "cloud" -> Icons.Rounded.Cloud
                                            else -> Icons.Filled.Bookmark
                                        }
                                        val note = when (part.id) {
                                            "sources" -> HomeSources.shown(found).size.let { if (it == 1) "1 folder" else "$it folders" }
                                            "bookmarks" -> pinned.size.toString()
                                            else -> ""
                                        }
                                        HomeLine(icon, colors.accent3, part.label, note, opens = !open) { openLine = if (open) null else part.id }
                                    }
                                }
                            }
                            if (part.id !in setOf("storage", "recent", "categories") && !part.id.startsWith("${HomeArrange.CLOUD}:")) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = openLine == part.id,
                                    enter = androidx.compose.animation.expandVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeIn(),
                                    exit = androidx.compose.animation.shrinkVertically(LocalMotion.current.spatial()) + androidx.compose.animation.fadeOut(),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { for (piece in sink) piece() }
                                }
                            }
                        }
                    }
                }
                } else {
                for (part in shownParts) {
                    section = part.id
                    parts[part.id]?.invoke()
                    section = null
                }
                // Where people look for it: at the end of Home. Holding any card does the same.
                grid.item("arrange") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { homeGrid.keepPlace(); arrangeMode = true }) {
                            Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Arrange Home")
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
 * The one-colour drawing an app gives Android for themed icons (Android 13 and later), as a white mask
 * filling the square, or null when the app has none.
 */
private fun appMonochromeFor(context: android.content.Context, packageName: String, px: Int): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching {
        val adaptive = context.packageManager.getApplicationIcon(packageName) as? android.graphics.drawable.AdaptiveIconDrawable
            ?: return@runCatching null
        val over = px / 4
        val mono = if (android.os.Build.VERSION.SDK_INT >= 33) adaptive.monochrome else null
        val layer = mono ?: adaptive.foreground ?: return@runCatching null
        val bitmap = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        layer.setBounds(-over, -over, px + over, px + over)
        if (mono != null) layer.setTint(android.graphics.Color.WHITE)
        else layer.colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN)
        layer.draw(android.graphics.Canvas(bitmap))
        // An app with no themed drawing: its foreground layer as a silhouette, but only when that layer is a
        // symbol on the background layer; one filling the icon would be a white blob.
        if (mono == null) {
            val cells = IntArray(px * px).also { bitmap.getPixels(it, 0, px, 0, 0, px, px) }
            val inset = px / 6
            var solid = 0
            var all = 0
            for (y in inset until px - inset) for (x in inset until px - inset) { all++; if ((cells[y * px + x] ushr 24) > 128) solid++ }
            if (solid * 100 > all * 55 || solid * 100 < all * 3) return@runCatching null
        }
        app.strata.skin.trimMask(bitmap.asImageBitmap())
    }.getOrNull()

/** The main colour of an app's icon: the average of its strongly coloured pixels. */
private fun mainColourOf(icon: androidx.compose.ui.graphics.ImageBitmap): Color? {
    val small = android.graphics.Bitmap.createScaledBitmap(icon.asAndroidBitmap(), 24, 24, true)
    var r = 0L; var g = 0L; var b = 0L; var n = 0
    val hsl = FloatArray(3)
    for (y in 0 until 24) for (x in 0 until 24) {
        val c = small.getPixel(x, y)
        if ((c ushr 24) < 200) continue
        androidx.core.graphics.ColorUtils.colorToHSL(c, hsl)
        if (hsl[1] < 0.35f || hsl[2] !in 0.2f..0.85f) continue
        r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
    }
    return if (n < 8) null else Color(red = (r / n).toInt(), green = (g / n).toInt(), blue = (b / n).toInt())
}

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
        // Yellows and greens look far brighter than other hues at the same lightness; they are deepened a
        // little so they don't glow beside the rest.
        val glow = if (hue in 50f..150f) 0.12f else 0f
        Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hue, sat, (light - glow).coerceAtLeast(0.25f))))
    }
}

/** One app's media folder on Home: the app's own icon, or a badge for the camera, screenshots and the like. */
@Composable
private fun SourceItem(source: AppSource, textColor: Color, modifier: Modifier = Modifier, own: Color, onRemove: () -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = app.strata.feel.LocalHaptics.current
    val context = LocalContext.current
    val icon = remember(source.packageName) { source.packageName?.let { appIconFor(context, it, 168) } }
    // An app's own many-coloured icon stands out among the skin's badges, so its one-colour drawing (the one
    // Android's themed icons use) is drawn the skin's way, the way every badge beside it is.
    val mono = remember(source.packageName) { source.packageName?.let { appMonochromeFor(context, it, 168) } }
    val look = app.strata.skin.rememberPackLook()
    // In a skin with its own pictures the app takes the pack's colour nearest its own (WhatsApp stays green).
    val appColour = remember(icon) { icon?.first?.let(::mainColourOf) }
    val press = rememberPressFeel(rest = Corner.TILE.size, held = Corner.TILE.size * 0.6f, squeezeTo = 0.93f)
    val size = homeBadge() - 2.dp
    Column(
        modifier
            .claimsHold(LocalHoldClaim.current)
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
        if (mono != null && look != null) {
            app.strata.skin.PackBadge(look, appColour ?: own, size, mask = mono)
        } else if (mono != null) {
            VividBadge(Tile(source.label, "", Icons.Rounded.Folder, own, {}), size, mask = mono)
        } else if (icon != null && look == null) {
            // An app with no one-colour drawing keeps its own icon, cut to the skin's badge shape like the badges beside it.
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
            // A skin with its own icons draws the phone's folders as its own folder pictures.
            val role = when (source.label) {
                "Camera" -> IconRole.FOLDER_CAMERA
                "Screenshots" -> IconRole.FOLDER_PICTURES
                "Screen recordings" -> IconRole.FOLDER_VIDEOS
                else -> null
            }
            if (role == null || !app.strata.skin.PackPicture(role, symbol, Modifier.size(size))) VividBadge(Tile(source.label, "", symbol, if (gradient) top else tint, {}, vivid = if (gradient) top to bottom else null, symbol = symbol), size)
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
    val press = rememberPressFeel(rest = Corner.TILE.size, held = Corner.TILE.size * 0.6f, squeezeTo = 0.93f)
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


/** Which of Home's pages is showing. Kept while the app runs, so coming back from a tool returns to Tools. */
private object HomePage {
    val shown = androidx.compose.runtime.mutableIntStateOf(0)
}

/** The card being dragged while Home is arranged, and how far the finger has taken it. */
private class HomeDrag {
    var id by mutableStateOf<String?>(null)

    /** Where the card's corner was on the page, and how far the page was scrolled, when the drag began. */
    var start = Offset.Zero
    var scrolled = 0

    /** How far down the card the finger took hold. */
    var grab = 0f
    var total by mutableStateOf(Offset.Zero)

    /** The place in the order the card is on its way to; nothing more moves until it is there. */
    var awaiting = -1

    /** Every card in its order and whether it takes both lanes. */
    var places = emptyList<Pair<String, Boolean>>()
}

/**
 * Starts [onHold] when a finger rests on the page for as long as a long press. A child that has a
 * long press of its own (an app's folder, with its menu) sets [claim] and keeps it.
 */
private fun Modifier.holdToArrange(enabled: Boolean, claim: BooleanArray, onHold: () -> Unit): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                claim[0] = false
                val lifted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val finger = event.changes.firstOrNull { it.id == down.id }
                        if (finger == null || !finger.pressed || event.changes.size > 1 ||
                            (finger.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            break
                        }
                    }
                    true
                }
                if (lifted == null && !claim[0]) {
                    onHold()
                    // The rest of this touch belongs to arranging: nothing under the finger opens when it lifts.
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
        }
    }

/** The shortest arc worth drawing in a ring, in degrees. */
private const val HAIR = 0.5f

/** Says that this spot has a long press of its own, so holding it doesn't start arranging Home. */
private fun Modifier.claimsHold(claim: BooleanArray?): Modifier =
    if (claim == null) {
        this
    } else {
        pointerInput(claim) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                claim[0] = true
            }
        }
    }

private val LocalHoldClaim = androidx.compose.runtime.compositionLocalOf<BooleanArray?> { null }

/**
 * One section of Home while it is being arranged: a strip with a handle, its name and an eye, and the
 * section's own card under it. Drag by the handle, or hold the card and drag; the eye hides the section
 * (it stays here, folded, so it can be brought back). TalkBack gets "Move up" and "Move down" instead.
 */
@Composable
private fun ArrangeFrame(
    id: String,
    label: String,
    hidden: Boolean,
    empty: Boolean,
    drag: HomeDrag,
    grid: HomeLanesState,
    onShow: () -> Unit,
    onMove: (Int) -> Boolean,
    /** Buttons for the card, between its strip and the card itself, where the layer that lifts the card doesn't cover them. */
    tools: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalSkin.current.colors
    val key = "arrange:$id"
    val dragging = drag.id == id
    val move by androidx.compose.runtime.rememberUpdatedState(onMove)
    var stripHeight by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var toolsHeight by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val slack = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    fun begin(grabbedAt: Float) {
        val me = grid.places[key] ?: return
        drag.start = Offset(me.left.toFloat(), me.top.toFloat())
        drag.scrolled = grid.scroll.value
        drag.grab = grabbedAt
        drag.total = Offset.Zero
        drag.awaiting = -1
        drag.id = id
    }
    // Where on the page the card is held: the page may have scrolled under the finger since.
    fun held() = drag.start + drag.total + Offset(0f, (grid.scroll.value - drag.scrolled).toFloat())
    fun along(by: Offset) {
        if (drag.id != id) return
        drag.total += by
        val now = drag.places.indexOfFirst { it.first == id }
        if (now < 0) return
        if (drag.awaiting >= 0) {
            if (now != drag.awaiting) return
            drag.awaiting = -1
        }
        val seen = drag.places.map { (each, both) -> HomeSlot(each, (grid.places["arrange:$each"] ?: return).height, both) }
        // The hint above the first card has a height of its own.
        val top = seen.minOf { grid.places.getValue("arrange:${it.id}").top }
        val at = held()
        val place = HomePlaces.best(seen, id, if (seen[now].full) 0f else at.x, at.y - top, grid.lane, grid.gap, grid.gap, slack)
        if (place != now && move(place - now)) drag.awaiting = place
    }
    fun end() {
        if (drag.id != id) return
        val me = grid.places[key]
        val from = held()
        drag.id = null
        val aside = drag.places.any { it.first == id && !it.second }
        if (me != null) grid.release(key, androidx.compose.ui.unit.IntOffset(if (aside) from.x.toInt() - me.left else 0, from.y.toInt() - me.top))
    }
    // Near the top or bottom edge the page scrolls under the finger, so a card can go anywhere.
    if (dragging) {
        LaunchedEffect(Unit) {
            while (true) {
                androidx.compose.runtime.withFrameNanos { }
                val finger = drag.start.y + grid.above - drag.scrolled + drag.grab + drag.total.y
                val height = grid.viewport
                val edge = height * 0.12f
                val push = when {
                    finger < edge -> -(edge - finger).coerceAtMost(edge) * 0.25f
                    finger > height - edge -> (finger - (height - edge)).coerceAtMost(edge) * 0.25f
                    else -> 0f
                }
                if (push != 0f) {
                    grid.scrollBy(push)
                    along(Offset.Zero)
                }
            }
        }
    }
    val lift by animateFloatAsState(if (dragging) 1f else 0f, label = "arrange lift")
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (drag.id == id) {
                    val now = grid.places[key]
                    if (now != null) {
                        val at = held()
                        translationY = at.y - now.top
                        // Only a half card has another place beside it.
                        if (drag.places.any { it.first == id && !it.second }) translationX = at.x - now.left
                    }
                }
                scaleX = 1f + 0.02f * lift
                scaleY = 1f + 0.02f * lift
                alpha = 1f - 0.06f * lift
            }
            .semantics {
                customActions = listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction("Move up") { move(-1) },
                    androidx.compose.ui.semantics.CustomAccessibilityAction("Move down") { move(1) },
                )
            },
    ) {
        Row(
            Modifier.fillMaxWidth().onSizeChanged { stripHeight = it.height },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .pointerInput(id) {
                        detectDragGestures(
                            onDragStart = { at -> begin(at.y) },
                            onDragEnd = { end() },
                            onDragCancel = { end() },
                        ) { change, amount ->
                            change.consume()
                            along(amount)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.DragIndicator, contentDescription = "Drag to move $label", tint = if (dragging) colors.accent else colors.textSecondary)
            }
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (hidden) colors.textSecondary else colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onShow) {
                Icon(
                    if (hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (hidden) "Show $label on Home" else "Hide $label from Home",
                    tint = if (hidden) colors.textSecondary else colors.accent,
                )
            }
        }
        if (hidden || empty) {
            Text(
                if (hidden) "Hidden from Home" else "Nothing to show here yet",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.fillMaxWidth().skinCard().padding(16.dp),
            )
        } else {
            Box(Modifier.fillMaxWidth().onSizeChanged { toolsHeight = it.height }.padding(bottom = 12.dp)) { tools() }
            Box(
                if (dragging) Modifier.border(1.5.dp, colors.accent, RoundedCornerShape(LocalSkin.current.skin.shape.card.dp)) else Modifier,
            ) {
                content()
                // Over the card: nothing on it opens while arranging; holding it picks the whole card up.
                Box(
                    Modifier.matchParentSize().pointerInput(id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at -> begin(stripHeight + toolsHeight + at.y) },
                            onDragEnd = { end() },
                            onDragCancel = { end() },
                        ) { change, amount ->
                            change.consume()
                            along(amount)
                        }
                    }.pointerInput(Unit) { detectTapGestures { } },
                )
            }
        }
    }
}

/** Home's two pages, at the bottom where a thumb reaches. */
@Composable
private fun HomeTabs(tab: Int, onPick: (Int) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().background(app.strata.skin.skinBarColor()).navigationBarsPadding().height(64.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((index, page) in listOf("Home" to Icons.Rounded.Home, "Tools" to Icons.Rounded.Handyman).withIndex()) {
            val on = tab == index
            val tint = if (on) colors.barMark else colors.barQuiet
            Column(
                Modifier.weight(1f).fillMaxHeight().selectable(selected = on, role = androidx.compose.ui.semantics.Role.Tab, onClick = { onPick(index) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.clip(pillShape).background(if (on) tint.copy(alpha = 0.18f) else Color.Transparent).padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Icon(page.second, contentDescription = null, tint = tint)
                }
                Text(page.first, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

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
    // Only the pack's own picture for the tile: a pack without one would hand back its plain file or folder,
    // a grey sheet among the kinds; the tile is then drawn in the pack's look instead (see PackPicture).
    return tile.role?.let { rememberPackIcon(set, it, exact = true) }
}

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
private fun VividBadge(tile: Tile, size: Dp, mask: androidx.compose.ui.graphics.ImageBitmap? = null) {
    // A skin with its own pictures draws its badges the way its pictures are drawn.
    val look = app.strata.skin.rememberPackLook()
    if (look != null) {
        app.strata.skin.PackBadge(look, tile.vivid?.first ?: tile.tint, size, symbol = if (mask == null) tile.symbol ?: tile.icon else null, mask = mask)
        return
    }
    val active = LocalSkin.current
    val layout = active.skin.layout
    val dark = active.colors.isDark
    // A colourless black or white (some skins give the bin and the vault black) would be the one heavy
    // tile among coloured ones: it takes a calm slate instead.
    val calm = tile.tint.let { c ->
        val hsl = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(), it) }
        if (hsl[1] < 0.12f && (hsl[2] < 0.12f || hsl[2] > 0.9f)) Color(0xFF66748A) else c
    }
    val tile = if (calm == tile.tint) tile else Tile(tile.label, tile.note, tile.icon, calm, tile.onClick, tile.role, tile.vivid, tile.symbol)
    val (top, bottom) = tile.vivid ?: (lerp(tile.tint, Color.White, 0.18f) to lerp(tile.tint, Color.Black, 0.12f))
    val shape = layout.iconShape.let { if (it == app.strata.skin.IconShape.SKIN) app.strata.skin.IconShape.SQUIRCLE else it }
        .let { with(it) { toShape(size * 0.3f) } }
    val symbol = tile.symbol ?: tile.icon
    // The tile's colour as the skin gives it (a file kind's colour for the categories), made to read on the page.
    // Deep enough to read clearly on the page, not a pale pastel (Midnight's rings).
    val ink = if (dark) lerp(tile.tint, Color.White, 0.35f) else lerp(tile.tint, Color.Black, 0.25f)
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
            Sym(symbol, mask, Color.White, size * 0.56f)
        }
        app.strata.skin.IconStyle.FILLED -> Box(
            Modifier.size(size).clip(shape).background(tile.tint),
            contentAlignment = Alignment.Center,
        ) {
            Sym(symbol, mask, if (tile.tint.luminance() > 0.6f) Color.Black else Color.White, size * 0.5f)
        }
        app.strata.skin.IconStyle.OUTLINED -> Box(
            Modifier.size(size).clip(shape).border(1.75.dp, ink.copy(alpha = 0.9f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Sym(symbol, mask, ink, size * 0.46f)
        }
        app.strata.skin.IconStyle.PLAIN -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Sym(symbol, mask, ink, size * 0.72f)
        }
        else -> Box(
            // Tonal: Refile's look. How strong the wash is follows the skin's badge strength.
            Modifier.size(size).clip(shape)
                .background(tile.tint.copy(alpha = ((if (dark) 0.24f else 0.15f) * layout.badgeStrength).coerceIn(0.06f, 0.5f))),
            contentAlignment = Alignment.Center,
        ) {
            Sym(symbol, mask, ink, size * 0.46f)
        }
    }
}

/** A badge's symbol, or an app's one-colour drawing (trimmed, so drawn a little smaller to match). */
@Composable
private fun Sym(symbol: ImageVector, mask: androidx.compose.ui.graphics.ImageBitmap?, tint: Color, size: Dp) {
    if (mask != null) Image(mask, contentDescription = null, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint), modifier = Modifier.size(size * 0.95f))
    else Icon(symbol, contentDescription = null, tint = tint, modifier = Modifier.size(size))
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
    val press = rememberPressFeel(rest = Corner.PANEL.size, held = Corner.PANEL.size * 0.6f, squeezeTo = 0.93f)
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
        } else if (tile.role == null || !app.strata.skin.PackPicture(tile.role, tile.symbol ?: tile.icon, Modifier.size(homeBadge()))) {
            // A pack without this picture (MiXplorer themes have no Downloads) has it built from the pack's own
            // folder; with no pack at all, a badge in the skin's badge style.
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
    val cardSize = LocalCardSize.current
    if (cardSize == CardSize.S) {
        // Small: a ring that fills, with the share used inside it.
        Column(
            modifier
                .fillMaxWidth()
                .squeeze(press)
                .skinCard(press.corner)
                .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(volume.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(vertical = 10.dp).size(84.dp), contentAlignment = Alignment.Center) {
                val track = colors.line.copy(alpha = 0.5f)
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(10.dp.toPx())
                    val inset = stroke.width / 2
                    val box = Size(size.width - stroke.width, size.height - stroke.width)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), box, style = stroke)
                    var from = -90f
                    for ((fraction, color) in segments) {
                        val sweep = 360f * fraction * grow
                        // An arc this short is drawn as a stray line across the ring.
                        if (sweep >= HAIR) drawArc(color, from, sweep, false, Offset(inset, inset), box, style = stroke)
                        from += sweep
                    }
                }
                Text(
                    if (volume.total > 0) "${(volume.used * 100 * grow / volume.total).toInt()}%" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                if (volume.needsPicker) "Tap to open" else "${app.strata.settings.Sizes.short(context, volume.free)} free",
                style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1,
            )
        }
        return
    }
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
        // Big: what takes the space, kind by kind, under the bar.
        if (cardSize == CardSize.L && scan != null && volume.used > 0) {
            Spacer(Modifier.height(6.dp))
            val kinds = Category.entries.map { it to scan.total(it).bytes }.filter { it.second > 0 }.sortedByDescending { it.second }
            val most = kinds.firstOrNull()?.second ?: 1L
            for ((category, bytes) in kinds) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (category == Category.APPS) "APK files" else category.label,
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.width(92.dp),
                    )
                    val tint = category.kind().color(colors)
                    Canvas(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50))) {
                        drawRect(track)
                        drawRect(tint, size = Size(size.width * (bytes.toFloat() / most) * grow, size.height))
                    }
                    Text(
                        app.strata.settings.Sizes.short(context, bytes),
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(68.dp),
                    )
                }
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
    val details = remember(entry.path, entry.size, entry.lastModified) { entry.details(context) }
    Row(
        modifier
            .fillMaxWidth()
            .squeeze(press)
            .then(if (join != null) Modifier.joinedRow(join) else Modifier.skinCard(press.corner))
            .selectedLook(selected, join ?: RoundedCornerShape(press.corner))
            .pressable(press.interaction, onClick, onLongClick)
            .saysPicked(selected)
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
            // On a line of its own, so large text above can't push it out. A long one keeps its end, which tells most.
            if (showFolder) Text(
                Paths.parent(entry.path) ?: "/",
                style = MaterialTheme.typography.bodySmall,
                color = detailColor,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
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
private fun fitColumns(): Int = when (LocalCardSize.current) {
    // A small card is half as wide, a big one has bigger badges.
    CardSize.S -> 2
    CardSize.L -> 3
    CardSize.M -> if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) minOf(HomeArrange.columns, 3) else HomeArrange.columns
}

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

/**
 * The service's own colour for the clouds people know by it (Drive, Dropbox, OneDrive, MEGA), the same in light and
 * dark but for its brightness; null for every other kind, which takes one of the skin's colours.
 */
private fun brandColour(kind: app.strata.net.NetKind, dark: Boolean): Color? = when (kind) {
    app.strata.net.NetKind.GDRIVE, app.strata.net.NetKind.DROPBOX, app.strata.net.NetKind.ONEDRIVE, app.strata.net.NetKind.MEGA ->
        netLook(kind).let { if (dark) it.second else it.third }
    else -> null
}

/** The look of each kind of connection on Home: a symbol and its two badge colours. */
private fun netLook(kind: app.strata.net.NetKind): Triple<ImageVector, Color, Color> = when (kind) {
    app.strata.net.NetKind.GDRIVE -> Triple(Icons.Rounded.AddToDrive, Color(0xFF4FB6FF), Color(0xFF1A73E8))
    app.strata.net.NetKind.DROPBOX -> Triple(DropboxMark, Color(0xFF5C9DFF), Color(0xFF0061FE))
    app.strata.net.NetKind.ONEDRIVE -> Triple(Icons.Rounded.Cloud, Color(0xFF52B4F5), Color(0xFF0A6CCB))
    app.strata.net.NetKind.DOCUMENTS -> Triple(Icons.Rounded.Cloud, Color(0xFF8C9BFF), Color(0xFF4B5BE0))
    app.strata.net.NetKind.S3 -> Triple(Icons.Rounded.Storage, Color(0xFFFFB04D), Color(0xFFE8730C))
    app.strata.net.NetKind.MEGA -> Triple(Icons.Rounded.Lock, Color(0xFFFF6B6B), Color(0xFFD9272E))
    app.strata.net.NetKind.LOCKED -> Triple(Icons.Rounded.Lock, Color(0xFF8FA3B8), Color(0xFF55697F))
    app.strata.net.NetKind.DLNA -> Triple(Icons.Rounded.Tv, Color(0xFFC08CFF), Color(0xFF7A3FE0))
    else -> Triple(Icons.Rounded.Dns, Color(0xFF9AA8B6), Color(0xFF5F6E7E))
}

/** The clouds Home offers to sign in to. */
private val CLOUDS_TO_ADD = listOf(
    app.strata.net.NetKind.GDRIVE to "Google Drive",
    app.strata.net.NetKind.DROPBOX to "Dropbox",
    app.strata.net.NetKind.ONEDRIVE to "OneDrive",
    app.strata.net.NetKind.MEGA to "MEGA",
)

/** A colour of the skin's for the [i]th connection, unlike the tiles above; the first few go to the app folders. */
@Composable
private fun cloudColour(i: Int, saved: Int): Color {
    val colors = LocalSkin.current.colors
    return remember(colors, saved) { ownColours(colors, 4 + saved + 4).drop(4) }.getOrElse(i) { colors.accent }
}

/** The usual clouds not signed in to yet, as badges that lead to signing in. */
@Composable
private fun AddCloudCard(saved: List<app.strata.net.NetConfig>, onOpenNetwork: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val gradient = LocalSkin.current.skin.layout.iconStyle == app.strata.skin.IconStyle.GRADIENT
    val unsaved = CLOUDS_TO_ADD.filter { (kind, _) -> saved.none { it.kind == kind } }.mapIndexed { i, (kind, name) ->
        val (symbol, light, deep) = netLook(kind)
        val tint = brandColour(kind, colors.background.luminance() < 0.5f) ?: cloudColour(saved.size + i, saved.size)
        Tile(label = name, note = "Sign in", icon = symbol, tint = if (gradient) deep else tint, vivid = if (gradient) light to deep else null, symbol = symbol, onClick = {
            // "Sign in" means sign in: the Network screen opens with the service's own page on its way.
            app.strata.net.Net.pendingSignIn.value = kind
            onOpenNetwork()
        })
    }
    Column(modifier.fillMaxWidth().skinCard().padding(top = 12.dp, bottom = 10.dp)) {
        val cloudFolded = HomeFolds.folded(context, "cloud")
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FoldTitle(if (saved.isNotEmpty()) "Add more" else if (LocalCardSize.current == CardSize.S) "Clouds" else "Cloud and network", cloudFolded, Modifier.weight(1f)) {
                HomeFolds.toggle(context, "cloud")
            }
            // A PC or NAS is added from there too.
            AddButton("Add a cloud or server", onOpenNetwork)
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

/** "Add" at the end of a card's title. A small card has room for the plus only. */
@Composable
private fun AddButton(what: String, onClick: () -> Unit) {
    if (LocalCardSize.current == CardSize.S) IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(Icons.Rounded.Add, contentDescription = what, tint = LocalSkin.current.colors.accent, modifier = Modifier.size(20.dp))
    } else TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 10.dp)) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Add")
    }
}

/** How full each connection is, kept while the app runs, so a card that is pinched or scrolled back shows it at once. */
private object CloudSpaces {
    const val FRESH_MS = 5 * 60_000L
    class Answer(val space: Result<app.strata.vfs.StorageSpace?>, val at: Long)

    val known = androidx.compose.runtime.mutableStateMapOf<String, Answer>()
}

/** How full [config] is: null while asking for the first time. A failed or unsupported answer never shows as an error. */
@Composable
private fun cloudSpace(config: app.strata.net.NetConfig): Result<app.strata.vfs.StorageSpace?>? {
    LaunchedEffect(config) {
        val before = CloudSpaces.known[config.id]
        if (before != null && before.space.isSuccess && android.os.SystemClock.elapsedRealtime() - before.at < CloudSpaces.FRESH_MS) return@LaunchedEffect
        val now = withContext(Dispatchers.IO) {
            runCatching { kotlinx.coroutines.withTimeout(15_000) { Operations.fs.space(app.strata.net.Net.ROOT + "/" + config.name) } }
        }
        // The last good answer stays when a later one fails.
        if (now.isSuccess || before == null || before.space.isFailure) CloudSpaces.known[config.id] = CloudSpaces.Answer(now, android.os.SystemClock.elapsedRealtime())
    }
    return CloudSpaces.known[config.id]?.space
}

/**
 * One saved cloud or network place, drawn like the phone's storage at each size: a ring when small, a bar at full
 * width, the figures under it when large. A place that doesn't say how full it is is a name and its kind.
 */
@Composable
private fun CloudSpaceCard(config: app.strata.net.NetConfig, own: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val motion = LocalMotion.current
    val gradient = active.skin.layout.iconStyle == app.strata.skin.IconStyle.GRADIENT
    val corner = active.skin.shape.card.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.7f, squeezeTo = 0.98f)
    val look = netLook(config.kind)
    // A gradient skin keeps the service's bright pair; any other draws the badge and bar in the skin's colour.
    val brand = brandColour(config.kind, colors.background.luminance() < 0.5f) ?: own
    val light = if (gradient) look.second else brand
    val deep = if (gradient) look.third else brand
    val badge = Tile(config.name, "", look.first, deep, {}, vivid = if (gradient) light to deep else null, symbol = look.first)
    val space = cloudSpace(config)
    val known = space?.getOrNull()
    val total = known?.total?.takeIf { it > 0 }
    val fraction = if (known != null && total != null) (known.used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val grow by animateFloatAsState(if (known != null) 1f else 0f, motion.effect<Float>(900), label = "cloud space")
    val track = colors.line.copy(alpha = 0.5f)
    val size = LocalCardSize.current
    fun short(bytes: Long) = app.strata.settings.Sizes.short(context, bytes)
    val free = when {
        space == null -> "Checking…"
        total != null -> "${short((total - known.used).coerceAtLeast(0))} free"
        known != null -> "${short(known.used)} used"
        else -> config.kind.label
    }
    val card = modifier
        .fillMaxWidth()
        .squeeze(press)
        .skinCard(press.corner)
        .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick)
    if (size == CardSize.S) {
        // As tall as the storage ring beside it.
        Column(card.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(config.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(vertical = 10.dp).size(84.dp), contentAlignment = Alignment.Center) {
                if (total != null) Canvas(Modifier.fillMaxSize()) {
                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(10.dp.toPx())
                    val inset = stroke.width / 2
                    val box = Size(this.size.width - stroke.width, this.size.height - stroke.width)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), box, style = stroke)
                    if (360f * fraction * grow >= HAIR) drawArc(deep, -90f, 360f * fraction * grow, false, Offset(inset, inset), box, style = stroke)
                }
                VividBadge(badge, if (total != null) 34.dp else 56.dp)
            }
            Text(free, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    if (known == null) {
        Row(card.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            VividBadge(badge, 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(config.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(free, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    Column(card.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VividBadge(badge, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(config.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (total != null) free else "No limit", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(short((known.used * grow).toLong()), style = MaterialTheme.typography.headlineMedium, color = colors.text, maxLines = 1)
            Text(
                if (total != null) "  used of ${short(total)}" else "  used",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (total != null) {
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50))) {
                drawRect(track)
                drawRect(Brush.horizontalGradient(listOf(light, deep)), size = Size(this.size.width * fraction * grow, this.size.height))
            }
        }
        if (size == CardSize.L) {
            Spacer(Modifier.height(6.dp))
            for ((name, value) in listOfNotNull(
                "Service" to config.kind.label,
                if (total != null) "Used" to "${(fraction * 100).toInt()}%" else null,
                if (config.readOnly) "Changes" to "Read only" else null,
            )) Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(name, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            .clip(Corner.ROW.shape)
            .clickable(onClickLabel = if (folded) "Show $title" else "Hide $title", onClick = onToggle)
            .semantics { heading(); stateDescription = if (folded) "Folded" else "Open" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The title gives way, not the chevron, when large text leaves too little room.
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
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

/** How big the card being drawn is; set for each section of Home. */
private val LocalCardSize = androidx.compose.runtime.compositionLocalOf { CardSize.M }

/** One slim line of Home: a picture, a name and a short note at the end. [opens]: an arrow that turns when it is open. */
@Composable
private fun HomeLine(
    icon: ImageVector?,
    tint: Color,
    label: String,
    note: String,
    tile: Tile? = null,
    opens: Boolean? = null,
    onClick: () -> Unit,
) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tile != null) TileIcon(tile, 28.dp)
        else if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (opens != null) {
            val turn by animateFloatAsState(if (opens) -90f else 0f, LocalMotion.current.effect<Float>(200), label = "line")
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.padding(start = 4.dp).size(20.dp).graphicsLayer { rotationZ = turn })
        }
    }
}

/** Recent files as a small or a big card: pictures in rows of two or three instead of a strip to swipe. */
@Composable
private fun RecentCard(recent: List<FileEntry>, size: CardSize, modifier: Modifier, onOpen: (FileEntry) -> Unit, onAll: () -> Unit) {
    val colors = LocalSkin.current.colors
    val small = size == CardSize.S
    val across = if (small) 2 else 3
    Column(modifier.fillMaxWidth().skinCard().padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().clip(Corner.ROW.shape).clickable(onClick = onAll).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (small) "Recent" else "Recent files", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (small) "All" else "Show all", style = MaterialTheme.typography.labelLarge, color = colors.accent)
        }
        for (row in recent.take(across * 2).chunked(across)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (file in row) {
                    Column(
                        Modifier.weight(1f).clip(Corner.ROW.shape).clickable { onOpen(file) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        app.strata.browser.KindIcon(file, selected = false, base = if (small) 48.dp else 72.dp)
                        if (!small) {
                            Spacer(Modifier.height(6.dp))
                            app.strata.browser.FileNameText(
                                file.name, style = MaterialTheme.typography.labelMedium, color = colors.text, maxLines = 1,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** S, M and L for one card, while Home is being arranged. [tight]: on a half card, where only the letters fit. */
@Composable
private fun CardSizeChips(now: CardSize, tight: Boolean, onPick: (CardSize) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (tight) 6.dp else 8.dp)) {
        if (!tight) Text("Size", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        for (size in CardSize.entries) {
            val picked = size == now
            val word = when (size) { CardSize.S -> "half"; CardSize.M -> "full"; CardSize.L -> "more" }
            Box(
                (if (tight) Modifier.weight(1f) else Modifier)
                    .clip(RoundedCornerShape(50))
                    .background(if (picked) colors.accent else colors.line.copy(alpha = 0.4f))
                    .selectable(picked, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(size) }
                    .semantics { contentDescription = "Size ${size.name}, $word" }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (tight) size.name else "${size.name}  $word", style = MaterialTheme.typography.labelLarge, color = if (picked) colors.onAccent else colors.text)
            }
        }
    }
}

/** The badge size on Home's cards, gliding to its new value when a pinch changes how many sit in a row. */
@Composable
private fun homeBadge(): androidx.compose.ui.unit.Dp =
    androidx.compose.animation.core.animateDpAsState(
        when (LocalCardSize.current) {
            CardSize.S -> 46.dp
            CardSize.L -> 66.dp
            CardSize.M -> HomeArrange.badge
        },
        LocalMotion.current.spatial(), label = "home badge",
    ).value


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

private fun binNote(): String = app.strata.settings.AppSettings.binDays.let { if (it > 0) "Kept $it days" else "Kept until emptied" }
