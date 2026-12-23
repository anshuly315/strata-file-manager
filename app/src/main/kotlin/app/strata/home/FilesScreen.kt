package app.strata.home

import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import app.strata.motion.MovingDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.browser.BrowserViewModel
import app.strata.browser.openWithOtherApp
import app.strata.motion.AnimatedText
import app.strata.motion.LoadingRows
import app.strata.motion.LocalMotion
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.Joined
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.skin.skinCard
import app.strata.vfs.Category
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import app.strata.vfs.TypeGroups
import kotlinx.coroutines.launch

private enum class FileSort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), LARGEST("Largest first"), SMALLEST("Smallest first"), NAME("Name"), TYPE("Type")
}

/** One titled run of files in the list. */
private class Section(val id: String, val title: String?, val note: String?, val files: List<FileEntry>)

private const val LARGEST_SHOWN = 30

/** A flat list of files from all over the storage: one kind of file, the recent files, or the cleanup lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    view: FilesView,
    vm: HomeViewModel,
    onBack: () -> Unit,
    onShowInFolder: (String) -> Unit,
    /** Opens a file in one of Strata's own screens. False if it belongs to another app. */
    onOpenFile: (FileEntry) -> Boolean,
    /** Opens Installed apps at the unused ones; null leaves the card out. */
    onOpenUnusedApps: (() -> Unit)? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val operation by Operations.running.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val cleanup = view == FilesView.CLEANUP
    // Clean up starts with the biggest first: that is where space is won back.
    var sort by rememberSaveable { mutableStateOf(if (view == FilesView.CLEANUP) FileSort.LARGEST else FileSort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf(false) }
    // The kind picked within the category (PDF, Word… or ZIP, RAR…); null shows them all.
    var type by rememberSaveable { mutableStateOf<String?>(null) }

    val scan = state.scan
    val types = remember(view, scan) {
        val category = view.category
        if (category == null || scan == null) emptyList() else TypeGroups.groups(category, scan.byCategory[category].orEmpty())
    }
    // A kind that has gone (its last file deleted) falls back to all.
    val shownType = type?.takeIf { picked -> types.any { it.label == picked } }
    // APK files whose app is installed at that version or newer: those are safe to delete. Read from
    // each package's own manifest, off the main thread.
    val installedApks by androidx.compose.runtime.produceState(emptySet<String>(), scan, cleanup) {
        if (!cleanup || scan == null) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val pm = context.packageManager
            scan.byCategory[Category.APPS].orEmpty().filter { it.extension.equals("apk", true) }.filter { apk ->
                runCatching {
                    val file = pm.getPackageArchiveInfo(apk.path, 0) ?: return@runCatching false
                    val have = pm.getPackageInfo(file.packageName, 0)
                    androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(have) >= androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(file)
                }.getOrDefault(false)
            }.map { it.path }.toSet()
        }
    }
    val sections = remember(view, scan, state.duplicates, sort, shownType, types, installedApks) {
        if (scan == null) {
            emptyList<Section>()
        } else if (cleanup) {
            listOf(
                Section("largest", "Largest files", null, sortFiles(scan.largest.take(LARGEST_SHOWN), sort)),
                Section("old", "Old downloads", "In Download and not changed for 90 days", sortFiles(scan.oldDownloads, sort)),
                Section(
                    "installedApks", "Apps already installed", "This version or a newer one is on the phone, so these files can go",
                    sortFiles(scan.byCategory[Category.APPS].orEmpty().filter { it.path in installedApks }, sort),
                ),
                Section(
                    "apks", "Installation files", "Apps not on this phone, or newer than the version installed",
                    sortFiles(scan.byCategory[Category.APPS].orEmpty().filter { it.path !in installedApks }, sort),
                ),
                Section("leftovers", "Leftovers", "Empty files, unfinished downloads and temporary files", sortFiles(scan.leftovers, sort)),
                Section("empty", "Empty folders", "Folders with nothing in them", sortFiles(scan.emptyFolders, sort)),
            ).filter { it.files.isNotEmpty() } + state.duplicates.orEmpty().mapIndexed { i, copies ->
                Section(
                    "copies$i",
                    "${copies.size} copies",
                    "${app.strata.settings.Sizes.short(context, copies.first().size)} each. The oldest is listed first.",
                    copies,
                )
            }
        } else {
            val category = view.category
            val everything = category?.let { scan.byCategory[it].orEmpty() } ?: scan.recent
            val files = if (category != null && shownType != null) TypeGroups.filter(category, everything, types, shownType) else everything
            listOf(Section("all", null, null, if (sort == FileSort.NEWEST) files else sortFiles(files, sort)))
        }
    }
    // What is still there after a delete or a new scan.
    val known = remember(sections) { sections.flatMap { it.files }.associateBy { it.path } }
    val chosen = remember(selection, known) { selection.mapNotNull { known[it] } }
    val chosenBytes = chosen.sumOf { it.size }

    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }
    DisposableEffect(Unit) {
        vm.setVisible(true)
        onDispose { vm.setVisible(false) }
    }
    val undoContext = LocalContext.current
    LaunchedEffect(Unit) { Operations.finished.collect { app.strata.ops.sayDone(undoContext, snackbar, it) } }

    fun toggle(file: FileEntry) {
        selection = if (file.path in selection) selection - file.path else selection + file.path
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = skinTopBarColors(),
                        navigationIcon = {
                            if (selection.isEmpty()) {
                                IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                            } else {
                                IconButton(onClick = { selection = emptySet() }) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Clear selection") }
                            }
                        },
                        title = { AnimatedText(barTitle(if (selection.isEmpty()) view.title else "${chosen.size} selected")) },
                        actions = {
                            if (view != FilesView.RECENT && selection.isEmpty()) {
                                IconButton(onClick = { sortMenu = true }) { PackIcon(IconRole.SORT, Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort") }
                                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    for (option in FileSort.entries) {
                                        DropdownMenuItem(
                                            text = { Text(option.label, fontWeight = if (option == sort) FontWeight.SemiBold else FontWeight.Normal) },
                                            onClick = { sort = option; sortMenu = false },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    if (state.scanning || operation != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = Color.Transparent)
                    }
                    // The kinds inside the category, to narrow a long list: All, PDF, Word… each with its count.
                    if (types.size > 1 && selection.isEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val chipColors = FilterChipDefaults.filterChipColors(
                                labelColor = colors.textSecondary,
                                selectedContainerColor = colors.accent.copy(alpha = 0.22f),
                                selectedLabelColor = colors.text,
                            )
                            FilterChip(
                                selected = shownType == null,
                                onClick = { type = null },
                                label = { Text("All  ${types.sumOf { it.count }}") },
                                shape = RoundedCornerShape(50),
                                colors = chipColors,
                            )
                            for (group in types) {
                                FilterChip(
                                    selected = shownType == group.label,
                                    onClick = { type = if (shownType == group.label) null else group.label },
                                    label = { Text("${group.label}  ${group.count}") },
                                    shape = RoundedCornerShape(50),
                                    colors = chipColors,
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(selection.isNotEmpty(), enter = expandVertically(), exit = shrinkVertically()) {
                    Row(
                        Modifier.fillMaxWidth().skinCard(0.dp).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Frees ${app.strata.settings.Sizes.short(context, chosenBytes)}",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = { confirm = true }) { Text("Delete ${chosen.size}") }
                    }
                }
            },
        ) { padding ->
            if (scan == null) {
                LoadingRows(Modifier.fillMaxSize().padding(padding))
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    // Rows of one section are joined into one rounded list; titles bring their own room.
                    verticalArrangement = Arrangement.spacedBy(Joined.Gap),
                ) {
                    if (sections.all { it.files.isEmpty() } && !cleanup) {
                        item(key = "empty") {
                            Text("Nothing here yet.", color = colors.textSecondary, modifier = Modifier.padding(top = 24.dp))
                        }
                    }
                    for (section in sections) {
                        if (section.title != null) {
                            item(key = "title:${section.id}") {
                                Column(Modifier.padding(top = 14.dp, bottom = 6.dp)) {
                                    Text(
                                        "${section.title}  ·  ${app.strata.settings.Sizes.short(context, section.files.sumOf { it.size })}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    section.note?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                        items(section.files.size, key = { "${section.id}:${section.files[it].path}" }) { index ->
                            val file = section.files[index]
                            HomeFileRow(
                                entry = file,
                                selected = file.path in selection,
                                showFolder = true,
                                join = Joined.shape(index, section.files.size, LocalSkin.current.skin.shape.card),
                                modifier = Modifier.animateItem(),
                                onLongClick = { toggle(file) },
                                trailing = {
                                    IconButton(onClick = { onShowInFolder(Paths.parent(file.path) ?: "/") }) {
                                        Icon(Icons.Filled.FolderOpen, contentDescription = "Show in folder", tint = colors.textSecondary)
                                    }
                                },
                                onClick = {
                                    // In cleanup a tap picks the file; elsewhere it opens it, unless picking has started.
                                    if (cleanup || selection.isNotEmpty()) {
                                        toggle(file)
                                    } else if (!onOpenFile(file)) {
                                        openWithOtherApp(context, file)?.let { problem -> scope.launch { snackbar.showSnackbar(problem) } }
                                    }
                                },
                            )
                        }
                    }
                    if (cleanup && onOpenUnusedApps != null) {
                        item(key = "unusedApps") {
                            Column(Modifier.fillMaxWidth().padding(top = 8.dp).skinCard().padding(16.dp)) {
                                Text("Unused apps and app caches", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Apps not opened for ${app.strata.tools.AppUses.UNUSED_DAYS} days, and what every app keeps in its cache.",
                                    style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp),
                                )
                                FilledTonalButton(onClick = onOpenUnusedApps, modifier = Modifier.padding(top = 12.dp)) { Text("Look at apps") }
                            }
                        }
                    }
                    if (cleanup) {
                        item(key = "duplicates") {
                            DuplicatesCard(
                                state = state,
                                onFind = vm::findDuplicates,
                                onCancel = vm::cancelDuplicates,
                                onSelectExtras = {
                                    // Keep the oldest of each group and pick the rest.
                                    selection = selection + state.duplicates.orEmpty().flatMap { it.drop(1) }.map { it.path }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirm) {
        val toBin = vm.usesTrash
        MovingDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (chosen.size == 1) "Delete 1 file?" else "Delete ${chosen.size} files?") },
            text = {
                Text(
                    if (toBin) {
                        app.strata.settings.AppSettings.binWords("They move to the recycle bin and stay there") + ". " +
                            "Files on an SD card or USB drive can't go to the bin and are deleted for good."
                    } else {
                        "The recycle bin is switched off, so they are deleted for good."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.delete(chosen)
                    selection = emptySet()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** Finding copies reads a lot of data, so it waits for a tap and shows how far it has got. */
@Composable
private fun DuplicatesCard(state: HomeState, onFind: () -> Unit, onCancel: () -> Unit, onSelectExtras: () -> Unit) {
    val colors = LocalSkin.current.colors
    val motion = LocalMotion.current
    val context = LocalContext.current
    val progress by animateFloatAsState(state.duplicateProgress, motion.effect<Float>(300), label = "duplicates")
    val found = state.duplicates
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).skinCard().padding(16.dp)) {
        Text("Duplicate files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            when {
                state.findingDuplicates -> "Comparing files. Large videos take a while."
                found == null -> "Strata compares the contents of files that have the same size, so only true copies are listed."
                found.isEmpty() -> "No duplicate files found."
                else -> {
                    val extra = found.sumOf { group -> group.drop(1).sumOf { it.size } }
                    "${found.size} sets of copies, listed above. Removing the extras frees ${app.strata.settings.Sizes.short(context, extra)}."
                }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (state.findingDuplicates) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), color = colors.progress, trackColor = colors.progressTrack)
            TextButton(onClick = onCancel, modifier = Modifier.padding(top = 4.dp)) { Text("Stop") }
        } else {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onFind) { Text(if (found == null) "Find duplicates" else "Look again") }
                if (!found.isNullOrEmpty()) {
                    TextButton(onClick = onSelectExtras, modifier = Modifier.padding(start = 8.dp)) { Text("Select the extras") }
                }
            }
        }
    }
}

/** [files] in the chosen order. */
private fun sortFiles(files: List<FileEntry>, sort: FileSort): List<FileEntry> = when (sort) {
    FileSort.NEWEST -> files.sortedByDescending { it.lastModified }
    FileSort.OLDEST -> files.sortedBy { it.lastModified }
    FileSort.LARGEST -> files.sortedByDescending { it.size }
    FileSort.SMALLEST -> files.sortedBy { it.size }
    FileSort.NAME -> files.sortedBy { it.name.lowercase() }
    FileSort.TYPE -> files.sortedWith(compareBy({ it.extension.lowercase() }, { it.name.lowercase() }))
}
