package app.strata.browser

import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.semantics.selected
import app.strata.net.badge
import app.strata.net.mark
import app.strata.settings.PanelRow
import app.strata.skin.whiteClock
import app.strata.skin.Clock
import app.strata.skin.tile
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
import app.strata.skin.Vivid
import app.strata.skin.pillShape
import app.strata.skin.sharpCorners
import app.strata.skin.toShape
import androidx.compose.material.icons.filled.Layers
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Folder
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
import androidx.compose.foundation.layout.heightIn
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
    modifier: Modifier = Modifier,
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
    ModalDrawerSheet(modifier = modifier.width(app.strata.ui.panelWidth), drawerContainerColor = colors.card, drawerContentColor = colors.text, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)) {
        val drawerContext = LocalContext.current
        Column(Modifier.fillMaxHeight()) {
        // Strata's banner stays at the top while the sections scroll under it, as Refile's does.
        // On a short screen (a phone on its side) the banner scrolls away with the rest, to leave room for the list.
        val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        if (!short) DrawerBanner(state.root) { onOpen(state.root) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if (short) DrawerBanner(state.root) { onOpen(state.root) }
        Column(Modifier.padding(horizontal = 10.dp)) {
            // The sections in the order chosen under Settings › Customise, without those hidden there.
            // Settings always stays at the bottom, as in Refile.
            val blocks = mutableListOf<Pair<String, @Composable (Boolean) -> Unit>>()
            fun section(name: String, rows: List<PanelItem>) { if (rows.isNotEmpty()) blocks += name to { first -> Section(name, first) { for (row in rows) key(row.key) { Item(row) } } } }
            val features = app.strata.settings.Features
            val power = app.strata.settings.AppSettings.power
            val drives = rememberDrives()
            val accounts = (app.strata.net.Net.store.connections + app.strata.net.Unlocked.open).distinctBy { it.id }.filter { app.strata.settings.Customise.accountShown(it.id) }
            // A saved cloud or server, with its own mark and how full it is where the service says.
            @Composable
            fun account(config: app.strata.net.NetConfig): PanelItem {
                val folder = app.strata.net.Net.folderOf(config)
                val room = if (config.kind == app.strata.net.NetKind.LOCKED) null else DrawerSpace.of(folder)
                return PanelItem(
                    row = null, icon = config.kind.mark, selected = current == folder || current.startsWith("$folder/"), label = config.name, key = "account:" + config.id,
                    note = room?.let { r -> r.total?.let { "${app.strata.settings.Sizes.short(drawerContext, r.used)} of ${app.strata.settings.Sizes.short(drawerContext, it)} used" } ?: "${app.strata.settings.Sizes.short(drawerContext, r.used)} used" } ?: config.kind.label.takeIf { it != config.name },
                    badge = config.kind.badge.pair,
                    // An encrypted folder that is only open for now goes by itself when it is locked again.
                    onTakeOut = if (app.strata.net.Unlocked.isKept(config)) ({ app.strata.settings.Customise.setAccountShown(drawerContext, config.id, false) }) else null,
                ) { onOpen(folder) }
            }
            section("Places", buildList {
                add(PanelItem(PanelRow.HOME, Icons.Filled.Home, onClick = onOpenHome))
                add(PanelItem(PanelRow.STORAGE, Icons.Filled.PhoneAndroid, current == Paths.normalize(state.root)) { onOpen(state.root) })
                // SD cards and USB drives the phone has mounted and Strata can read, as Home lists them.
                for (drive in drives) add(
                    PanelItem(PanelRow.DRIVES, if (drive.usb) Icons.Filled.Usb else Icons.Filled.SdCard, current == drive.path || current.startsWith(drive.path + "/"), label = drive.label, key = drive.path) { onOpen(drive.path) },
                )
                // The usual folders, for who wants them here too: Home has them already.
                for ((row, folder, icon) in listOf(
                    Triple(PanelRow.DOWNLOADS, "Download", Icons.Filled.Download), Triple(PanelRow.CAMERA, "DCIM", Icons.Filled.PhotoCamera),
                    Triple(PanelRow.PICTURES, "Pictures", Icons.Filled.Image), Triple(PanelRow.DOCUMENTS, "Documents", Icons.Filled.Description),
                    Triple(PanelRow.MUSIC, "Music", Icons.Filled.MusicNote), Triple(PanelRow.MOVIES, "Movies", Icons.Filled.Movie),
                )) {
                    val path = Paths.join(state.root, folder)
                    if (app.strata.settings.Customise.rowShown(row) && File(path).isDirectory) add(PanelItem(row, icon, current == path) { onOpen(path) })
                }
                // Simple mode keeps the phone's system folders and root tools out of sight (see AppSettings).
                if (power) add(PanelItem(PanelRow.DEVICE, Icons.Filled.Storage, current == "/") { onOpen("/") })
                for (config in accounts) if (config.kind == app.strata.net.NetKind.LOCKED) add(account(config))
            }.filter { it.row == null || app.strata.settings.Customise.rowShown(it.row) })
            // Only what is saved on the phone. Without an account the section isn't there; Home leads to adding one.
            section("Network", buildList {
                for (config in accounts) if (config.kind != app.strata.net.NetKind.LOCKED) add(account(config))
                if (features.on(app.strata.settings.Feature.NETWORK)) add(PanelItem(PanelRow.NETWORK, Icons.Filled.Router, current == "/net", onClick = onOpenNetwork))
            }.filter { it.row == null || app.strata.settings.Customise.rowShown(it.row) })
            blocks += "Folder tree" to { first -> Section("Folder tree", first) {
                FolderTree(state.root, current, state.options.showHidden, onOpen)
            } }
            section("Collections", buildList {
                add(PanelItem(PanelRow.FAVOURITES, Icons.Filled.Star, label = if (state.favourites.isEmpty()) "Favourites" else "Favourites (${state.favourites.size})", onClick = onShowFavourites))
                add(PanelItem(PanelRow.TRASH, Icons.Filled.Delete, onClick = onOpenTrash))
                add(PanelItem(PanelRow.TRANSFERS, Icons.Filled.SwapVert, onClick = onOpenTransfers))
                if (features.on(app.strata.settings.Feature.VAULT)) add(PanelItem(PanelRow.VAULT, Icons.Filled.Lock, onClick = onOpenVault))
            }.filter { app.strata.settings.Customise.rowShown(it.row!!) })
            var aiNames by remember { mutableStateOf(false) }
            if (aiNames) app.strata.ai.AiNamingDialog(onDismiss = { aiNames = false })
            section("Tools", buildList {
                if (features.on(app.strata.settings.Feature.APPS)) add(PanelItem(PanelRow.APPS, Icons.Filled.Apps, onClick = onOpenApps))
                if (features.on(app.strata.settings.Feature.ANALYSER)) add(PanelItem(PanelRow.ANALYSER, Icons.Filled.DonutLarge, onClick = onAnalyze))
                if (features.on(app.strata.settings.Feature.AI_NAMES)) add(PanelItem(PanelRow.AI_NAMES, Icons.Filled.AutoAwesome, onClick = { aiNames = true }))
                if ((power && features.on(app.strata.settings.Feature.ELEVATED)) || elevatedOn) add(PanelItem(PanelRow.ELEVATED, Icons.Filled.Security, label = if (elevatedOn) "Elevated (on)" else "Elevated", onClick = onOpenElevated))
                if ((power || elevatedOn) && features.on(app.strata.settings.Feature.TERMINAL)) {
                    add(PanelItem(PanelRow.TERMINAL, Icons.Filled.Terminal) { app.strata.shell.ShellNav.terminal(current) })
                    add(PanelItem(PanelRow.LOGCAT, Icons.Filled.BugReport) { app.strata.shell.ShellNav.logcat() })
                }
            }.filter { app.strata.settings.Customise.rowShown(it.row!!) })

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
            // A tap steps through Automatic, Always and Never. The note has the whole width: beside the choice it broke into
            // five short lines in the narrow panel.
            Column(
                Modifier.fillMaxWidth().clickable { onPanes(state.panes.next()) }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Two panes", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(state.panes.label, style = MaterialTheme.typography.labelLarge, color = colors.accent)
                }
                Text(state.panes.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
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
        } else Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FooterButton("Skins", Icons.Filled.Palette, Chip.SKINS, Modifier.weight(1f), onOpenSkins)
            FooterButton("Settings", Icons.Filled.Settings, Chip.DEVICE, Modifier.weight(1f), onOpenFeel)
        }
        }
    }
}

