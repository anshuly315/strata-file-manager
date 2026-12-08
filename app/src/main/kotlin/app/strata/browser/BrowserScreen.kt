package app.strata.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.ViewMode
import app.strata.elevated.Elevated
import app.strata.elevated.RoutingFileSystem
import app.strata.ops.Operations
import app.strata.ops.RunningOperation
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.vfs.FileEntry
import app.strata.vfs.ListOptions
import app.strata.vfs.Paths
import app.strata.vfs.SortKey
import kotlinx.coroutines.launch

private enum class NameDialog { NEW_FOLDER, NEW_FILE, RENAME, GO_TO }

@Composable
fun BrowserScreen(vm: BrowserViewModel, onOpenSkins: () -> Unit, onOpenTrash: () -> Unit, onOpenElevated: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val elevated by Elevated.state.collectAsStateWithLifecycle()
    val operation by Operations.running.collectAsStateWithLifecycle()
    val pending by Operations.pending.collectAsStateWithLifecycle()
    val conflict by Operations.conflict.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var nameDialog by remember { mutableStateOf<NameDialog?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val tab = state.active

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(
        enabled = !drawer.isOpen && (searching || tab.selecting || tab.search != null || tab.path != Paths.normalize(state.root)),
    ) {
        if (searching && !tab.selecting && tab.search == null) {
            searching = false
            vm.setFilter("")
        } else {
            vm.back()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { text ->
            vm.dismissMessage()
            scope.launch { snackbar.showSnackbar(text) }
        }
    }

    val onItemClick: (TabState, FileEntry) -> Unit = { t, entry ->
        vm.focus(t.id)
        when {
            t.selecting && t.id == state.activeId -> vm.toggle(entry)
            entry.isDirectory -> { searching = false; vm.open(entry.path, t.id) }
            else -> vm.openFile(entry)
        }
    }
    val onItemLongClick: (TabState, FileEntry) -> Unit = { t, entry ->
        if (t.id != state.activeId) {
            vm.clearSelection()
            vm.focus(t.id)
        }
        vm.toggle(entry)
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            BrowserDrawer(
                state = state,
                onOpen = { path -> scope.launch { drawer.close() }; searching = false; vm.open(path) },
                onToggleBookmark = vm::toggleBookmark,
                onOpenTrash = { scope.launch { drawer.close() }; onOpenTrash() },
                onOpenSkins = { scope.launch { drawer.close() }; onOpenSkins() },
                onOpenElevated = { scope.launch { drawer.close() }; onOpenElevated() },
                elevatedOn = elevated.connected,
                onUseTrash = vm::setUseTrash,
            )
        },
    ) {
        SkinBackdrop {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 600.dp
                LaunchedEffect(wide, state.tabs.size) { if (wide) vm.ensureCompanion() }
                val companion = if (wide) state.tabs.firstOrNull { it.id == state.companionId && it.id != state.activeId } else null

                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = LocalSkin.current.colors.text,
                    snackbarHost = { SnackbarHost(snackbar) },
                    topBar = {
                        Column(Modifier.background(skinBarColor())) {
                            if (tab.selecting) {
                                SelectionBar(
                                    count = tab.selection.size,
                                    hasOtherPane = companion != null,
                                    onClose = vm::clearSelection,
                                    onSelectAll = vm::selectAll,
                                    onCopy = { vm.copySelection(cut = false) },
                                    onCut = { vm.copySelection(cut = true) },
                                    onRename = { nameDialog = NameDialog.RENAME },
                                    onDelete = { confirmDelete = true },
                                    onSendToOther = vm::sendToOtherPane,
                                )
                            } else {
                                MainBar(
                                    state = state,
                                    searching = searching,
                                    onMenu = { scope.launch { drawer.open() } },
                                    onSearchToggle = {
                                        if (tab.search != null) {
                                            vm.closeSearch()
                                            searching = false
                                        } else {
                                            searching = !searching
                                            if (!searching) vm.setFilter("")
                                        }
                                    },
                                    onFilter = vm::setFilter,
                                    onSearchDeep = { if (tab.filter.isNotBlank()) vm.searchDeep(tab.filter.trim()) },
                                    onOptions = vm::setOptions,
                                    onViewMode = vm::setViewMode,
                                    onNewTab = { vm.newTab() },
                                    onNewFile = { nameDialog = NameDialog.NEW_FILE },
                                    onGoTo = { nameDialog = NameDialog.GO_TO },
                                    onToggleBookmark = { vm.toggleBookmark(tab.path) },
                                    onRefresh = { vm.refresh() },
                                )
                            }
                            TabStrip(state, companion?.id, onFocus = vm::focus, onClose = vm::closeTab, onNew = { vm.newTab() })
                            operation?.let { OperationStrip(it, pending - 1, Operations::cancelCurrent) }
                        }
                    },
                    bottomBar = {
                        state.clipboard?.let { clip ->
                            PasteBar(clip, onPaste = vm::paste, onCancel = vm::clearClipboard)
                        }
                    },
                    floatingActionButton = {
                        if (!tab.selecting && state.clipboard == null && tab.search == null) {
                            ExtendedFloatingActionButton(
                                onClick = { nameDialog = NameDialog.NEW_FOLDER },
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text("New folder") },
                            )
                        }
                    },
                ) { padding ->
                    val panes = if (companion == null) {
                        listOf(tab)
                    } else {
                        listOf(tab, companion).sortedBy { t -> state.tabs.indexOfFirst { it.id == t.id } }
                    }
                    Row(Modifier.fillMaxSize().padding(padding)) {
                        panes.forEachIndexed { i, t ->
                            if (i > 0) {
                                Box(Modifier.fillMaxHeight().width(1.dp).background(LocalSkin.current.colors.line))
                            }
                            Pane(
                                tab = t,
                                root = state.root,
                                viewMode = state.viewMode,
                                showFocus = panes.size > 1,
                                focused = t.id == state.activeId,
                                onOpenPath = { path -> vm.focus(t.id); vm.open(path, t.id) },
                                onClick = { entry -> onItemClick(t, entry) },
                                onLongClick = { entry -> onItemLongClick(t, entry) },
                                onSearchChange = { size, age ->
                                    vm.focus(t.id)
                                    t.search?.let { vm.searchDeep(it.text, size, age) }
                                },
                                onCloseSearch = { vm.focus(t.id); vm.closeSearch(); searching = false },
                                elevated = elevated,
                                onSetUpElevated = onOpenElevated,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }

    when (nameDialog) {
        NameDialog.NEW_FOLDER -> NameInputDialog("New folder", "", "Create", onDismiss = { nameDialog = null }) {
            vm.createFolder(it); nameDialog = null
        }
        NameDialog.NEW_FILE -> NameInputDialog("New file", "", "Create", onDismiss = { nameDialog = null }) {
            vm.createFile(it); nameDialog = null
        }
        NameDialog.RENAME -> {
            val path = tab.selection.firstOrNull()
            if (path == null) {
                nameDialog = null
            } else {
                NameInputDialog("Rename", Paths.name(path), "Rename", onDismiss = { nameDialog = null }) {
                    vm.rename(path, it); nameDialog = null
                }
            }
        }
        NameDialog.GO_TO -> NameInputDialog("Go to folder", tab.path, "Go", label = "Path", onDismiss = { nameDialog = null }) {
            val typed = it.trim()
            searching = false
            vm.open(if (typed.startsWith("/")) typed else "/$typed")
            nameDialog = null
        }
        null -> Unit
    }

    if (confirmDelete) {
        DeleteDialog(
            count = tab.selection.size,
            // Files only the helper can reach never go to the recycle bin, so don't offer it.
            useTrash = state.useTrash && tab.selection.none { RoutingFileSystem.needsHelper(it) },
            onDismiss = { confirmDelete = false },
            onConfirm = { permanently -> confirmDelete = false; vm.deleteSelection(permanently) },
        )
    }

    conflict?.let { ConflictDialog(it.existing, Operations::answerConflict) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainBar(
    state: BrowserState,
    searching: Boolean,
    onMenu: () -> Unit,
    onSearchToggle: () -> Unit,
    onFilter: (String) -> Unit,
    onSearchDeep: () -> Unit,
    onOptions: (ListOptions) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onNewTab: () -> Unit,
    onNewFile: () -> Unit,
    onGoTo: () -> Unit,
    onToggleBookmark: () -> Unit,
    onRefresh: () -> Unit,
) {
    val tab = state.active
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val inSearchField = searching && tab.search == null
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, contentDescription = "Menu") } },
        title = {
            if (inSearchField) {
                OutlinedTextField(
                    value = tab.filter,
                    onValueChange = onFilter,
                    placeholder = { Text("Filter this folder") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchDeep() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(tabTitle(tab, state.root), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        actions = {
            if (inSearchField && tab.filter.isNotBlank()) {
                IconButton(onClick = onSearchDeep) {
                    Icon(Icons.Filled.TravelExplore, contentDescription = "Search subfolders too")
                }
            }
            IconButton(onClick = onSearchToggle) {
                Icon(
                    if (searching || tab.search != null) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = if (searching || tab.search != null) "Close search" else "Search",
                )
            }
            if (!inSearchField) {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort and view")
                }
            }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                for ((mode, label) in listOf(ViewMode.LIST to "List", ViewMode.COMPACT to "Compact", ViewMode.GRID to "Grid")) {
                    CheckItem(label, state.viewMode == mode) { onViewMode(mode); sortMenu = false }
                }
                HorizontalDivider()
                for ((key, label) in listOf(
                    SortKey.NAME to "By name", SortKey.SIZE to "By size", SortKey.DATE to "By date", SortKey.TYPE to "By type",
                )) {
                    CheckItem(label, state.options.sortKey == key) {
                        onOptions(state.options.copy(sortKey = key)); sortMenu = false
                    }
                }
                HorizontalDivider()
                CheckItem("Descending", state.options.descending) {
                    onOptions(state.options.copy(descending = !state.options.descending)); sortMenu = false
                }
                CheckItem("Folders first", state.options.foldersFirst) {
                    onOptions(state.options.copy(foldersFirst = !state.options.foldersFirst)); sortMenu = false
                }
                CheckItem("Show hidden files", state.options.showHidden) {
                    onOptions(state.options.copy(showHidden = !state.options.showHidden)); sortMenu = false
                }
            }
            IconButton(onClick = { moreMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                DropdownMenuItem(text = { Text("New tab") }, onClick = { moreMenu = false; onNewTab() })
                DropdownMenuItem(text = { Text("New file") }, onClick = { moreMenu = false; onNewFile() })
                DropdownMenuItem(text = { Text("Go to folder") }, onClick = { moreMenu = false; onGoTo() })
                DropdownMenuItem(
                    text = { Text(if (Paths.normalize(tab.path) in state.bookmarks) "Remove bookmark" else "Bookmark this folder") },
                    onClick = { moreMenu = false; onToggleBookmark() },
                )
                DropdownMenuItem(text = { Text("Refresh") }, onClick = { moreMenu = false; onRefresh() })
            }
        },
    )
}

private fun tabTitle(tab: TabState, root: String): String = when {
    tab.search != null -> "Search"
    Paths.normalize(tab.path) == Paths.normalize(root) -> "Internal storage"
    Paths.normalize(tab.path) == "/" -> "Device"
    else -> Paths.name(tab.path)
}

@Composable
private fun CheckItem(label: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        trailingIcon = { if (checked) Icon(Icons.Filled.Check, contentDescription = "On") },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    hasOtherPane: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onSendToOther: (move: Boolean) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Clear selection") } },
        title = { Text("$count selected", maxLines = 1) },
        actions = {
            IconButton(onClick = onCopy) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy") }
            IconButton(onClick = onCut) { Icon(Icons.Filled.ContentCut, contentDescription = "Move") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Select all") },
                    leadingIcon = { Icon(Icons.Filled.SelectAll, contentDescription = null) },
                    onClick = { menu = false; onSelectAll() },
                )
                if (count == 1) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                        onClick = { menu = false; onRename() },
                    )
                }
                if (hasOtherPane) {
                    DropdownMenuItem(text = { Text("Copy to other pane") }, onClick = { menu = false; onSendToOther(false) })
                    DropdownMenuItem(text = { Text("Move to other pane") }, onClick = { menu = false; onSendToOther(true) })
                }
            }
        },
    )
}

@Composable
private fun TabStrip(state: BrowserState, companionId: Long?, onFocus: (Long) -> Unit, onClose: (Long) -> Unit, onNew: () -> Unit) {
    val colors = LocalSkin.current.colors
    val shape = RoundedCornerShape(LocalSkin.current.skin.shape.button.coerceAtMost(16).dp)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (t in state.tabs) {
            val active = t.id == state.activeId
            val second = t.id == companionId
            Row(
                Modifier
                    .padding(end = 6.dp)
                    .clip(shape)
                    .background(if (active) colors.accent.copy(alpha = 0.2f) else Color.Transparent)
                    .border(1.dp, if (active || second) colors.accent else colors.line, shape)
                    .clickable { onFocus(t.id) }
                    .padding(start = 12.dp, end = if (state.tabs.size > 1) 2.dp else 12.dp)
                    .widthIn(max = 180.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tabTitle(t, state.root),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.text else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
                )
                if (state.tabs.size > 1) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close tab",
                        tint = colors.textSecondary,
                        modifier = Modifier.padding(start = 2.dp).clip(RoundedCornerShape(50)).clickable { onClose(t.id) }.padding(6.dp).size(16.dp),
                    )
                }
            }
        }
        IconButton(onClick = onNew) { Icon(Icons.Filled.Add, contentDescription = "New tab") }
    }
}

@Composable
private fun OperationStrip(op: RunningOperation, waiting: Int, onCancel: () -> Unit) {
    val p = op.progress
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (waiting > 0) "${op.title}  ·  $waiting more queued" else op.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p != null && p.currentName.isNotEmpty()) {
                    Text(
                        "${p.filesDone} of ${p.filesTotal}  ·  ${p.currentName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalSkin.current.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
        if (p == null || p.bytesTotal <= 0) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 12.dp))
        } else {
            LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth().padding(end = 12.dp))
        }
    }
}

@Composable
private fun PasteBar(clip: Clipboard, onPaste: () -> Unit, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(skinBarColor()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val n = clip.paths.size
        Text(
            "${if (clip.cut) "Move" else "Copy"} ${if (n == 1) "1 item" else "$n items"} here",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        TextButton(onClick = onCancel) { Text("Cancel") }
        TextButton(onClick = onPaste) {
            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Paste")
        }
    }
}
