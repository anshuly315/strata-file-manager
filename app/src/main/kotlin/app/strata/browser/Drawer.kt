package app.strata.browser

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import app.strata.feel.turns
import androidx.compose.material.icons.filled.SavedSearch
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Usb
import app.strata.motion.LocalMotion
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.skin.Corner
import app.strata.skin.pillShape
import app.strata.skin.sharpCorners
import app.strata.skin.toShape
import androidx.compose.material.icons.filled.Layers
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import android.text.format.Formatter
import android.os.StatFs
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import app.strata.feel.LocalHaptics
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import app.strata.feel.FeelSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import java.io.File

@Composable
fun BrowserDrawer(
    state: BrowserState,
    onOpen: (String) -> Unit,
    onToggleBookmark: (String) -> Unit,
    onOpenHome: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTransfers: () -> Unit = {},
    onOpenSkins: () -> Unit,
    onOpenElevated: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenFeel: () -> Unit,
    onOpenApps: () -> Unit = {},
    onShowFavourites: () -> Unit = {},
    onOpenWorkspace: (String) -> Unit = {},
    onDeleteWorkspace: (String) -> Unit = {},
    onSaveWorkspace: () -> Unit = {},
    onOpenSmart: (String) -> Unit = {},
    onDeleteSmart: (String) -> Unit = {},
    /** A bookmark held and dragged to another place in the list. */
    onMoveBookmark: (from: Int, to: Int) -> Unit = { _, _ -> },
    onShowTag: (colour: Int) -> Unit = {},
    onAnalyze: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    elevatedOn: Boolean,
    onUseTrash: (Boolean) -> Unit,
    onPanes: (app.strata.ui.PaneChoice) -> Unit = {},
) {
    val colors = LocalSkin.current.colors
    val current = Paths.normalize(state.active.path)
    val places = remember(state.root) {
        listOf(
            Triple("Downloads", "Download", Icons.Filled.Download),
            Triple("Camera", "DCIM", Icons.Filled.PhotoCamera),
            Triple("Pictures", "Pictures", Icons.Filled.Image),
            Triple("Documents", "Documents", Icons.Filled.Description),
            Triple("Music", "Music", Icons.Filled.MusicNote),
            Triple("Movies", "Movies", Icons.Filled.Movie),
        ).map { Triple(it.first, Paths.join(state.root, it.second), it.third) }.filter { File(it.second).isDirectory }
    }
    // A little narrower than Material's 360dp, so more of the folder stays in view beside it.
    ModalDrawerSheet(modifier = Modifier.width(316.dp), drawerContainerColor = colors.card, drawerContentColor = colors.text, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)) {
        val drawerContext = LocalContext.current
        Column(Modifier.fillMaxHeight()) {
        // Strata's banner stays at the top while the sections scroll under it, as Refile's does.
        // On a short screen (a phone on its side) the banner scrolls away with the rest, to leave room for the list.
        val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        if (!short) DrawerBanner(state.root) { onOpen(state.root) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if (short) DrawerBanner(state.root) { onOpen(state.root) }
        Column(Modifier.padding(horizontal = 12.dp)) {
            // The sections in the order chosen under Settings › Customise, without those hidden there.
            // Settings always stays at the bottom, as in Refile.
            val blocks = mutableListOf<Pair<String, @Composable (Boolean) -> Unit>>()
            blocks += "Places" to { first -> Section("Places", first) {
            Item("Home", Icons.Filled.Home, false, role = IconRole.HOME, chip = Chip.HOME, onClick = onOpenHome)
            Item("Internal storage", Icons.Filled.PhoneAndroid, current == Paths.normalize(state.root), role = IconRole.INTERNAL, chip = Chip.STORAGE) { onOpen(state.root) }
            // SD cards and USB drives the phone has mounted and Strata can read, as Home lists them.
            for (drive in rememberDrives()) {
                Item(
                    drive.label,
                    if (drive.usb) Icons.Filled.Usb else Icons.Filled.SdCard,
                    current == drive.path || current.startsWith(drive.path + "/"),
                    chip = Chip.DRIVE,
                ) { onOpen(drive.path) }
            }
            // The usual folders as a grid of tiles, as Samsung's My Files and Refile show them: six rows in two.
            PlaceTiles(places.map { (label, path, icon) ->
                val (role, chip) = when (label) {
                    "Downloads" -> IconRole.FOLDER_DOWNLOAD to Chip.DOWNLOADS
                    "Camera" -> IconRole.FOLDER_CAMERA to Chip.CAMERA
                    "Pictures" -> IconRole.FOLDER_PICTURES to Chip.PICTURES
                    "Documents" -> IconRole.FOLDER_DOCUMENTS to Chip.DOCUMENTS
                    "Music" -> IconRole.FOLDER_MUSIC to Chip.MUSIC
                    else -> IconRole.FOLDER_VIDEOS to Chip.MOVIES
                }
                Place(label, icon, role, chip, current == path) { onOpen(path) }
            })
            // Simple mode keeps the phone's system folders and root tools out of sight (see AppSettings).
            if (app.strata.settings.AppSettings.power) {
                Item("Device (/)", Icons.Filled.Storage, current == "/", role = IconRole.ROOT, chip = Chip.DEVICE) { onOpen("/") }
            }
            if (app.strata.settings.Features.on(app.strata.settings.Feature.NETWORK)) Item("Network", Icons.Filled.Router, current == "/net" || current.startsWith("/net/"), role = IconRole.SERVER, chip = Chip.NETWORK, onClick = onOpenNetwork)
            // Saved clouds and servers, each with how full it is where the service says, as Refile lists them.
            for (config in app.strata.net.Net.store.connections + app.strata.net.Unlocked.open) {
                val folder = app.strata.net.Net.folderOf(config)
                val space = if (config.kind == app.strata.net.NetKind.LOCKED) null else DrawerSpace.of(folder)
                Item(
                    config.name, if (config.kind == app.strata.net.NetKind.LOCKED) Icons.Filled.Lock else Icons.Filled.Cloud, current == folder || current.startsWith("$folder/"), chip = Chip.NETWORK,
                    note = space?.let { sp ->
                        val used = app.strata.settings.Sizes.short(drawerContext, sp.used)
                        sp.total?.let { "$used of ${app.strata.settings.Sizes.short(drawerContext, it)} used" } ?: "$used used"
                    } ?: config.kind.label,
                ) { onOpen(folder) }
            }
            } }
            blocks += "Folder tree" to { first -> Section("Folder tree", first) {
                FolderTree(state.root, current, state.options.showHidden, onOpen)
            } }
            blocks += "Collections" to { first -> Section("Collections", first) {
            Item(if (state.favourites.isEmpty()) "Favourites" else "Favourites (${state.favourites.size})", Icons.Filled.Star, false, chip = Chip.FAVOURITES, onClick = onShowFavourites)
            Item("Recycle bin", Icons.Filled.Delete, false, role = IconRole.TRASH, chip = Chip.TRASH, onClick = onOpenTrash)
            Item("Transfers", Icons.Filled.SwapVert, false, chip = Chip.TRANSFERS, onClick = onOpenTransfers)
            if (app.strata.settings.Features.on(app.strata.settings.Feature.VAULT)) Item("Vault", Icons.Filled.Lock, false, role = IconRole.LOCK, chip = Chip.VAULT, onClick = onOpenVault)
            } }
            blocks += "Tools" to { first -> Section("Tools", first) {
            if (app.strata.settings.Features.on(app.strata.settings.Feature.APPS)) Item("Installed apps", Icons.Filled.Apps, false, chip = Chip.APPS, onClick = onOpenApps)
            if (app.strata.settings.Features.on(app.strata.settings.Feature.ANALYSER)) Item("Storage use", Icons.Filled.DonutLarge, false, chip = Chip.ANALYSER, onClick = onAnalyze)
            var aiNames by remember { mutableStateOf(false) }
            if (app.strata.settings.Features.on(app.strata.settings.Feature.AI_NAMES)) Item("AI names", Icons.Filled.AutoAwesome, false, chip = Chip.AI, onClick = { aiNames = true })
            if (aiNames) app.strata.ai.AiNamingDialog(onDismiss = { aiNames = false })
            if (app.strata.settings.AppSettings.power || elevatedOn) {
                if (app.strata.settings.Features.on(app.strata.settings.Feature.ELEVATED) || elevatedOn) Item(if (elevatedOn) "Elevated (on)" else "Elevated", Icons.Filled.Security, false, role = IconRole.LOCK, chip = Chip.ELEVATED, onClick = onOpenElevated)
                if (app.strata.settings.Features.on(app.strata.settings.Feature.TERMINAL)) Item("Terminal", Icons.Filled.Terminal, false, onClick = { app.strata.shell.ShellNav.terminal(current) })
                if (app.strata.settings.Features.on(app.strata.settings.Feature.TERMINAL)) Item("Logcat", Icons.Filled.BugReport, false, onClick = { app.strata.shell.ShellNav.logcat() })
            }
            } }

            if (state.bookmarks.isNotEmpty()) {
                blocks += "Bookmarks" to { first -> Section("Bookmarks", first) {
                // Loose bookmarks first, then each named group under its name, in the order groups were first used.
                val byGroup = state.bookmarks.groupBy { state.bookmarkGroups[it] }
                val order = listOf<String?>(null) + state.bookmarks.mapNotNull { state.bookmarkGroups[it] }.distinct()
                for (group in order) {
                    val paths = byGroup[group] ?: continue
                    if (group != null) {
                        Text(
                            group,
                            style = MaterialTheme.typography.labelMedium,
                            color = LocalSkin.current.colors.textSecondary,
                            modifier = Modifier.padding(start = 28.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    ReorderableBookmarks(paths, { from, to ->
                        onMoveBookmark(state.bookmarks.indexOf(paths[from]), state.bookmarks.indexOf(paths[to]))
                    }) { path ->
                        Item(Paths.name(path).ifEmpty { "/" }, Icons.Filled.Bookmark, current == path, role = IconRole.FOLDER_FAVORITES, chip = Chip.FAVOURITES, onRemove = { onToggleBookmark(path) }) {
                            onOpen(path)
                        }
                    }
                }
                } }
            }
            // Only the tag colours in use, with how many items carry each.
            val tagCounts = TAG_COLOURS.indices.associateWith { i -> state.tags.values.count { it and (1 shl i) != 0 } }.filterValues { it > 0 }
            if (tagCounts.isNotEmpty()) {
                blocks += "Tags" to { first -> Section("Tags", first) {
                for ((i, n) in tagCounts) {
                    Item("${TagNames.of(i)} ($n)", Icons.AutoMirrored.Filled.Label, false, tint = TAG_COLOURS[i].second) { onShowTag(i) }
                }
                } }
            }
            // Searches kept under a name; a tap runs one again. Save adds the search on screen (its Save chip).
            if (state.smart.isNotEmpty()) {
                blocks += "Smart folders" to { first -> Section("Smart folders", first) {
                for (saved in state.smart) {
                    Item(saved.name, Icons.Filled.SavedSearch, false, onRemove = { onDeleteSmart(saved.name) }) { onOpenSmart(saved.name) }
                }
                } }
            }
            blocks += "Workspaces" to { first -> Section("Workspaces", first) {
            for (workspace in state.workspaces) {
                Item(
                    "${workspace.name} (${workspace.paths.size})", Icons.Filled.Tab, false,
                    onRemove = { onDeleteWorkspace(workspace.name) },
                ) { onOpenWorkspace(workspace.name) }
            }
            Item(if (state.tabs.size == 1) "Save tab" else "Save ${state.tabs.size} tabs", Icons.Filled.Add, false, onClick = onSaveWorkspace)
            } }
            // Folders that were deleted or moved since are left out.
            val recents = remember(state.recents) { state.recents.filter { it.startsWith("/net") || File(it).isDirectory }.take(6) }
            if (recents.isNotEmpty()) {
                blocks += "Recent folders" to { first -> Section("Recent folders", first) {
                for (path in recents) {
                    Item(Paths.name(path).ifEmpty { "/" }, Icons.Filled.History, false, role = IconRole.FOLDER_RECENT) { onOpen(path) }
                }
                } }
            }

            app.strata.settings.Customise.arrangeSections(blocks.map { it.first }).forEachIndexed { index, name ->
                // Keyed, so what a section remembers stays with it when the order changes.
                androidx.compose.runtime.key(name) { blocks.first { it.first == name }.second(index == 0) }
            }
            Section("Settings") {
            Row(
                Modifier.fillMaxWidth().turns(state.useTrash, onChange = onUseTrash).padding(start = 16.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Use the recycle bin", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        app.strata.settings.AppSettings.binWords("Deleted files are kept"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                FeelSwitch(checked = state.useTrash, onCheckedChange = null)
            }
            // A tap steps through Automatic, Always and Never.
            Row(
                Modifier.fillMaxWidth().clickable { onPanes(state.panes.next()) }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Two panes", style = MaterialTheme.typography.bodyLarge)
                    Text(state.panes.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Text(state.panes.label, style = MaterialTheme.typography.labelLarge, color = colors.accent)
            }
            }
            Spacer(Modifier.height(12.dp))
        }
        }
        // Always in reach, however long the panel grows: the look and the settings, as Refile pins them.
        HorizontalDivider(color = colors.line)
        // With very large text the two no longer fit side by side ("Settin"), so they sit one above the other.
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FooterButton("Skins", Icons.Filled.Palette, Chip.SKINS, Modifier.fillMaxWidth(), onOpenSkins)
                FooterButton("Settings", Icons.Filled.Settings, Chip.DEVICE, Modifier.fillMaxWidth(), onOpenFeel)
            }
        } else Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FooterButton("Skins", Icons.Filled.Palette, Chip.SKINS, Modifier.weight(1f), onOpenSkins)
            FooterButton("Settings", Icons.Filled.Settings, Chip.DEVICE, Modifier.weight(1f), onOpenFeel)
        }
        }
    }
}

@Composable
private fun FooterButton(label: String, icon: ImageVector, chip: Chip, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(Corner.TILE.shape).background(LocalSkin.current.colors.text.copy(alpha = 0.06f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChipBadge(icon, chip.pair, 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** How full each cloud is, asked once while the app runs so opening the panel costs nothing. */
private object DrawerSpace {
    private val known = androidx.compose.runtime.mutableStateMapOf<String, app.strata.vfs.StorageSpace>()
    private val asked = HashSet<String>()

    @Composable
    fun of(folder: String): app.strata.vfs.StorageSpace? {
        androidx.compose.runtime.LaunchedEffect(folder) {
            if (asked.add(folder)) {
                runCatching { app.strata.ops.Operations.fs.space(folder) }.getOrNull()?.let { known[folder] = it }
            }
        }
        return known[folder]
    }
}

/**
 * The phone's folders as a tree that opens in place, as in Refile's panel and a desktop file manager:
 * the arrow unfolds a folder, a tap on its name opens it.
 */
@Composable
private fun FolderTree(root: String, current: String, showHidden: Boolean, onOpen: (String) -> Unit) {
    val open = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val children = remember { androidx.compose.runtime.mutableStateMapOf<String, List<String>>() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val colors = LocalSkin.current.colors

    fun load(path: String) {
        scope.launch {
            children[path] = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                File(path).listFiles { f -> f.isDirectory && (showHidden || !f.name.startsWith(".")) }
                    ?.map { it.path }?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { Paths.name(it) }).orEmpty()
            }
        }
    }

    @Composable
    fun Node(path: String, label: String, depth: Int) {
        val isOpen = open[path] == true
        val here = Paths.normalize(path) == current
        Row(
            Modifier.fillMaxWidth().clip(Corner.ROW.shape)
                .background(if (here) colors.accent.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onOpen(path) }
                .padding(start = (8 + depth * 16).dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val turn by androidx.compose.animation.core.animateFloatAsState(if (isOpen) 0f else -90f, LocalMotion.current.effect(200), label = "tree fold")
            IconButton(onClick = { open[path] = !isOpen; if (!isOpen) load(path) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.ExpandMore, contentDescription = if (isOpen) "Fold $label" else "Unfold $label", modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn }, tint = colors.textSecondary)
            }
            Icon(Icons.Filled.Folder, contentDescription = null, tint = if (here) colors.accent else colors.folder, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (here) colors.accent else colors.text, modifier = Modifier.padding(vertical = 10.dp))
        }
        if (isOpen) {
            val kids = children[path]
            when {
                kids == null -> Text("…", color = colors.textSecondary, modifier = Modifier.padding(start = (60 + depth * 16).dp))
                kids.isEmpty() -> Text("No folders inside", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(start = (60 + depth * 16).dp, bottom = 6.dp))
                // Deep trees stay readable: past eight levels the name opens the folder instead.
                depth < 8 -> for (kid in kids) Node(kid, Paths.name(kid), depth + 1)
            }
        }
    }
    Node(root, "Internal storage", 0)
}

/** Bookmarks that can be put in another order: hold one, then drag it up or down. */
@Composable
private fun ReorderableBookmarks(paths: List<String>, onMove: (Int, Int) -> Unit, row: @Composable (String) -> Unit) {
    val haptics = LocalHaptics.current
    val pathsNow by rememberUpdatedState(paths)
    val onMoveNow by rememberUpdatedState(onMove)
    var held by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val step = with(LocalDensity.current) { 56.dp.toPx() }
    for (path in paths) {
        key(path) {
            val lifted = held == path
            Box(
                Modifier
                    .zIndex(if (lifted) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (lifted) shift else 0f
                        val grow = if (lifted) 1.03f else 1f
                        scaleX = grow
                        scaleY = grow
                    }
                    .pointerInput(path) {
                        // Where this bookmark is now: kept here, as the list on screen catches up a frame later.
                        var at = -1
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                at = pathsNow.indexOf(path)
                                held = path
                                shift = 0f
                                haptics.longPress()
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                shift += amount.y
                                if (shift > step / 2 && at in 0 until pathsNow.lastIndex) {
                                    onMoveNow(at, at + 1)
                                    at++
                                    shift -= step
                                    haptics.tick()
                                } else if (shift < -step / 2 && at > 0) {
                                    onMoveNow(at, at - 1)
                                    at--
                                    shift += step
                                    haptics.tick()
                                }
                            },
                            onDragEnd = { held = null; shift = 0f },
                            onDragCancel = { held = null; shift = 0f },
                        )
                    },
            ) { row(path) }
        }
    }
}

/** A heading over a group of the drawer's rows. The first group has no line above it. */
/** Which drawer sections are folded shut, kept between launches. */
private object Folded {
    private val shut = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    private var loaded = false
    fun load(context: android.content.Context) {
        if (loaded) return
        loaded = true
        context.getSharedPreferences("drawer", android.content.Context.MODE_PRIVATE).getStringSet("shut", emptySet()).orEmpty().forEach { shut[it] = true }
    }
    fun isShut(title: String) = shut[title] == true
    fun toggle(context: android.content.Context, title: String) {
        if (isShut(title)) shut.remove(title) else shut[title] = true
        context.getSharedPreferences("drawer", android.content.Context.MODE_PRIVATE).edit().putStringSet("shut", shut.keys.toSet()).apply()
    }
}

/** A section of the drawer under its title. A tap on the title folds the section away or opens it again. */
@Composable
private fun Section(title: String, first: Boolean = false, content: @Composable () -> Unit) {
    // Reads the saved folds the first time only.
    val context = LocalContext.current
    Folded.load(context)
    val shut = Folded.isShut(title)
    val turn by androidx.compose.animation.core.animateFloatAsState(if (shut) -90f else 0f, LocalMotion.current.effect(200), label = "fold")
    // Each section is a soft rounded card of its own, as in Refile's panel.
    Column(
        Modifier.padding(top = if (first) 10.dp else 8.dp).fillMaxWidth().clip(Corner.PANEL.shape)
            .background(LocalSkin.current.colors.text.copy(alpha = 0.04f)).padding(vertical = 4.dp),
    ) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corner.ROW.shape)
            .clickable(onClickLabel = if (shut) "Open $title" else "Fold $title") { Folded.toggle(context, title) }
            .semantics { heading(); stateDescription = if (shut) "Folded" else "Open" }
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = LocalSkin.current.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ExpandMore,
            contentDescription = null,
            tint = LocalSkin.current.colors.textSecondary,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
        )
    }
    androidx.compose.animation.AnimatedVisibility(visible = !shut, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) { Column { content() } }
    }
}