@Composable
private fun FooterButton(label: String, icon: ImageVector, chip: Chip, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(Corner.TILE.shape).background(LocalSkin.current.colors.text.copy(alpha = 0.06f)).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChipBadge(icon, chip.pair, 26.dp)
        Spacer(Modifier.width(8.dp))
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
                .padding(start = (2 + depth * 16).dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val turn by androidx.compose.animation.core.animateFloatAsState(if (isOpen) 0f else -90f, LocalMotion.current.effect(200), label = "tree fold")
            IconButton(onClick = { open[path] = !isOpen; if (!isOpen) load(path) }, modifier = Modifier.size(48.dp)) {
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
    var menu by remember { mutableStateOf(false) }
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
            .combinedClickable(
                onClickLabel = if (shut) "Open $title" else "Fold $title",
                onLongClickLabel = if (title in app.strata.settings.Customise.SECTIONS) "Remove from side panel" else null,
                onLongClick = if (title in app.strata.settings.Customise.SECTIONS) ({ menu = true }) else null,
            ) { Folded.toggle(context, title) }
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
        TakeOutMenu(menu, "Remove $title from side panel", { menu = false }) {
            if (app.strata.settings.Customise.setSectionHidden(context, title, true)) true
            else { android.widget.Toast.makeText(context, "Keep at least one section in the panel", android.widget.Toast.LENGTH_SHORT).show(); false }
        }
    }
    androidx.compose.animation.AnimatedVisibility(visible = !shut, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) { Column { content() } }
    }
}

