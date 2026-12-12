package app.strata.browser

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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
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
    onOpenSkins: () -> Unit,
    onOpenElevated: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenFeel: () -> Unit,
    onOpenApps: () -> Unit = {},
    onShowFavourites: () -> Unit = {},
    onOpenWorkspace: (String) -> Unit = {},
    onDeleteWorkspace: (String) -> Unit = {},
    onSaveWorkspace: () -> Unit = {},
    /** A bookmark held and dragged to another place in the list. */
    onMoveBookmark: (from: Int, to: Int) -> Unit = { _, _ -> },
    onShowTag: (colour: Int) -> Unit = {},
    onAnalyze: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    elevatedOn: Boolean,
    onUseTrash: (Boolean) -> Unit,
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
    ModalDrawerSheet(drawerContainerColor = colors.card, drawerContentColor = colors.text) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Text(
                "Strata",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 12.dp),
            )
            Item("Home", Icons.Filled.Home, false, role = IconRole.HOME, onClick = onOpenHome)
            Item("Internal storage", Icons.Filled.PhoneAndroid, current == Paths.normalize(state.root), role = IconRole.INTERNAL) { onOpen(state.root) }
            for ((label, path, icon) in places) {
                val role = when (label) {
                    "Downloads" -> IconRole.FOLDER_DOWNLOAD
                    "Camera" -> IconRole.FOLDER_CAMERA
                    "Pictures" -> IconRole.FOLDER_PICTURES
                    "Documents" -> IconRole.FOLDER_DOCUMENTS
                    "Music" -> IconRole.FOLDER_MUSIC
                    else -> IconRole.FOLDER_VIDEOS
                }
                Item(label, icon, current == path, role = role) { onOpen(path) }
            }
            Item("Device (/)", Icons.Filled.Storage, current == "/", role = IconRole.ROOT) { onOpen("/") }
            Item("Network", Icons.Filled.Router, current == "/net" || current.startsWith("/net/"), role = IconRole.SERVER, onClick = onOpenNetwork)
            Item("Recycle bin", Icons.Filled.Delete, false, role = IconRole.TRASH, onClick = onOpenTrash)
            Item("Skins", Icons.Filled.Palette, false, onClick = onOpenSkins)
            Item(if (elevatedOn) "Elevated access (on)" else "Elevated access", Icons.Filled.Security, false, role = IconRole.LOCK, onClick = onOpenElevated)
            Item(if (state.favourites.isEmpty()) "Favourites" else "Favourites (${state.favourites.size})", Icons.Filled.Star, false, onClick = onShowFavourites)
            Item("Installed apps", Icons.Filled.Apps, false, onClick = onOpenApps)
            Item("Storage analyser", Icons.Filled.DonutLarge, false, onClick = onAnalyze)
            Item("Vault", Icons.Filled.Lock, false, role = IconRole.LOCK, onClick = onOpenVault)

            if (state.bookmarks.isNotEmpty()) {
                Section("Bookmarks")
                ReorderableBookmarks(state.bookmarks, onMoveBookmark) { path ->
                    Item(Paths.name(path).ifEmpty { "/" }, Icons.Filled.Bookmark, current == path, role = IconRole.FOLDER_FAVORITES, onRemove = { onToggleBookmark(path) }) {
                        onOpen(path)
                    }
                }
            }
            // Only the tag colours in use, with how many items carry each.
            val tagCounts = TAG_COLOURS.indices.associateWith { i -> state.tags.values.count { it and (1 shl i) != 0 } }.filterValues { it > 0 }
            if (tagCounts.isNotEmpty()) {
                Section("Tags")
                for ((i, n) in tagCounts) {
                    Item("${TAG_COLOURS[i].first} ($n)", Icons.AutoMirrored.Filled.Label, false, tint = TAG_COLOURS[i].second) { onShowTag(i) }
                }
            }
            Section("Workspaces")
            for (workspace in state.workspaces) {
                Item(
                    "${workspace.name} (${workspace.paths.size})", Icons.Filled.Tab, false,
                    onRemove = { onDeleteWorkspace(workspace.name) },
                ) { onOpenWorkspace(workspace.name) }
            }
            Item(if (state.tabs.size == 1) "Save this tab as a workspace" else "Save these ${state.tabs.size} tabs as a workspace", Icons.Filled.Add, false, onClick = onSaveWorkspace)
            if (state.recents.isNotEmpty()) {
                Section("Recent folders")
                for (path in state.recents) {
                    Item(Paths.name(path).ifEmpty { "/" }, Icons.Filled.History, false, role = IconRole.FOLDER_RECENT) { onOpen(path) }
                }
            }

            Section("Settings")
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Use the recycle bin", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Deleted files are kept for ${BrowserViewModel.TRASH_DAYS} days",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                FeelSwitch(checked = state.useTrash, onCheckedChange = onUseTrash)
            }
            Item("Gestures and touch", Icons.Filled.TouchApp, false, role = IconRole.SETTINGS, onClick = onOpenFeel)
            Spacer(Modifier.height(24.dp))
        }
    }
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

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = LocalSkin.current.colors.line)
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = LocalSkin.current.colors.textSecondary,
        modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
    )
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
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = {
            when {
                tint != null -> Icon(icon, contentDescription = null, tint = tint)
                role != null -> PackIcon(role, icon, contentDescription = null, Modifier.size(24.dp))
                else -> Icon(icon, contentDescription = null)
            }
        },
        selected = selected,
        onClick = onClick,
        badge = if (onRemove == null) null else ({
            IconButton(onClick = onRemove) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Remove $label") }
        }),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}