/** The colour each place and tool is known by in the drawer, as on Home's tiles. */
/**
 * Each place's badge colours, top and bottom of its gradient. Places that are also on Home (pictures,
 * downloads, apps, the analyser…) wear the same colours there and here, so one look means one thing.
 */
private enum class Chip(val top: Long, val bottom: Long) {
    HOME(0xFF5C9DFF, 0xFF2F6FEB), STORAGE(0xFF6FA8DC, 0xFF35699C), DOWNLOADS(0xFF35C9C1, 0xFF0E9AA7),
    CAMERA(0xFF5FD67B, 0xFF239B4E), PICTURES(0xFF4FB6FF, 0xFF1F7AEC), DOCUMENTS(0xFFFFC53D, 0xFFF68B0B),
    MUSIC(0xFFFF6FA5, 0xFFE0267A), MOVIES(0xFFFF8A5C, 0xFFF2512A), DEVICE(0xFF6B7684, 0xFF3A434F),
    NETWORK(0xFF9AA8B6, 0xFF5F6E7E), FAVOURITES(0xFFFFD54F, 0xFFF0A000), TRASH(0xFFFF7B7B, 0xFFD93C3C),
    VAULT(0xFF8FA3B8, 0xFF55697F), APPS(0xFF8C9BFF, 0xFF4B5BE0), ANALYSER(0xFFFFA24D, 0xFFEE6A1B),
    SKINS(0xFFFF8AD0, 0xFFD6479F), DRIVE(0xFFD2A77F, 0xFF96693F), TRANSFERS(0xFF5CC8FF, 0xFF2A8DF0), ELEVATED(0xFF9B87FF, 0xFF5B3FD9), AI(0xFFA98BF5, 0xFF6C47D9);