/** The colour each place and tool is known by in the drawer, as on Home's tiles. */
/**
 * Each place's badge colours, top and bottom of its gradient. Places that are also on Home (pictures,
 * downloads, apps, the analyser…) wear the same colours there and here, so one look means one thing.
 */
private enum class Chip(private val vivid: Vivid) {
    HOME(Vivid.CORNFLOWER), STORAGE(Vivid.STEEL), DOWNLOADS(Vivid.TEAL),
    CAMERA(Vivid.GREEN), PICTURES(Vivid.BLUE), DOCUMENTS(Vivid.AMBER),
    MUSIC(Vivid.PINK), MOVIES(Vivid.CORAL), DEVICE(Vivid.IRON),
    NETWORK(Vivid.GREY), FAVOURITES(Vivid.GOLD), TRASH(Vivid.RED),
    VAULT(Vivid.SLATE), APPS(Vivid.INDIGO), ANALYSER(Vivid.ORANGE),
    SKINS(Vivid.ROSE), DRIVE(Vivid.BROWN), TRANSFERS(Vivid.SKY), ELEVATED(Vivid.IRIS), AI(Vivid.VIOLET);

    /** The badge's middle colour, for a soft fill behind a chosen place. */
    val color get() = androidx.compose.ui.graphics.lerp(vivid.light, vivid.deep, 0.5f)
    val pair get() = vivid.pair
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
        // Bare-symbol packs draw the whole panel in the skin's one colour, as their folders were.
        val one = look.shape == app.strata.skin.PackLook.Shape.GLYPH
        app.strata.skin.PackBadge(look, if (one) LocalSkin.current.colors.accent else colors.first, size, symbol = icon, exact = one)
        return
    }
    // Drawn the way the skin draws Home's badges (Skins › Customise › icons), so the two panels match.
    val active = LocalSkin.current
    val layout = active.skin.layout
    val shape = layout.iconShape.let { if (it == app.strata.skin.IconShape.SKIN) app.strata.skin.IconShape.SQUIRCLE else it }.toShape(size * 0.3f)
    val mid = androidx.compose.ui.graphics.lerp(colors.first, colors.second, 0.5f)
    val wash = ((if (active.colors.isDark) 0.24f else 0.15f) * layout.badgeStrength).coerceIn(0.06f, 0.5f)
    // Deep enough to read clearly on the page, not a pale pastel (Midnight's rings).
    // Yellow and light grey places need more than the usual step to show on a light panel.
    val ink = active.symbol(
        if (active.colors.isDark) androidx.compose.ui.graphics.lerp(mid, androidx.compose.ui.graphics.Color.White, 0.35f)
        else androidx.compose.ui.graphics.lerp(mid, androidx.compose.ui.graphics.Color.Black, 0.25f),
        wash,
    )
    val white = androidx.compose.ui.graphics.Color.White
    when (layout.iconStyle) {
        app.strata.skin.IconStyle.GRADIENT -> Box(
            Modifier.size(size).clip(shape)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.first, colors.second)))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(white.copy(alpha = 0.18f), androidx.compose.ui.graphics.Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = white, modifier = Modifier.size(size * 0.58f)) }
        app.strata.skin.IconStyle.FILLED -> {
            val (fill, on) = mid.tile()
            Box(Modifier.size(size).clip(shape).background(fill), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = on, modifier = Modifier.size(size * 0.58f))
            }
        }
        app.strata.skin.IconStyle.OUTLINED -> Box(Modifier.size(size).clip(shape).border(1.5.dp, ink.copy(alpha = 0.9f), shape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.54f))
        }
        app.strata.skin.IconStyle.PLAIN -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.8f))
        }
        else -> Box(
            Modifier.size(size).clip(shape).background(mid.copy(alpha = wash)),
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
    // The clock keeps the black or white it has over the screen behind, so the banner is shaded just behind it and clear again below.
    val clock = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current).toFloat()
    val shade = colors.underClock(LocalSkin.current.whiteClock(Clock.under))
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
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The name as a wordmark: the layers sign, then wide heavy capitals.
            Icon(Icons.Filled.Layers, contentDescription = null, tint = ink, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            // A wordmark is a logo, so it keeps its size and stays on one line whatever the text size.
            val mark = with(androidx.compose.ui.platform.LocalDensity.current) { 19.dp.toSp() }
            Text("STRATA", style = MaterialTheme.typography.titleLarge, fontSize = mark, fontWeight = FontWeight.Black, letterSpacing = 3.sp, color = ink, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            // Light, dark or as the phone: one tap steps to the next. A symbol alone, as the panel is narrow.
            Row(
                Modifier.clip(pillShape).background(away.copy(alpha = 0.18f))
                    .clickable(onClickLabel = "Change") { app.strata.settings.AppSettings.setDarkChoice(context, dark.next()) }
                    .heightIn(min = 36.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when (dark) {
                        app.strata.settings.DarkChoice.PHONE -> Icons.Filled.BrightnessAuto
                        app.strata.settings.DarkChoice.LIGHT -> Icons.Filled.LightMode
                        app.strata.settings.DarkChoice.DARK -> Icons.Filled.DarkMode
                        app.strata.settings.DarkChoice.TIMED -> Icons.Filled.Schedule
                    },
                    contentDescription = "Light or dark: ${dark.label}", tint = ink, modifier = Modifier.size(20.dp),
                )
            }
        }
        if (total > 0L) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                // How full the phone is, as a ring with the share used in its middle.
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                        val w = 7.dp.toPx()
                        val arc = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                        drawArc(ink.copy(alpha = 0.22f), 0f, 360f, false, at, arc, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                        drawArc(ink, -90f, 360f * share, false, at, arc, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink)
                }
                Spacer(Modifier.width(14.dp))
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

/** One row of Places, Collections or Tools. [row] says which it is under Settings › Customise; a saved account has none. */
private class PanelItem(
    val row: PanelRow?,
    val icon: ImageVector,
    val selected: Boolean = false,
    val label: String = row?.label.orEmpty(),
    val key: String = row?.name ?: label,
    val note: String? = null,
    /** Its badge's own two colours, for an account. */
    val badge: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>? = null,
    val onTakeOut: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
private fun Item(item: PanelItem) {
    val context = LocalContext.current
    Item(
        item.label, item.icon, item.selected, role = item.row?.look?.first, chip = item.row?.look?.second, badge = item.badge, note = item.note, onClick = item.onClick,
        onTakeOut = item.row?.let { row -> { app.strata.settings.Customise.setRowShown(context, row, false) } } ?: item.onTakeOut,
    )
}

/** The one choice of a held row or section title. Taking something out of the panel deletes nothing. [onTakeOut] says whether it did. */
@Composable
private fun TakeOutMenu(open: Boolean, words: String, onDismiss: () -> Unit, onTakeOut: () -> Boolean) {
    val context = LocalContext.current
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(words) },
            leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
            onClick = {
                onDismiss()
                if (onTakeOut()) android.widget.Toast.makeText(context, "Removed. Put it back in Settings › Look › Toolbars and panels", android.widget.Toast.LENGTH_LONG).show()
            },
        )
    }
}

