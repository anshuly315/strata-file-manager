package app.strata.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.strata.skin.IconStyle
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.skin.skinCard
import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import app.strata.vfs.SortKey

private enum class NameDialog { NEW_FOLDER, NEW_FILE, RENAME }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(onOpenSkins: () -> Unit, vm: BrowserViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var nameDialog by remember { mutableStateOf<NameDialog?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }

    BackHandler(enabled = state.selecting || state.canGoUp || searching) {
        if (searching) {
            searching = false
            vm.setOptions(state.options.copy(filter = ""))
        } else {
            vm.goUp()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.dismissMessage()
        }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column(Modifier.background(skinBarColor())) {
                    if (state.selecting) {
                        SelectionBar(
                            count = state.selection.size,
                            onClose = vm::clearSelection,
                            onSelectAll = vm::selectAll,
                            onCopy = { vm.copySelection(cut = false) },
                            onCut = { vm.copySelection(cut = true) },
                            onRename = { nameDialog = NameDialog.RENAME },
                            onDelete = { confirmDelete = true },
                        )
                    } else {
                        MainBar(
                            state = state,
                            searching = searching,
                            onSearchToggle = {
                                searching = !searching
                                if (!searching) vm.setOptions(state.options.copy(filter = ""))
                            },
                            onUp = { vm.goUp() },
                            onOptions = vm::setOptions,
                            onNewFile = { nameDialog = NameDialog.NEW_FILE },
                            onOpenSkins = onOpenSkins,
                            onRefresh = vm::refresh,
                        )
                    }
                    Breadcrumbs(state.path, state.root, vm::open)
                    state.operation?.let { OperationStrip(it, vm::cancelOperation) }
                }
            },
            bottomBar = {
                state.clipboard?.let { clip ->
                    PasteBar(clip, onPaste = vm::paste, onCancel = vm::clearClipboard)
                }
            },
            floatingActionButton = {
                if (!state.selecting && state.clipboard == null) {
                    ExtendedFloatingActionButton(
                        onClick = { nameDialog = NameDialog.NEW_FOLDER },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text("New folder") },
                    )
                }
            },
        ) { padding ->
            FileList(
                state = state,
                padding = padding,
                onClick = { entry ->
                    when {
                        state.selecting -> vm.toggle(entry)
                        entry.isDirectory -> vm.open(entry.path)
                        else -> openWithOtherApp(context, entry)?.let(vm::showMessage)
                    }
                },
                onLongClick = vm::toggle,
            )
        }
    }

    when (nameDialog) {
        NameDialog.NEW_FOLDER -> NameInputDialog("New folder", "", "Create", { nameDialog = null }) {
            vm.createFolder(it); nameDialog = null
        }
        NameDialog.NEW_FILE -> NameInputDialog("New file", "", "Create", { nameDialog = null }) {
            vm.createFile(it); nameDialog = null
        }
        NameDialog.RENAME -> {
            val path = state.selection.firstOrNull()
            if (path == null) {
                nameDialog = null
            } else {
                NameInputDialog("Rename", Paths.name(path), "Rename", { nameDialog = null }) {
                    vm.rename(path, it); nameDialog = null
                }
            }
        }
        null -> Unit
    }

    if (confirmDelete) {
        val n = state.selection.size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (n == 1) "Delete 1 item?" else "Delete $n items?") },
            text = { Text("This removes them permanently. A recycle bin comes in the next milestone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteSelection() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    state.conflict?.let { ConflictDialog(it.existing, vm::answerConflict) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainBar(
    state: BrowserState,
    searching: Boolean,
    onSearchToggle: () -> Unit,
    onUp: () -> Unit,
    onOptions: (app.strata.vfs.ListOptions) -> Unit,
    onNewFile: () -> Unit,
    onOpenSkins: () -> Unit,
    onRefresh: () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (state.canGoUp) {
                IconButton(onClick = onUp) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up") }
            }
        },
        title = {
            if (searching) {
                OutlinedTextField(
                    value = state.options.filter,
                    onValueChange = { onOptions(state.options.copy(filter = it)) },
                    placeholder = { Text("Filter this folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    if (state.canGoUp) Paths.name(state.path) else "Internal storage",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            IconButton(onClick = onSearchToggle) {
                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, contentDescription = "Filter")
            }
            IconButton(onClick = { sortMenu = true }) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
            }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                for ((key, label) in listOf(
                    SortKey.NAME to "Name", SortKey.SIZE to "Size", SortKey.DATE to "Date", SortKey.TYPE to "Type",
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
                DropdownMenuItem(
                    text = { Text("Skins") },
                    leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    onClick = { moreMenu = false; onOpenSkins() },
                )
                DropdownMenuItem(text = { Text("New file") }, onClick = { moreMenu = false; onNewFile() })
                DropdownMenuItem(text = { Text("Refresh") }, onClick = { moreMenu = false; onRefresh() })
            }
        },
    )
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
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Clear selection") } },
        title = { Text("$count selected") },
        actions = {
            IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, contentDescription = "Select all") }
            IconButton(onClick = onCopy) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy") }
            IconButton(onClick = onCut) { Icon(Icons.Filled.ContentCut, contentDescription = "Move") }
            if (count == 1) {
                IconButton(onClick = onRename) { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename") }
            }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
        },
    )
}