    /** The badge's middle colour, for a soft fill behind a chosen place. */
    val color get() = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.Color(top), androidx.compose.ui.graphics.Color(bottom), 0.5f)
    val pair get() = androidx.compose.ui.graphics.Color(top) to androidx.compose.ui.graphics.Color(bottom)
}

private class Drive(val label: String, val path: String, val usb: Boolean)

/**
 * The SD cards and USB drives mounted now that can be read by their path, kept up to date as they come and
 * go. Drives Android only opens through its folder chooser are left to Home, which can ask for them.
 */
@Composable
private fun rememberDrives(): List<Drive> {
    val context = LocalContext.current
    val drives by androidx.compose.runtime.produceState(initialValue = emptyList<Drive>()) {
        fun read(): List<Drive> {
            val manager = context.getSystemService(android.os.storage.StorageManager::class.java) ?: return emptyList()
            return manager.storageVolumes.filter { !it.isPrimary && it.state.startsWith(android.os.Environment.MEDIA_MOUNTED) }.mapNotNull { v ->
                val dir = if (android.os.Build.VERSION.SDK_INT >= 30) v.directory else v.uuid?.let { java.io.File("/storage/$it") }
                if (dir == null || dir.list() == null) return@mapNotNull null
                val label = runCatching { v.getDescription(context) }.getOrNull()?.takeIf { it.isNotBlank() } ?: "SD card"
                Drive(label, dir.absolutePath, usb = label.contains("USB", ignoreCase = true))
            }
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { read() }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                launch { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { read() } }
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_MEDIA_MOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_EJECT)
            addAction(android.content.Intent.ACTION_MEDIA_REMOVED)
            addDataScheme("file")
        }
        androidx.core.content.ContextCompat.registerReceiver(context, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        awaitDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return drives
}

/** A white symbol on a small gradient squircle: the badge style Home uses, at side-panel size. */
@Composable
private fun ChipBadge(
    icon: ImageVector,
    colors: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>,
    size: androidx.compose.ui.unit.Dp,
) {
    // A skin with its own pictures draws its badges the way its pictures are drawn, as Home does.
    val look = app.strata.skin.rememberPackLook()
    if (look != null) {
        // Bare-symbol packs (Dracula) draw the whole panel in the skin's one colour, as their folders were.
        val one = look.shape == app.strata.skin.PackLook.Shape.GLYPH
        app.strata.skin.PackBadge(look, if (one) LocalSkin.current.colors.accent else colors.first, size, symbol = icon, exact = one)
        return
    }
    // Drawn the way the skin draws Home's badges (Skins › Customise › icons), so the two panels match.
    val active = LocalSkin.current
    val layout = active.skin.layout
    val shape = layout.iconShape.let { if (it == app.strata.skin.IconShape.SKIN) app.strata.skin.IconShape.SQUIRCLE else it }.toShape(size * 0.3f)
    val mid = androidx.compose.ui.graphics.lerp(colors.first, colors.second, 0.5f)
    // Deep enough to read clearly on the page, not a pale pastel (Midnight's rings).
    // Yellow and light grey places need more than the usual step to show on a light panel.
    val ink = active.colors.mark(
        if (active.colors.isDark) androidx.compose.ui.graphics.lerp(mid, androidx.compose.ui.graphics.Color.White, 0.35f)
        else androidx.compose.ui.graphics.lerp(mid, androidx.compose.ui.graphics.Color.Black, 0.25f),
    )
    val white = androidx.compose.ui.graphics.Color.White
    when (layout.iconStyle) {
        app.strata.skin.IconStyle.GRADIENT -> Box(
            Modifier.size(size).clip(shape)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.first, colors.second)))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(white.copy(alpha = 0.18f), androidx.compose.ui.graphics.Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = white, modifier = Modifier.size(size * 0.58f)) }
        app.strata.skin.IconStyle.FILLED -> Box(Modifier.size(size).clip(shape).background(mid), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = white, modifier = Modifier.size(size * 0.58f))
        }
        app.strata.skin.IconStyle.OUTLINED -> Box(Modifier.size(size).clip(shape).border(1.5.dp, ink.copy(alpha = 0.9f), shape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.54f))
        }
        app.strata.skin.IconStyle.PLAIN -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.8f))
        }
        else -> Box(
            Modifier.size(size).clip(shape).background(mid.copy(alpha = ((if (active.colors.isDark) 0.24f else 0.15f) * layout.badgeStrength).coerceIn(0.06f, 0.5f))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.58f)) }
    }
}