/** The icon pack's picture for a row, and the colours of its badge. */
private val PanelRow.look: Pair<IconRole?, Chip?>
    get() = when (this) {
        PanelRow.HOME -> IconRole.HOME to Chip.HOME
        PanelRow.STORAGE -> IconRole.INTERNAL to Chip.STORAGE
        PanelRow.DRIVES -> null to Chip.DRIVE
        PanelRow.DOWNLOADS -> IconRole.FOLDER_DOWNLOAD to Chip.DOWNLOADS
        PanelRow.CAMERA -> IconRole.FOLDER_CAMERA to Chip.CAMERA
        PanelRow.PICTURES -> IconRole.FOLDER_PICTURES to Chip.PICTURES
        PanelRow.DOCUMENTS -> IconRole.FOLDER_DOCUMENTS to Chip.DOCUMENTS
        PanelRow.MUSIC -> IconRole.FOLDER_MUSIC to Chip.MUSIC
        PanelRow.MOVIES -> IconRole.FOLDER_VIDEOS to Chip.MOVIES
        PanelRow.DEVICE -> IconRole.ROOT to Chip.DEVICE
        PanelRow.NETWORK -> IconRole.SERVER to Chip.NETWORK
        PanelRow.FAVOURITES -> null to Chip.FAVOURITES
        PanelRow.TRASH -> IconRole.TRASH to Chip.TRASH
        PanelRow.TRANSFERS -> null to Chip.TRANSFERS
        PanelRow.VAULT -> IconRole.LOCK to Chip.VAULT
        PanelRow.APPS -> null to Chip.APPS
        PanelRow.ANALYSER -> null to Chip.ANALYSER
        PanelRow.AI_NAMES -> null to Chip.AI
        PanelRow.ELEVATED -> IconRole.LOCK to Chip.ELEVATED
        PanelRow.TERMINAL, PanelRow.LOGCAT -> null to null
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
    /** The badge's own two colours, where it is not one of the panel's places. */
    badge: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>? = null,
    /** A second, smaller line, such as how full a cloud is. */
    note: String? = null,
    /** Holding the row offers to take it out of the panel. */
    onTakeOut: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val pack = LocalSkin.current.skin.layout.iconSet.drawn
    // Labels in the main text colour, rather than the default greyer tone.
    val look = NavigationDrawerItemDefaults.colors(
        unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
        unselectedTextColor = LocalSkin.current.colors.text,
    )
    var menu by remember { mutableStateOf(false) }
    // Drawn as Material's NavigationDrawerItem, which can't be held.
    Row(
        Modifier
            .fillMaxWidth().height(if (note == null) 48.dp else 56.dp).clip(pillShape).background(look.containerColor(selected).value)
            .combinedClickable(
                role = androidx.compose.ui.semantics.Role.Tab,
                onLongClickLabel = if (onTakeOut != null) "Remove from side panel" else null,
                onLongClick = if (onTakeOut != null) ({ menu = true }) else null,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(start = 14.dp, end = if (onRemove == null) 14.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Every row's icon sits on a badge of the same size, so all the labels line up. A tag keeps its own colour.
        val pair = badge ?: tint?.let(::pairOf) ?: chip?.pair ?: Chip.DEVICE.pair
        // Only the pack's own picture for this place: a pack without one (Downloads, Camera…) would
        // otherwise hand back its plain folder, and every place would look the same.
        // A folder the pack has no picture of is built from its own folder (see PackPicture).
        if (!(pack && role != null && !glyphPack() && app.strata.skin.PackPicture(role, icon, Modifier.size(26.dp)))) ChipBadge(icon, pair, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = look.textColor(selected).value, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Remove $label", tint = look.textColor(selected).value) }
        }
        if (onTakeOut != null) TakeOutMenu(menu, "Remove from side panel", { menu = false }) { onTakeOut(); true }
    }
}

/** Whether the skin's pack draws bare one-colour symbols: its side panel is then all one colour. */
@Composable
private fun glyphPack(): Boolean = app.strata.skin.rememberPackLook()?.shape == app.strata.skin.PackLook.Shape.GLYPH