@Composable
private fun Breadcrumbs(path: String, root: String, onOpen: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    val segments = remember(path, root) { Paths.segments(path, root) }
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.animateScrollTo(scroll.maxValue) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { i, (label, target) ->
            val last = i == segments.lastIndex
            Text(
                text = if (i == 0 && target == Paths.normalize(root)) "Internal storage" else label,
                style = MaterialTheme.typography.labelLarge,
                color = if (last) colors.accent else colors.textSecondary,
                fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpen(target) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
            if (!last) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun OperationStrip(op: RunningOperation, onCancel: () -> Unit) {
    val p = op.progress
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(op.title, style = MaterialTheme.typography.labelLarge)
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

@Composable
private fun FileList(
    state: BrowserState,
    padding: PaddingValues,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
) {
    val active = LocalSkin.current
    Box(Modifier.fillMaxSize().padding(padding)) {
        when {
            state.loading && state.entries.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            state.error != null -> Message(state.error, Modifier.align(Alignment.Center))
            state.entries.isEmpty() -> Message(
                if (state.options.filter.isNotBlank()) "Nothing here matches \"${state.options.filter}\"" else "This folder is empty",
                Modifier.align(Alignment.Center),
            )
            else -> {
                val cards = active.skin.layout.rowCards
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = if (cards) 12.dp else 0.dp, end = if (cards) 12.dp else 0.dp, top = 4.dp, bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (cards) 8.dp else 0.dp),
                ) {
                    items(state.entries, key = { it.path }) { entry ->
                        FileRow(entry, entry.path in state.selection, { onClick(entry) }, { onLongClick(entry) })
                        if (active.skin.layout.dividers && !cards) {
                            HorizontalDivider(color = active.colors.line.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(32.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = LocalSkin.current.colors.textSecondary,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(entry: FileEntry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val active = LocalSkin.current
    val colors = active.colors
    val layout = active.skin.layout
    val context = LocalContext.current
    val kind = remember(entry.path, entry.isDirectory) { entry.kind() }
    val details = remember(entry.path, entry.size, entry.lastModified) { entry.details(context) }
    val tint = kind.color(colors)
    val base = if (layout.rowCards) Modifier.fillMaxWidth().skinCard() else Modifier.fillMaxWidth()
    Row(
        base
            .background(if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = layout.rowHeight.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconBox = (layout.rowHeight - 24).coerceIn(28, 48).dp
        Box(
            Modifier
                .size(iconBox)
                .clip(RoundedCornerShape(active.skin.shape.thumbnail.dp))
                .background(
                    when {
                        selected -> colors.accent
                        layout.iconStyle == IconStyle.TONAL -> tint.copy(alpha = 0.16f)
                        layout.iconStyle == IconStyle.FILLED -> tint
                        else -> Color.Transparent
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (selected) Icons.Filled.Check else kind.icon(),
                contentDescription = null,
                tint = when {
                    selected -> colors.onAccent
                    layout.iconStyle == IconStyle.FILLED -> if (colors.isDark) Color.Black else Color.White
                    else -> tint
                },
                modifier = Modifier.size(if (layout.iconStyle == IconStyle.PLAIN) iconBox else iconBox * 0.58f),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NameInputDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Name") })
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank() && text != initial) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ConflictDialog(existing: FileEntry, onAnswer: (ConflictChoice, Boolean) -> Unit) {
    var forAll by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onAnswer(ConflictChoice.SKIP, false) },
        title = { Text("${existing.name} already exists") },
        text = {
            Column {
                Text("Choose what to do with the ${if (existing.isDirectory) "folder" else "file"} that is already here.")
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { forAll = !forAll },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = forAll, onCheckedChange = { forAll = it })
                    Text("Do this for all conflicts")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { onAnswer(ConflictChoice.SKIP, forAll) }) { Text("Skip") }
                    TextButton(onClick = { onAnswer(ConflictChoice.KEEP_BOTH, forAll) }) { Text("Keep both") }
                    TextButton(onClick = { onAnswer(ConflictChoice.REPLACE, forAll) }) {
                        Text(if (existing.isDirectory) "Merge" else "Replace")
                    }
                }
            }
        },
        confirmButton = {},
    )
}