/** Badge colours made from one colour, such as a tag's. */
private fun pairOf(c: androidx.compose.ui.graphics.Color) =
    androidx.compose.ui.graphics.lerp(c, androidx.compose.ui.graphics.Color.White, 0.18f) to androidx.compose.ui.graphics.lerp(c, androidx.compose.ui.graphics.Color.Black, 0.12f)

/**
 * The banner at the top of the drawer, in the skin's accent colour: the app's name, the light/dark switch
 * and how full the phone is. A tap opens the phone's storage.
 */
@Composable
private fun DrawerBanner(root: String, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val (used, total) = remember(root) {
        runCatching { StatFs(root).let { (it.totalBytes - it.availableBytes) to it.totalBytes } }.getOrDefault(0L to 0L)
    }
    val share = if (total > 0L) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val ink = colors.onAccent
    val deep = colors.bannerEnd
    // Bands and the button's fill lean away from the words, so nothing behind them ever comes closer to their colour.
    val away = if (ink.luminance() > colors.accent.luminance()) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White
    val dark = app.strata.settings.AppSettings.darkChoice
    // The clock keeps the page's black or white, so the banner is shaded just behind it and clear again below.
    val clock = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current).toFloat()
    val shade = colors.underClock
    // One deep curve under the banner, where the skin is a round one.
    val curve = if (sharpCorners(LocalSkin.current.skin.shape.button)) Corner.TILE.size else 44.dp
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomEnd = curve))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.accent, deep)))
            // Strata means layers: three soft bands of rock lie along the bottom of the banner.
            .drawBehind {
                if (clock > 0f) {
                    val fade = androidx.compose.ui.graphics.Brush.verticalGradient(0f to shade, 0.6f to shade, 1f to shade.copy(alpha = 0f), endY = clock * 1.15f)
                    drawRect(fade, size = androidx.compose.ui.geometry.Size(size.width, clock * 1.15f))
                }
                for (layer in 0 until 3) {
                    val top = size.height * (0.52f + layer * 0.17f)
                    val band = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, top + size.height * 0.10f)
                        cubicTo(size.width * 0.30f, top - size.height * 0.10f, size.width * 0.62f, top + size.height * 0.20f, size.width, top - size.height * 0.04f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(band, away.copy(alpha = 0.07f))
                }
            }
            .clickable(onClickLabel = "Open internal storage", onClick = onClick)
            .statusBarsPadding()
            .padding(start = 24.dp, end = 14.dp, top = 10.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The name as a wordmark: the layers sign, then wide heavy capitals.
            Icon(Icons.Filled.Layers, contentDescription = null, tint = ink, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            // A wordmark is a logo, so it keeps its size and stays on one line whatever the text size.
            val mark = with(androidx.compose.ui.platform.LocalDensity.current) { 22.dp.toSp() }
            Text("STRATA", style = MaterialTheme.typography.titleLarge, fontSize = mark, fontWeight = FontWeight.Black, letterSpacing = 5.sp, color = ink, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            // Light, dark or as the phone: one tap steps to the next.
            Row(
                Modifier.clip(pillShape).background(away.copy(alpha = 0.18f))
                    .clickable(onClickLabel = "Light or dark: ${dark.label}") { app.strata.settings.AppSettings.setDarkChoice(context, dark.next()) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when (dark) {
                        app.strata.settings.DarkChoice.PHONE -> Icons.Filled.BrightnessAuto
                        app.strata.settings.DarkChoice.LIGHT -> Icons.Filled.LightMode
                        app.strata.settings.DarkChoice.DARK -> Icons.Filled.DarkMode
                        app.strata.settings.DarkChoice.TIMED -> Icons.Filled.Schedule
                    },
                    contentDescription = null, tint = ink, modifier = Modifier.size(18.dp),
                )
                // With very large text the words would push into the wordmark; the symbol alone says it.
                if (androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.5f) {
                    Spacer(Modifier.width(6.dp))
                    // "As the phone" crowds the wordmark in a 316dp panel; "Auto" beside the A symbol says the same.
                    val short = when (dark) { app.strata.settings.DarkChoice.PHONE -> "Auto"; app.strata.settings.DarkChoice.TIMED -> "Clock"; else -> dark.label }
                    Text(short, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
                }
            }
        }
        if (total > 0L) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                // How full the phone is, as a ring with the share used in its middle.
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                        val w = 7.dp.toPx()
                        val arc = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                        drawArc(ink.copy(alpha = 0.22f), 0f, 360f, false, at, arc, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                        drawArc(ink, -90f, 360f * share, false, at, arc, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Internal storage", style = MaterialTheme.typography.bodyMedium, color = ink)
                    Text("${app.strata.settings.Sizes.short(context, total - used)} free", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = ink)
                    Text(
                        "${app.strata.settings.Sizes.short(context, used)} of ${app.strata.settings.Sizes.short(context, total)} used",
                        style = MaterialTheme.typography.bodySmall, color = ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun Item(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    /** The skin's icon pack picture to show instead of [icon], when the skin uses a pack. */
    role: IconRole? = null,
    onRemove: (() -> Unit)? = null,
    /** A colour for [icon], such as a tag's. */
    tint: androidx.compose.ui.graphics.Color? = null,
    /** Draws the icon in white on a badge of this colour, as on Home, unless the skin uses an icon pack. */
    chip: Chip? = null,
    /** A second, smaller line, such as how full a cloud is. */
    note: String? = null,
    onClick: () -> Unit,
) {
    val pack = LocalSkin.current.skin.layout.iconSet.drawn
    NavigationDrawerItem(
        label = {
            if (note == null) Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) else Column {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(note, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        icon = {
            // Every row's icon sits on a badge of the same size, so all the labels line up. A tag keeps its own colour.
            val badge = tint?.let(::pairOf) ?: chip?.pair ?: Chip.DEVICE.pair
            // Only the pack's own picture for this place: a pack without one (Downloads, Camera…) would
            // otherwise hand back its plain folder, and every place would look the same.
            // A folder the pack has no picture of is built from its own folder (see PackPicture).
            if (!(pack && role != null && !glyphPack() && app.strata.skin.PackPicture(role, icon, Modifier.size(26.dp)))) ChipBadge(icon, badge, 30.dp)
        },
        selected = selected,
        onClick = onClick,
        shape = pillShape,
        badge = if (onRemove == null) null else ({
            IconButton(onClick = onRemove) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Remove $label") }
        }),
        // Labels in the main text colour, like the place tiles, rather than the default greyer tone.
        colors = NavigationDrawerItemDefaults.colors(
            unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            unselectedTextColor = LocalSkin.current.colors.text,
        ),
        modifier = Modifier.height(if (note == null) 50.dp else 58.dp),
    )
}

private class Place(
    val label: String,
    val icon: ImageVector,
    val role: IconRole,
    val chip: Chip,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** Places as tiles, three to a row: the icon on its coloured square over the name. */
@Composable
private fun PlaceTiles(places: List<Place>) {
    val colors = LocalSkin.current.colors
    val pack = LocalSkin.current.skin.layout.iconSet.drawn
    // Two-column chips, icon and name side by side: half the height of the old tall tiles, and names fit
    // at any text size. One to a row when the phone's text is very large.
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val across = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 1 else 2
        for (row in places.chunked(across)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (place in row) {
                    val shape = Corner.ROW.shape
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(shape)
                            .background(if (place.selected) place.chip.color.copy(alpha = 0.18f) else colors.text.copy(alpha = 0.05f))
                            .clickable(onClick = place.onClick)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The pack's own picture for this place, else a badge in the skin's style: a pack's plain
                        // folder for every place would make Downloads, Camera and Pictures look the same.
                        if (!(pack && !glyphPack() && app.strata.skin.PackPicture(place.role, place.icon, Modifier.size(28.dp)))) {
                            ChipBadge(place.icon, place.chip.pair, 28.dp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(place.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}


/** Whether the skin's pack draws bare one-colour symbols (Dracula): its side panel is then all one colour. */
@Composable
private fun glyphPack(): Boolean = app.strata.skin.rememberPackLook()?.shape == app.strata.skin.PackLook.Shape.GLYPH
