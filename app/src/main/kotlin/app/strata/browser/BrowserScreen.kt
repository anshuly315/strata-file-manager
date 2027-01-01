package app.strata.browser

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import app.strata.feel.ChoiceChip
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Link
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.foundation.verticalScroll
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.skin.Corner
import app.strata.skin.FolderLookPicker
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.platform.LocalViewConfiguration
import app.strata.motion.PressFeel
import app.strata.skin.pillShape
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import app.strata.feel.CarryState
import app.strata.feel.CarryStep
import app.strata.feel.DropSpot
import app.strata.feel.LocalCarry
import app.strata.feel.dropZone
import kotlinx.coroutines.delay
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.tools.PropertiesDialog
import app.strata.vfs.Archives
import app.strata.vfs.FileParts
import app.strata.vfs.AesCrypt
import app.strata.tools.BatchRenameDialog
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.shape.CircleShape
import app.strata.skin.barTextButtonColors
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import app.strata.skin.Part
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Terminal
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
import androidx.compose.material.icons.filled.Palette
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
import app.strata.motion.ProgressLine
import app.strata.ui.PaneChoice
import app.strata.ui.WindowClass
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import app.strata.ui.behindPanel
import app.strata.ui.deafWhileMoving
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import app.strata.motion.MovingDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.ViewMode
import app.strata.GRID_FILLS
import app.strata.LIST_SCALES
import app.strata.elevated.Elevated
import app.strata.elevated.RoutingFileSystem
import app.strata.glass.GlassHost
import app.strata.glass.GlassOrSurface
import app.strata.glass.SlidingTabPill
import app.strata.glass.glass
import app.strata.glass.glassActive
import app.strata.glass.glassSource
import app.strata.glass.rememberTabPillState
import app.strata.glass.tabPillOrigin
import app.strata.glass.tabPillSlot
import app.strata.motion.AnimatedText
import app.strata.motion.BackSwipe
import app.strata.net.Net
import app.strata.motion.LocalMotion
import app.strata.motion.barSwitch
import app.strata.motion.fadeSwitch
import app.strata.motion.rememberPressFeel
import app.strata.motion.squeeze
import app.strata.ops.Operations
import app.strata.ops.RunningOperation
import app.strata.skin.ColourDots
import app.strata.skin.FolderColourChoices
import app.strata.skin.LocalFolderColors
import app.strata.skin.LocalSkin
import app.strata.skin.softRaised
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.vfs.FileEntry
import app.strata.feel.LocalHaptics
import app.strata.feel.LocalFeel
import app.strata.feel.SwipeChoice
import app.strata.vfs.ListOptions
import app.strata.vfs.Paths
import app.strata.vfs.SortKey
import kotlinx.coroutines.launch

private enum class NameDialog { NEW_FOLDER, NEW_FILE, RENAME, GO_TO, COMPRESS, SELECT, WORKSPACE, SMART }

@Composable
fun BrowserScreen(
    vm: BrowserViewModel,
    onOpenHome: () -> Unit,
    onOpenSkins: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTransfers: () -> Unit = {},
    onOpenElevated: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenFeel: () -> Unit,
    /** Opens a file in one of Strata's own screens. False if it belongs to another app. */
    onOpenBuiltIn: (FileEntry) -> Boolean,
    onEditAsText: (FileEntry) -> Unit,
    /** Opens an archive, or an app package, in the archive browser. */
    onBrowseInside: (FileEntry) -> Unit = {},
    onOpenApps: () -> Unit = {},
    /** Plays a file in the built-in player, whatever its ending. */
    onPlayVideo: (FileEntry) -> Unit = {},
    onOpenTool: (app.strata.tools.BuiltIn, FileEntry) -> Unit = { _, _ -> },
    onCompare: (FileEntry, FileEntry) -> Unit = { _, _ -> },
    /** Opens the storage analyser on a folder. */
    onAnalyze: (String) -> Unit = {},
    /** Opens the vault to move these paths in. With none, just opens it. */
    onOpenVault: (List<String>) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val elevated by Elevated.state.collectAsStateWithLifecycle()
    val operation by Operations.running.collectAsStateWithLifecycle()
    val activeOps by Operations.active.collectAsStateWithLifecycle()
    val pending by Operations.pending.collectAsStateWithLifecycle()
    val conflict by Operations.conflict.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var nameDialog by remember { mutableStateOf<NameDialog?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var colourFolders by remember { mutableStateOf<List<String>?>(null) }
    var batchRename by remember { mutableStateOf(false) }
    var searchOptions by remember { mutableStateOf(false) }
    // Password, split and shred questions for what is selected.
    var askLock by remember { mutableStateOf(false) }
    var askOpenLocked by remember { mutableStateOf(false) }
    var tappedLocked by remember { mutableStateOf<FileEntry?>(null) }
    val castContext = androidx.compose.ui.platform.LocalContext.current
    var askLockFor by remember { mutableStateOf(false) }
    var askSplit by remember { mutableStateOf<FileEntry?>(null) }
    var askJoinPdfs by remember { mutableStateOf<List<FileEntry>?>(null) }
    var askSync by remember { mutableStateOf(false) }
    var askShred by remember { mutableStateOf(false) }
    var askOpenAs by remember { mutableStateOf<FileEntry?>(null) }
    var askResize by remember { mutableStateOf(0) }
    var askTags by remember { mutableStateOf(false) }
    var askDate by remember { mutableStateOf<Long?>(null) }
    var quickLook by remember { mutableStateOf<FileEntry?>(null) }
    /** How many files are selected for Organise; 0 means the whole folder; null when the question isn't up. */
    var askOrganise by remember { mutableStateOf<Int?>(null) }
    var songTags by remember { mutableStateOf<List<String>?>(null) }
    var toPlaylist by remember { mutableStateOf<List<String>?>(null) }
    var sendLink by remember { mutableStateOf<List<String>?>(null) }
    var localSend by remember { mutableStateOf<List<String>?>(null) }
    var askHideNames by remember { mutableStateOf(false) }
    // Files carried by a finger, and the folder they were let go on, waiting for "move or copy".
    val carry = remember { CarryState() }
    var askDrop by remember { mutableStateOf<Pair<List<String>, DropSpot.Folder>?>(null) }
    val view = LocalView.current
    var properties by remember { mutableStateOf<List<FileEntry>?>(null) }
    val folderColors = LocalFolderColors.current
    var searching by remember { mutableStateOf(false) }
    val tab = state.active
    val motion = LocalMotion.current
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    // True while the delete question on screen came from a swipe, which picked the file only for that question.
    var swipedAway by remember { mutableStateOf(false) }

    // A finished copy, move or delete is felt as well as read.
    LaunchedEffect(haptics) {
        Operations.finished.collect { text -> if (" failed" in text) haptics.reject() else haptics.confirm() }
    }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    // Internal storage, the list of network connections and the top of each cloud or server are where the
    // browser starts, so Back leaves from there (to Home).
    // The grid keeps one number of columns upright and another on its side.
    val onSide = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val atStart = Paths.normalize(tab.path).let { it == Paths.normalize(state.root) || it == Net.ROOT || (Paths.parent(it) == Net.ROOT && !app.strata.net.Unlocked.has(it)) } && !vm.backByHistory(tab)
    // A swipe back to a folder that is still in memory shows that folder behind this one.
    val peek = remember { app.strata.motion.BackPeek<PanePage>() }
    var behind by remember { mutableStateOf<TabState?>(null) }
    BackSwipe(peek, { if (searching) null else vm.behind()?.also { behind = it }?.page }, enabled = !drawer.isOpen && (searching || tab.selecting || tab.search != null || !atStart)) {
        if (searching && !tab.selecting && tab.search == null) {
            searching = false
            vm.setFilter("")
        } else {
            vm.back()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { text ->
            val undo = state.messageUndo
            vm.dismissMessage()
            scope.launch {
                val result = snackbar.showSnackbar(text, actionLabel = if (undo != null) "Undo" else null, duration = androidx.compose.material3.SnackbarDuration.Long.takeIf { undo != null } ?: androidx.compose.material3.SnackbarDuration.Short)
                if (undo != null && result == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.undo(undo)
            }
        }
    }

    val onShortcut by androidx.compose.runtime.rememberUpdatedState<(Shortcut) -> Boolean> { shortcut ->
        val picked = tab.selection
        // What was found inside an archive isn't a file of its own to copy or delete.
        val loose = picked.isNotEmpty() && picked.none { Archives.splitInside(it) != null }
        when (shortcut) {
            Shortcut.COPY, Shortcut.CUT -> loose.also { if (it) vm.copySelection(cut = shortcut == Shortcut.CUT) }
            Shortcut.PASTE -> (state.clipboard != null).also { if (it) vm.paste() }
            Shortcut.UNDO -> {
                // Changes are remembered for long, but a key press should not take back something from last week.
                val last = app.strata.ops.ChangeLog.changes.value.firstOrNull { !it.undone && System.currentTimeMillis() - it.at in 0..15 * 60_000L }
                if (last != null) vm.undo(last) else vm.showMessage("Nothing changed in the last 15 minutes")
                true
            }
            Shortcut.SELECT_ALL -> { vm.selectAll(); true }
            Shortcut.RENAME -> loose.also { if (it) { if (picked.size == 1) nameDialog = NameDialog.RENAME else batchRename = true } }
            Shortcut.DELETE -> loose.also { if (it) confirmDelete = true }
            Shortcut.PROPERTIES -> tab.shown.filter { it.path in picked }.let { if (it.isNotEmpty()) properties = it; it.isNotEmpty() }
            Shortcut.NEW_FOLDER -> { nameDialog = NameDialog.NEW_FOLDER; true }
            Shortcut.SEARCH -> { searching = true; true }
            Shortcut.GO_TO -> { nameDialog = NameDialog.GO_TO; true }
            Shortcut.HIDDEN -> { vm.setOptions(state.options.copy(showHidden = !state.options.showHidden)); true }
            Shortcut.REFRESH -> { vm.refresh(); true }
            Shortcut.UP -> { vm.up(); true }
            Shortcut.BACK -> { vm.historyBack(); true }
            Shortcut.FORWARD -> { vm.historyForward(); true }
            Shortcut.NEW_TAB -> { vm.newTab(); true }
            Shortcut.CLOSE_TAB -> (state.tabs.size > 1).also { if (it) vm.closeTab(tab.id) }
            Shortcut.REOPEN_TAB -> { vm.reopenTab(); true }
            Shortcut.NEXT_TAB -> { vm.focus(state.tabs[(state.tabs.indexOfFirst { it.id == tab.id } + 1) % state.tabs.size].id); true }
            Shortcut.LEAVE -> tab.selecting.also { if (it) vm.clearSelection() }
        }
    }
    DisposableEffect(Unit) {
        val answer: (Shortcut) -> Boolean = { onShortcut(it) }
        Shortcuts.answer = answer
        onDispose { if (Shortcuts.answer === answer) Shortcuts.answer = null }
    }

    val onItemClick: (TabState, FileEntry) -> Unit = { t, entry ->
        vm.focus(t.id)
        when {
            // A file or folder found inside an archive opens the archive at that place.
            Archives.splitInside(entry.path) != null -> {
                val (archive, inner) = Archives.splitInside(entry.path)!!
                app.strata.tools.ArchiveStart.at(archive, if (entry.isDirectory) inner else Paths.parent(inner) ?: "/")
                onOpenBuiltIn(FileEntry(archive, Paths.name(archive), false, 0, 0))
            }
            t.selecting && t.id == state.activeId -> vm.toggle(entry)
            entry.isDirectory -> { searching = false; vm.open(entry.path, t.id) }
            // A locked file is no use to other apps, so a tap offers to unlock it.
            AesCrypt.isLocked(entry.name) || app.strata.net.Age.isLocked(entry.name) -> tappedLocked = entry
            else -> if (!onOpenBuiltIn(entry)) vm.openFile(entry)
        }
    }
    val onItemLongClick: (TabState, FileEntry) -> Unit = longClick@{ t, entry ->
        // What was found inside an archive isn't a file of its own to copy or delete.
        if (Archives.splitInside(entry.path) != null) return@longClick
        if (t.id != state.activeId) {
            vm.clearSelection()
            vm.focus(t.id)
        }
        vm.toggle(entry)
    }

    // Files or text let go on a pane from another app beside Strata.
    val receiveDrop: (Long, DragAndDropEvent) -> Boolean = { tabId, event ->
        val drag = event.toAndroidDragEvent()
        val clip = drag.clipData
        if (clip == null || clip.itemCount == 0) {
            false
        } else {
            val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            val text = if (uris.isEmpty()) {
                (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text?.toString() }.joinToString("\n").ifEmpty { null }
            } else {
                null
            }
            if (uris.isEmpty() && text == null) {
                false
            } else {
                // The right to read what another app offers lasts until it is given back.
                val rights = context.findActivity()?.requestDragAndDropPermissions(drag)
                haptics.confirm()
                vm.receiveFromApp(tabId, uris, text) { rights?.release() }
                true
            }
        }
    }

    val onCarry: (TabState, CarryStep, Offset, Set<String>) -> Unit = { t, step, point, picked ->
        when (step) {
            CarryStep.START -> {
                // In the order they are shown, so a move keeps them together the same way.
                carry.begin(t.shown.map { it.path }.filter { it in picked }.ifEmpty { picked.toList() }, t.path, t.id, point)
            }
            CarryStep.MOVE -> carry.move(point)
            CarryStep.END -> {
                val (paths, spot) = carry.end()
                when (spot) {
                    is DropSpot.Folder -> { haptics.confirm(); askDrop = paths to spot }
                    DropSpot.Bin -> { vm.setSelection(t.id, paths.toSet()); confirmDelete = true }
                    DropSpot.Share -> { vm.setSelection(t.id, paths.toSet()); vm.shareSelection() }
                    DropSpot.OtherApps, null -> Unit
                }
            }
        }
    }
    // A tick each time the files are over somewhere new they can go.
    LaunchedEffect(carry.spot) { if (carry.spot != null) haptics.tick() }
    // Resting on a folder in the other pane, or on a step of its path, opens it there, so files can go deeper.
    // Beside another app, resting on its target hands the files over to it.
    LaunchedEffect(carry.spot) {
        when (val spot = carry.spot) {
            is DropSpot.Folder -> if (spot.opensOnHover && spot.tabId != null && spot.tabId != carry.fromTab) {
                delay(900)
                haptics.threshold()
                vm.open(spot.path, spot.tabId)
            }
            DropSpot.OtherApps -> {
                delay(350)
                val files = carry.paths.filter { !Operations.fs.needsCopyToOpen(it) && java.io.File(it).isFile }
                val error = handToOtherApps(view, files)
                if (error == null) {
                    carry.cancel()
                    vm.clearSelection()
                } else {
                    vm.showMessage(error)
                }
            }
            else -> Unit
        }
    }

    val onItemSwipe: (TabState, FileEntry, SwipeChoice) -> Unit = { t, entry, choice ->
        vm.focus(t.id)
        when (choice) {
            SwipeChoice.NONE -> Unit
            SwipeChoice.SELECT ->
                vm.setSelection(t.id, if (entry.path in t.selection) t.selection - entry.path else t.selection + entry.path)
            SwipeChoice.PROPERTIES -> properties = listOf(entry)
            SwipeChoice.OPEN_WITH -> if (entry.isDirectory) vm.newTab(entry.path) else vm.openFile(entry)
            SwipeChoice.SHARE -> {
                vm.setSelection(t.id, setOf(entry.path))
                vm.shareSelection()
            }
            SwipeChoice.COPY, SwipeChoice.CUT -> {
                vm.setSelection(t.id, setOf(entry.path))
                vm.copySelection(cut = choice == SwipeChoice.CUT)
            }
            SwipeChoice.DELETE -> {
                // A swipe is quick to make by accident, so deleting always asks first.
                vm.setSelection(t.id, setOf(entry.path))
                swipedAway = true
                confirmDelete = true
            }
            SwipeChoice.RENAME, SwipeChoice.TAGS -> {
                vm.setSelection(t.id, setOf(entry.path))
                swipedAway = true
                if (choice == SwipeChoice.TAGS) askTags = true else nameDialog = NameDialog.RENAME
            }
            SwipeChoice.FAVOURITE, SwipeChoice.PIN -> {
                vm.setSelection(t.id, setOf(entry.path))
                if (choice == SwipeChoice.PIN) vm.togglePinned() else vm.toggleFavourites()
            }
        }
    }

    val configuration = LocalConfiguration.current
    var panelPinned by rememberSaveable { mutableStateOf(true) }
    // Not on a foldable that is bent (or has a gap at its hinge): the panes then split at the fold and a panel would
    // push them off it, or sit across it.
    val bookFold = app.strata.ui.rememberFold()?.let { it.halfOpen || it.separating } == true
    // The menu button: on a wide window it hides or brings back the pinned panel, elsewhere it slides the panel in.
    fun openPanel() {
        if (configuration.screenWidthDp >= 840 && !bookFold) panelPinned = !panelPinned else scope.launch { drawer.open() }
    }
    LaunchedEffect(configuration.screenWidthDp >= 840 && panelPinned && !bookFold) { if (configuration.screenWidthDp >= 840 && panelPinned && !bookFold) drawer.snapTo(DrawerValue.Closed) }
    val besideOtherApp = remember(configuration) { context.findActivity()?.isInMultiWindowMode == true }
    CompositionLocalProvider(LocalCarry provides carry, LocalTags provides state.tags, LocalPinned provides state.options.pinned, LocalSaveSearch provides { nameDialog = NameDialog.SMART }) {
    Box(Modifier.fillMaxSize()) {
    // On a tablet or a wide window the side panel stays open at the left, as in Files apps on large screens;
    // the menu button hides and shows it. Narrower windows keep it sliding over the files.
        val pinned = configuration.screenWidthDp >= 840 && panelPinned && !bookFold
    val drawerSheet: @Composable () -> Unit = {
            BrowserDrawer(
                state = state,
                modifier = Modifier.deafWhileMoving(drawer),
                onOpen = { path -> scope.launch { drawer.close() }; searching = false; vm.open(path) },
                onToggleBookmark = vm::toggleBookmark,
                onOpenHome = { scope.launch { drawer.close() }; onOpenHome() },
                onOpenTrash = { scope.launch { drawer.close() }; onOpenTrash() },
                onOpenTransfers = { scope.launch { drawer.close() }; onOpenTransfers() },
                onOpenSkins = { scope.launch { drawer.close() }; onOpenSkins() },
                onOpenElevated = { scope.launch { drawer.close() }; onOpenElevated() },
                onOpenNetwork = { scope.launch { drawer.close() }; onOpenNetwork() },
                onOpenFeel = { scope.launch { drawer.close() }; onOpenFeel() },
                onOpenApps = { scope.launch { drawer.close() }; onOpenApps() },
                onShowFavourites = { scope.launch { drawer.close() }; searching = false; vm.showFavourites() },
                onOpenWorkspace = { name -> scope.launch { drawer.close() }; searching = false; haptics.confirm(); vm.openWorkspace(name) },
                onOpenSmart = { name -> scope.launch { drawer.close() }; searching = false; haptics.confirm(); vm.openSmart(name) },
                onDeleteSmart = vm::deleteSmart,
                onDeleteWorkspace = vm::deleteWorkspace,
                onMoveBookmark = vm::moveBookmark,
                onShowTag = { colour -> scope.launch { drawer.close() }; searching = false; vm.showTag(colour) },
                onSaveWorkspace = { scope.launch { drawer.close() }; nameDialog = NameDialog.WORKSPACE },
                onAnalyze = { scope.launch { drawer.close() }; onAnalyze(state.root) },
                onOpenVault = { scope.launch { drawer.close() }; onOpenVault(emptyList()) },
                elevatedOn = elevated.connected,
                onUseTrash = vm::setUseTrash,
                onPanes = vm::setPanes,
            )
        }
    ModalNavigationDrawer(
        drawerState = drawer,
        // A swipe to the right on a file row belongs to the row, so the drawer opens from its button
        // (and still closes with a swipe). With no right swipe set, it can be pulled open as before.
        gesturesEnabled = !pinned && (drawer.isOpen || LocalFeel.current.swipeRight == SwipeChoice.NONE),
        // While pinned the sliding drawer holds only empty room of a panel's width: with nothing in it, it would not
        // know where "closed" is and would show itself when the panel is unpinned.
        drawerContent = { if (!pinned) drawerSheet() else Spacer(Modifier.width(app.strata.ui.panelWidth + 4.dp).fillMaxHeight()) },
    ) {
        // A plain Box, not a Row: the screen's AnimatedVisibility calls must not pick up a RowScope.
        Box(Modifier.fillMaxSize()) {
            if (pinned) {
                Box(Modifier.width(app.strata.ui.panelWidth + 4.dp).fillMaxHeight()) { drawerSheet() }
            }
            Box(Modifier.fillMaxSize().padding(start = if (pinned) app.strata.ui.panelWidth + 4.dp else 0.dp).then(if (pinned) Modifier else Modifier.behindPanel(drawer))) {
                SkinBackdrop {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val window = WindowClass.of(maxWidth)
                        val fold = app.strata.ui.rememberFold()
                        // Bent like a laptop, a foldable always gets a pane on each half unless panes are turned off.
                        val wide = state.panes.twoPanes(window) || (fold?.tabletop == true && state.panes != app.strata.ui.PaneChoice.NEVER)
                        // Two panes in a narrow window sit one above the other: side by side, names would not fit.
                        // A foldable bent like a laptop shows one pane above the fold and one below it.
                        val stacked = wide && ((window == WindowClass.COMPACT && maxHeight >= 480.dp) || fold?.tabletop == true)
                        LaunchedEffect(wide, state.tabs.size) { if (wide) vm.ensureCompanion() }
                        val companion = if (wide) state.tabs.firstOrNull { it.id == state.companionId && it.id != state.activeId } else null

                        // The floating bar slides away while the files scroll down and comes back at the first scroll up.
                        val floating = app.strata.settings.AppSettings.floatingBar
                        val docked = app.strata.settings.AppSettings.bottomToolbar
                        val topHides = app.strata.settings.Customise.topBarHides
                        val tabsBelow = app.strata.settings.Customise.tabsAtBottom
                        val titleBelow = app.strata.settings.Customise.titleAtBottom
                        if (titleBelow) app.strata.skin.ClockOver(app.strata.skin.UnderClock.PAGE)
                        else if (glassActive()) app.strata.skin.ClockOver(app.strata.skin.UnderClock.GLASS)
                        var barShown by remember { mutableStateOf(true) }
                        LaunchedEffect(tab.path) { barShown = true }
                        val barScroll = remember {
                            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                                override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                                    if (available.y < -6f) barShown = false else if (available.y > 2f) barShown = true
                                    return androidx.compose.ui.geometry.Offset.Zero
                                }
                            }
                        }
                        // The bottom bar's buttons, in the person's order (Settings › Customise).
                        val allButtons: Map<app.strata.settings.BarAction, BarButton> = app.strata.settings.BarAction.entries.associateWith { action ->
                            val viewNow = state.viewFor(tab)
                            val nextView = ViewMode.entries[(viewNow.ordinal + 1) % ViewMode.entries.size]
                            when (action) {
                                app.strata.settings.BarAction.UP -> BarButton(action, Icons.Outlined.ArrowUpward, enabled = Paths.parent(tab.path) != null && tab.search == null) { haptics.tick(); vm.up() }
                                app.strata.settings.BarAction.BACK -> BarButton(action, Icons.AutoMirrored.Outlined.ArrowBack) { haptics.tick(); vm.back() }
                                app.strata.settings.BarAction.HOME -> BarButton(action, Icons.Outlined.Home) { onOpenHome() }
                                app.strata.settings.BarAction.SEARCH -> BarButton(action, Icons.Outlined.Search) {
                                    if (tab.search != null) { vm.closeSearch(); searching = false } else searching = !searching
                                }
                                app.strata.settings.BarAction.NEW -> BarButton(action, Icons.Filled.Add, onLong = { nameDialog = NameDialog.NEW_FILE }) { haptics.tap(); nameDialog = NameDialog.NEW_FOLDER }
                                app.strata.settings.BarAction.NEW_FILE -> BarButton(action, Icons.AutoMirrored.Outlined.NoteAdd) { nameDialog = NameDialog.NEW_FILE }
                                app.strata.settings.BarAction.PASTE_TEXT -> BarButton(action, Icons.Filled.ContentPaste) {
                                    val text = clipboardText(context)
                                    if (text.isNullOrEmpty()) vm.showMessage("There is no text on the clipboard") else vm.createTextFile(text)
                                }
                                app.strata.settings.BarAction.VIEW -> BarButton(
                                    action,
                                    when (viewNow) {
                                        ViewMode.GRID -> Icons.Outlined.GridView
                                        ViewMode.COMPACT -> Icons.AutoMirrored.Outlined.ViewList
                                        ViewMode.LIST -> Icons.AutoMirrored.Outlined.List
                                        ViewMode.DETAILS -> Icons.Outlined.TableRows
                                        ViewMode.GALLERY -> Icons.Outlined.PhotoLibrary
                                        ViewMode.MINIMAL -> Icons.Outlined.Reorder
                                        ViewMode.WRAPPED -> Icons.AutoMirrored.Outlined.WrapText
                                    },
                                ) { haptics.tick(); vm.setViewMode(nextView) }
                                app.strata.settings.BarAction.REFRESH -> BarButton(action, Icons.Outlined.Refresh) { haptics.tick(); vm.refresh() }
                                app.strata.settings.BarAction.SELECT_ALL -> BarButton(action, Icons.Filled.SelectAll) { haptics.tick(); vm.selectAll() }
                                app.strata.settings.BarAction.HIDDEN -> BarButton(action, if (state.options.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff) {
                                    haptics.tick(); vm.setOptions(state.options.copy(showHidden = !state.options.showHidden))
                                }
                                app.strata.settings.BarAction.NEW_TAB -> BarButton(action, Icons.Outlined.Tab) { vm.newTab() }
                                app.strata.settings.BarAction.BOOKMARK -> BarButton(action, if (tab.path in state.bookmarks) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder) { vm.toggleBookmark(tab.path) }
                                app.strata.settings.BarAction.GO_TO -> BarButton(action, Icons.Outlined.NearMe) { nameDialog = NameDialog.GO_TO }
                                app.strata.settings.BarAction.MENU -> BarButton(action, Icons.Filled.Menu) { openPanel() }
                            }
                        }
                        val barButtons = app.strata.settings.Customise.barActions.mapNotNull { allButtons[it] }
                        // A double tap on an empty spot runs the bar action chosen for it (Gestures and touch).
                        val doubleTapAct = LocalFeel.current.doubleTap
                        val onEmptyDoubleTap: (() -> Unit)? = doubleTapAct?.let { act ->
                            {
                                val button = allButtons.getValue(act)
                                if (button.enabled) { haptics.tap(); button.onClick() }
                            }
                        }
                        // The tab strip, placed under the title or above the bottom bar.
                        val tabStrip: @Composable () -> Unit = {
                            AnimatedVisibility(
                                visible = state.tabs.size > 1,
                                enter = expandVertically(motion.spatial()) + fadeIn(motion.effect()),
                                exit = shrinkVertically(motion.effect()) + fadeOut(motion.effect()),
                            ) {
                                TabStrip(
                                    state, companion?.id,
                                    // A tap on the open tab takes its list back to the top.
                                    onFocus = { id -> if (id == state.activeId) vm.scrollToTop(id) else { haptics.tick(); vm.focus(id) } },
                                    onClose = vm::closeTab,
                                    onNew = { vm.newTab() },
                                    onDuplicate = { id -> state.tabs.firstOrNull { it.id == id }?.let { vm.newTab(it.path) } },
                                    onCloseOthers = vm::closeOtherTabs,
                                    onMove = { id, by -> haptics.tick(); vm.moveTab(id, by) },
                                    onCloseBeside = vm::closeTabsBeside,
                                    onPin = vm::pinTab,
                                    onReopen = if (vm.canReopen) vm::reopenTab else null,
                                )
                            }
                        }
                        // The title bar's contents, at the top or, when chosen in Customise, at the bottom.
                        val header: @Composable () -> Unit = {
                                // Chosen in Customise: the bar slides away while scrolling down. It stays for a selection, a search
                                // being typed and a running copy, which all need it.
                                val topShown = !topHides || barShown || tab.selecting || searching || operation != null
                                AnimatedVisibility(
                                    visible = topShown,
                                    enter = expandVertically(motion.spatial()) + fadeIn(motion.effect()),
                                    exit = shrinkVertically(motion.effect()) + fadeOut(motion.effect()),
                                ) {
                                // Glass in a glass skin (the files scroll under it); the skin's bar colour otherwise.
                                GlassOrSurface(
                                    shape = RectangleShape,
                                    color = skinBarColor(),
                                    ink = { it.barText },
                                    overText = true,
                                ) {
                                    // At the bottom it rides up on the keyboard, so the search field being typed in stays in sight.
                                    Column(if (LocalBarBelow.current) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)) else Modifier) {
                                        // The count stays on screen while the selection bar slides away.
                                        val lastCount = remember { intArrayOf(1) }
                                        if (tab.selection.isNotEmpty()) lastCount[0] = tab.selection.size
                                        AnimatedContent(
                                            targetState = tab.selecting,
                                            transitionSpec = { barSwitch(motion, down = targetState) },
                                            label = "top bar",
                                        ) { selecting ->
                                            if (selecting) {
                                                val picked = tab.shown.filter { it.path in tab.selection }
                                                val oneFile = picked.singleOrNull()?.takeIf { !it.isDirectory }
                                                SelectionBar(
                                                    dock = { selectionActions = it },
                                                    onOpenWith = oneFile?.let { file -> { vm.clearSelection(); vm.openFile(file, choose = true) } },
                                                    onEditText = oneFile?.let { file -> { vm.clearSelection(); onEditAsText(file) } },
                                                    onCompare = picked.takeIf { it.size == 2 && it.none(FileEntry::isDirectory) }?.let { two -> { vm.clearSelection(); onCompare(two[0], two[1]) } },
                                                    onExtract = oneFile?.takeIf { Archives.canOpen(it.name) }?.let { file -> { vm.extract(file) } },
                                                    onTestArchive = oneFile?.takeIf { Archives.canOpen(it.name) }?.let { file -> { vm.clearSelection(); archiveTest = file } },
                                                    onRunTermux = oneFile?.takeIf { app.strata.shell.Termux.canRun(it.name) && !Operations.fs.needsCopyToOpen(it.path) && app.strata.shell.Termux.installed(context) }
                                                        ?.let { file -> { vm.clearSelection(); termuxRun = file } },
                                                    // App packages are zips too, but converting one makes no sense.
                                                    onConvertArchive = oneFile?.takeIf { Archives.canOpen(it.name) && it.extension.lowercase() !in setOf("apk", "apks", "xapk", "apkm", "jar") }
                                                        ?.let { file -> { archiveConvert = file } },
                                                    // A tap on an app package shows its details; this looks inside it instead.
                                                    onExplore = oneFile
                                                        ?.takeIf { it.extension == "apk" && !Operations.fs.needsCopyToOpen(it.path) }
                                                        ?.let { file -> { vm.clearSelection(); onBrowseInside(file) } },
                                                    onCompress = { nameDialog = NameDialog.COMPRESS },
                                                    onBatchRename = if (picked.size >= 2) ({ batchRename = true }) else null,
                                                    onShare = if (picked.any { !it.isDirectory }) vm::shareSelection else null,
                                                    // The phone's own Quick Share sends to phones and PCs nearby; nothing of Strata's to set up.
                                                    onNearby = if (picked.isNotEmpty() && picked.none { it.isDirectory } && picked.all { it.path.startsWith("/") && !RoutingFileSystem.isRemote(it.path) }) ({
                                                        sendNearby(context, picked)?.let(vm::showMessage); vm.clearSelection()
                                                    }) else null,
                                                    onVault = if (picked.any { !it.isDirectory }) ({ vm.clearSelection(); onOpenVault(picked.filter { !it.isDirectory }.map { it.path }) }) else null,
                                                    onProperties = { if (picked.isNotEmpty()) properties = picked },
                                                    onInvert = { haptics.tick(); vm.invertSelection() },
                                                    onOpenAs = oneFile?.let { file -> { askOpenAs = file } },
                                                    allFavourites = picked.isNotEmpty() && picked.all { it.path in state.favourites },
                                                    onFavourite = { haptics.tick(); vm.toggleFavourites() },
                                                    onTags = { askTags = true },
                                                    onResize = if (picked.isNotEmpty() && picked.all {
                                                            !it.isDirectory && it.extension in BrowserViewModel.RESIZABLE && !Operations.fs.needsCopyToOpen(it.path)
                                                        }
                                                    ) ({ askResize = picked.size }) else null,
                                                    onLock = if (picked.any { !it.isDirectory }) ({ askLock = true }) else null,
                                                    onOpenLocked = if (picked.isNotEmpty() && picked.all { !it.isDirectory && AesCrypt.isLocked(it.name) }) ({ askOpenLocked = true }) else null,
                                                    onLockFor = if (picked.any { !it.isDirectory }) ({ askLockFor = true }) else null,
                                                    onOpenAge = if (picked.isNotEmpty() && picked.all { !it.isDirectory && app.strata.net.Age.isLocked(it.name) }) ({ vm.openForMe() }) else null,
                                                    onSplit = oneFile?.takeIf { it.size > 1 }?.let { file -> { askSplit = file } },
                                                    onJoin = oneFile?.takeIf { FileParts.isFirstPart(it.name) }?.let { { vm.joinSelection() } },
                                                    // PDFs on the phone itself; the library reads them where they are.
                                                    onJoinPdfs = picked.takeIf { p -> p.size >= 2 && p.all { it.extension == "pdf" && !Operations.fs.needsCopyToOpen(it.path) } }?.let { pdfs -> { askJoinPdfs = pdfs } },
                                                    // Overwriting in place only works on the phone's own storage.
                                                    onHide = if (tab.search == null && picked.any { !it.isHidden }) ({ haptics.tick(); vm.setHidden(true) }) else null,
                                                    onUnhide = if (tab.search == null && picked.any { it.isHidden }) ({ haptics.tick(); vm.setHidden(false) }) else null,
                                                    onShred = if (picked.isNotEmpty() && picked.all { !it.isDirectory && !Operations.fs.needsCopyToOpen(it.path) }) ({ askShred = true }) else null,
                                                    onSelectByName = { nameDialog = NameDialog.SELECT },
                                                    onSelectBetween = if (picked.size >= 2) ({ haptics.tick(); vm.selectBetween() }) else null,
                                                    onSameType = {
                                                        val more = vm.selectSameType()
                                                        if (more == 0) haptics.reject() else haptics.tick()
                                                        vm.showMessage(if (more == 0) "Nothing else here is of the same type" else if (more == 1) "1 more selected" else "$more more selected")
                                                    },
                                                    onOnlyFiles = { if (vm.selectFilesOnly() == 0) { haptics.reject(); vm.showMessage("There are no files here, only folders") } else haptics.tick() },
                                                    onPinTop = if (tab.search == null && picked.isNotEmpty()) Pair(picked.all { it.path in state.options.pinned }, { haptics.tick(); vm.togglePinned() }) else null,
                                                    onChangeDate = if (picked.isNotEmpty() && picked.none { RoutingFileSystem.isRemote(it.path) }) ({ askDate = picked.first().lastModified }) else null,
                                                    onQuickLook = picked.singleOrNull()?.let { one -> { quickLook = one } },
                                                    onEditTags = if (picked.isNotEmpty() && picked.all { !it.isDirectory && app.strata.vfs.SongTagFiles.canEdit(it.name) && !Operations.fs.needsCopyToOpen(it.path) }) ({ songTags = picked.map { it.path } }) else null,
                                                    onPlaylist = if (picked.isNotEmpty() && picked.all { !it.isDirectory && it.extension in app.strata.tools.Tools.audioTypes && !Operations.fs.needsCopyToOpen(it.path) }) ({ toPlaylist = picked.map { it.path } }) else null,
                                                    onSendLink = if (picked.isNotEmpty() && picked.none { Operations.fs.needsCopyToOpen(it.path) }) ({ sendLink = picked.map { it.path }; vm.clearSelection() }) else null,
                                                    onLocalSend = if (app.strata.settings.Features.on(app.strata.settings.Feature.LOCALSEND) && picked.isNotEmpty() && picked.none { Operations.fs.needsCopyToOpen(it.path) }) ({ localSend = picked.map { it.path }; vm.clearSelection() }) else null,
                                                    onCast = if (app.strata.settings.Features.on(app.strata.settings.Feature.CAST) && picked.isNotEmpty() && picked.all { !it.isDirectory && app.strata.net.Casting.canCast(it.path) }) ({ app.strata.net.Casting.offer(castContext, picked.map { it.path }); vm.clearSelection() }) else null,
                                                    onCheckChecksums = oneFile?.takeIf { app.strata.vfs.ChecksumFiles.isOne(it.name) }?.let { file -> { vm.checkChecksums(file.path) } },
                                                    onWriteChecksums = if (picked.isNotEmpty() && tab.search == null) ({ vm.writeChecksums() }) else null,
                                                    onPrint = oneFile?.takeIf { app.strata.tools.Printing.canPrint(it) }?.let { file -> {
                                                        vm.clearSelection()
                                                        scope.launch {
                                                            val said = runCatching {
                                                                val local = app.strata.tools.localCopy(context, file.path)
                                                                val photo = if (file.extension in app.strata.tools.Tools.photoTypes) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.strata.tools.photoBitmap(file.path) } else null
                                                                app.strata.tools.Printing.print(context, local, file.name) { photo }
                                                            }.getOrElse { it.message ?: "Couldn't print" }
                                                            if (said != null) vm.showMessage(said)
                                                        }
                                                    } },
                                                    onOrganise = if (tab.search == null && picked.any { !it.isDirectory }) ({ askOrganise = picked.count { !it.isDirectory } }) else null,
                                                    onCopyPath = { vm.showMessage(copyText(context, "Path", picked.joinToString("\n") { it.path })) },
                                                    onCopyName = { vm.showMessage(copyText(context, "Name", picked.joinToString("\n") { it.name })) },
                                                    // One item on a cloud that makes links: a link others can open, copied.
                                                    onOffline = picked.takeIf { p -> p.isNotEmpty() && p.all { !it.isDirectory && app.strata.elevated.RoutingFileSystem.isRemote(it.path) && !app.strata.net.Unlocked.has(it.path) } }
                                                        ?.let { files -> Pair(files.all { app.strata.net.OfflineFiles.isKept(it.path) }, { vm.toggleOffline() }) },
                                                    onCopyLink = picked.singleOrNull()?.takeIf { vm.sharesLinks(it.path) }?.let { item ->
                                                        {
                                                            vm.clearSelection()
                                                            vm.makeLink(item.path) { link ->
                                                                copyText(context, "Link", link.url)
                                                                vm.showMessage(if (link.expires != null) "Link copied. It works for 7 days." else "Link copied. Anyone with it can open ${item.name}.")
                                                            }
                                                        }
                                                    },
                                                    onPin = picked.singleOrNull()?.takeIf { it.isDirectory }
                                                        ?.let { folder -> { vm.clearSelection(); vm.showMessage(pinFolder(context, folder.path)) } },
                                                    count = lastCount[0],
                                                    hasOtherPane = companion != null,
                                                    onClose = vm::clearSelection,
                                                    onSelectAll = { haptics.tick(); vm.selectAll() },
                                                    onCopy = { vm.copySelection(cut = false) },
                                                    onCut = { vm.copySelection(cut = true) },
                                                    onRename = { nameDialog = NameDialog.RENAME },
                                                    onColour = tab.shown.filter { it.isDirectory && it.path in tab.selection }.map { it.path }
                                                        .takeIf { it.isNotEmpty() }?.let { folders -> { colourFolders = folders } },
                                                    onDelete = { confirmDelete = true },
                                                    onSendToOther = vm::sendToOtherPane,
                                                )
                                            } else {
                                                MainBar(
                                                    state = state,
                                                    searching = searching,
                                                    onMenu = { openPanel() },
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
                                                    onViewMode = { mode -> haptics.tick(); vm.setViewMode(mode) },
                                                    onResize = { step, vertical -> if (vm.resize(step, vertical, onSide)) haptics.tick() else haptics.reject() },
                                                    onOwnLook = { on -> haptics.toggle(on); vm.setOwnLook(on) },
                                                    onHideNames = { askHideNames = true },
                                                    onOrganise = if (tab.search == null && !RoutingFileSystem.isRemote(tab.path)) ({ askOrganise = 0 }) else null,
                                                    onPinFolder = { vm.showMessage(pinFolder(context, tab.path)) },
                                                    onCopyPath = { vm.showMessage(copyText(context, "Path", tab.path)) },
                                                    onCompare = if (companion != null) ({ vm.selectDifferences()?.let(vm::showMessage) }) else null,
                                                    onSync = if (companion != null) ({ askSync = true }) else null,
                                                    onPasteText = {
                                                        val text = clipboardText(context)
                                                        if (text.isNullOrEmpty()) vm.showMessage("There is no text on the clipboard") else vm.createTextFile(text)
                                                    },
                                                    // Sizes are added up straight from the phone's storage, so not behind the helper or on a server.
                                                    onAnalyze = if (RoutingFileSystem.needsHelper(tab.path) || RoutingFileSystem.isRemote(tab.path)) null else ({ onAnalyze(tab.path) }),
                                                    onNewTab = { vm.newTab() },
                                                    onNewFile = { nameDialog = NameDialog.NEW_FILE },
                                                    onGoTo = { nameDialog = NameDialog.GO_TO },
                                                    onToggleBookmark = { vm.toggleBookmark(tab.path) },
                                                    onRefresh = { vm.refresh() },
                                                )
                                            }
                                        }
                                        // Recent searches, offered while the search field is empty.
                                        if (!tab.selecting && searching && tab.search == null && tab.filter.isBlank() && vm.searchHistory.isNotEmpty()) {
                                            androidx.compose.foundation.layout.Row(
                                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Filled.History, contentDescription = "Recent searches", tint = LocalSkin.current.colors.barQuiet)
                                                for (past in vm.searchHistory) {
                                                    androidx.compose.material3.SuggestionChip(
                                                        onClick = { vm.setFilter(past); vm.searchDeep(past) },
                                                        label = { Text(past, maxLines = 1) },
                                                    )
                                                }
                                                TextButton(onClick = { vm.forgetSearches() }) { Text("Clear") }
                                            }
                                        }
                                        // With one tab there is nothing to switch between, so the strip folds away and
                                        // the files get the room, as in Samsung's My Files. "New tab" in the menu brings it back.
                                        if (!tabsBelow) tabStrip()
                                        // Folds open when a copy or move starts, and keeps its last words while it folds shut.
                                        val lastOperations = remember { arrayOfNulls<List<RunningOperation>>(1) }
                                        if (activeOps.isNotEmpty()) lastOperations[0] = activeOps
                                        AnimatedVisibility(visible = operation != null, enter = foldIn(motion), exit = foldOut(motion)) {
                                            lastOperations[0]?.let { ops -> OperationStrip(ops, (pending - ops.size).coerceAtLeast(0)) }
                                        }
                                    }
                                }
                                }
                        }
                        Scaffold(
                            modifier = if (floating || topHides) Modifier.nestedScroll(barScroll) else Modifier,
                            containerColor = Color.Transparent,
                            contentColor = LocalSkin.current.colors.text,
                            snackbarHost = { SnackbarHost(snackbar) },
                            floatingActionButtonPosition = if (floating) androidx.compose.material3.FabPosition.Center else androidx.compose.material3.FabPosition.End,
                            topBar = { if (!titleBelow) header() },
                            bottomBar = {
                                archiveTest?.let { a -> app.strata.tools.ArchiveTestDialog(a.path, a.name, onDismiss = { archiveTest = null }) }
                                termuxRun?.let { f -> app.strata.shell.TermuxRunDialog(f, onDismiss = { termuxRun = null }) }
                                bookmarkGrouping?.let { path ->
                                    BookmarkGroupDialog(
                                        name = Paths.name(path).ifEmpty { "/" },
                                        current = state.bookmarkGroups[Paths.normalize(path)],
                                        groups = state.bookmarkGroups.values.distinct(),
                                        onDismiss = { bookmarkGrouping = null },
                                    ) { group -> vm.setBookmarkGroup(path, group); bookmarkGrouping = null }
                                }
                                archiveConvert?.let { a ->
                                    CompressDialog(Archives.baseName(a.name), onDismiss = { archiveConvert = null }, convertFrom = a.name) { name, format, password, partBytes, sourcePassword ->
                                        vm.convertArchive(a, name, format, password, sourcePassword, partBytes)
                                        archiveConvert = null
                                    }
                                }
                                // With the title at the bottom, everything along the bottom takes the page's own light colours
                                // whatever the skin's title bar: a dark slab under a light page looks heavy.
                                val skinNow = LocalSkin.current
                                val bottomSkin = remember(skinNow, titleBelow) {
                                    if (!titleBelow) skinNow else skinNow.colors.let { c ->
                                        skinNow.copy(glassColors = null, colors = c.copy(
                                            bar = c.card,
                                            parts = c.parts - Part.BAR_TEXT - Part.BAR_ICONS - Part.TAB_TEXT - Part.TAB_MARKER - Part.TAB_SELECTED - Part.SEARCH_TEXT,
                                            onBarMark = null, onBarQuiet = null,
                                        ))
                                    }
                                }
                                CompositionLocalProvider(LocalSkin provides bottomSkin) {
                                Column {
                                // Under a title bar at the bottom, the bars above it leave the gesture bar's room to it.
                                Column(if (titleBelow) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier) {
                                // With files selected, what is done most sits along the bottom under the thumb.
                                AnimatedVisibility(
                                    visible = tab.selecting && state.clipboard == null,
                                    enter = expandVertically(motion.spatial()) + fadeIn(motion.effect()),
                                    exit = shrinkVertically(motion.effect()) + fadeOut(motion.effect()),
                                ) {
                                    selectionActions?.let { SelectionDock(it) }
                                }
                                // Tabs in reach of the thumb, when chosen in Customise.
                                if (tabsBelow) {
                                    GlassOrSurface(shape = RectangleShape, color = skinBarColor(), ink = { it.barText }, overText = true) {
                                        Box(if (!docked && state.clipboard == null && !tab.selecting) Modifier.navigationBarsPadding() else Modifier) { tabStrip() }
                                    }
                                }
                                // The docked bottom bar, when chosen in Settings: it gives way to the paste bar.
                                AnimatedVisibility(
                                    visible = docked && state.clipboard == null && !tab.selecting,
                                    enter = expandVertically(motion.spatial()) + fadeIn(motion.effect()),
                                    exit = shrinkVertically(motion.effect()) + fadeOut(motion.effect()),
                                ) {
                                    FolderToolbar(barButtons)
                                }
                                val lastClip = remember { arrayOfNulls<Clipboard>(1) }
                                state.clipboard?.let { lastClip[0] = it }
                                AnimatedVisibility(
                                    visible = state.clipboard != null,
                                    enter = expandVertically(motion.spatial()) + fadeIn(motion.effect()),
                                    exit = shrinkVertically(motion.effect()) + fadeOut(motion.effect()),
                                ) {
                                    lastClip[0]?.let { clip ->
                                        PasteBar(clip, state.shelf, onPaste = vm::paste, onCancel = vm::clearClipboard, onUseShelf = vm::useShelf, onClearAll = vm::clearShelf, onPasteLinks = vm::pasteAsLinks)
                                    }
                                }
                                }
                                if (titleBelow) CompositionLocalProvider(LocalBarBelow provides true) {
                                    androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = LocalSkin.current.colors.line)
                                    header()
                                }
                                }
                                }
                            },
                            floatingActionButton = {
                                AnimatedVisibility(
                                    visible = floating && barShown && !tab.selecting && state.clipboard == null && !searching,
                                    enter = slideInVertically(motion.spatial()) { it * 2 } + fadeIn(motion.effect()),
                                    exit = slideOutVertically(motion.effect()) { it * 2 } + fadeOut(motion.effect()),
                                ) {
                                    FloatingBar(barButtons)
                                }
                                AnimatedVisibility(
                                    visible = !floating && !tab.selecting && state.clipboard == null && tab.search == null && !app.strata.settings.AppSettings.bottomToolbar &&
                                        app.strata.settings.Customise.fab != app.strata.settings.FabChoice.NONE,
                                    enter = scaleIn(motion.spatial()) + fadeIn(motion.effect()),
                                    exit = scaleOut(motion.effect()) + fadeOut(motion.effect()),
                                ) {
                                    val pasteText = {
                                        val text = clipboardText(context)
                                        if (text.isNullOrEmpty()) vm.showMessage("There is no text on the clipboard") else vm.createTextFile(text)
                                    }
                                    // What the round button does is chosen under Settings › Customise.
                                    val fab = app.strata.settings.Customise.fab
                                    // Clear of the gesture bar and in from the corner, where a thumb reaches it without stretching.
                                    Box(Modifier.navigationBarsPadding().padding(end = 8.dp, bottom = 12.dp)) {
                                    NewFolderButton(
                                        label = fab.label,
                                        icon = when (fab) {
                                            app.strata.settings.FabChoice.NEW_FILE -> Icons.AutoMirrored.Outlined.NoteAdd
                                            app.strata.settings.FabChoice.PASTE_TEXT -> Icons.Filled.ContentPaste
                                            else -> Icons.Filled.CreateNewFolder
                                        },
                                        showLabel = app.strata.settings.Customise.fabLabel,
                                        onClick = {
                                            haptics.tap()
                                            when (fab) {
                                                app.strata.settings.FabChoice.NEW_FILE -> nameDialog = NameDialog.NEW_FILE
                                                app.strata.settings.FabChoice.PASTE_TEXT -> pasteText()
                                                else -> nameDialog = NameDialog.NEW_FOLDER
                                            }
                                        },
                                        onNewFolder = { nameDialog = NameDialog.NEW_FOLDER },
                                        onNewFile = { nameDialog = NameDialog.NEW_FILE },
                                        onPasteText = pasteText,
                                    )
                                    }
                                }
                            },
                        ) { padding ->
                            // Two panes share the width as the divider between them was last dragged.
                            var split by rememberSaveable { mutableFloatStateOf(0.5f) }
                            var rowWidth by remember { mutableIntStateOf(1) }
                            // Where the panes start in the window, so the divider can be put on a foldable's hinge.
                            var rowOrigin by remember { mutableIntStateOf(0) }
                            LaunchedEffect(fold, rowOrigin, rowWidth, stacked) {
                                val f = fold ?: return@LaunchedEffect
                                // Only a fold that runs between the panes: up and down beside them, or across when stacked.
                                if (!f.separating && !f.halfOpen) return@LaunchedEffect
                                if (f.vertical == stacked) return@LaunchedEffect
                                val middle = (f.start + f.end) / 2f
                                val share = (middle - rowOrigin) / rowWidth.coerceAtLeast(1)
                                if (share in 0.2f..0.8f) split = share.coerceIn(0.25f, 0.75f)
                            }
                            fun share(i: Int, count: Int): Float = if (count < 2) 1f else if (i == 0) split else 1f - split
                            val divider: @Composable () -> Unit = {
                                SplitDivider(
                                    stacked = stacked,
                                    onDrag = { dx -> split = (split + dx / rowWidth.coerceAtLeast(1)).coerceIn(0.25f, 0.75f) },
                                    onSwap = { haptics.tick(); vm.swapPanes() },
                                    onReset = { split = 0.5f },
                                )
                            }
                            val panes = if (companion == null) {
                                listOf(tab)
                            } else {
                                listOf(tab, companion).sortedBy { t -> state.tabs.indexOfFirst { it.id == t.id } }
                            }
                            val header: @Composable (TabState, Modifier) -> Unit = { t, modifier ->
                                Column(modifier) {
                                PaneHeader(
                                    tab = t,
                                    root = state.root,
                                    showFocus = panes.size > 1,
                                    focused = t.id == state.activeId,
                                    elevated = elevated,
                                    onOpenPath = { path -> vm.focus(t.id); vm.open(path, t.id) },
                                    onSearchChange = { size, age, inside ->
                                        vm.focus(t.id)
                                        t.search?.let { vm.searchDeep(it.text, size, age, inside, it.options) }
                                    },
                                    onSearchOptions = { vm.focus(t.id); searchOptions = true },
                                    onCloseSearch = { vm.focus(t.id); vm.closeSearch(); searching = false },
                                    modifier = Modifier,
                                    onStepNewTab = { path -> vm.newTab(path) },
                                    onStepCopy = { path -> vm.showMessage(copyText(context, "Path", path)) },
                                    onToTop = { vm.scrollToTop(t.id) },
                                    onHistoryBack = { vm.focus(t.id); vm.historyBack(t.id) },
                                    onHistoryForward = { vm.focus(t.id); vm.historyForward(t.id) },
                                    onHistoryJump = { i -> vm.focus(t.id); vm.historyJump(i, t.id) },
                                )
                                if (t.search == null) app.strata.net.LockedStrip(t.path, t.entries, t.loading) { path -> vm.focus(t.id); vm.open(path, t.id) }
                                }
                            }
                            val body: @Composable (TabState, Modifier, PaddingValues) -> Unit = { t, modifier, room ->
                                androidx.compose.runtime.CompositionLocalProvider(
                                    LocalIconTap provides if (app.strata.settings.AppSettings.selectByIcon) ({ entry -> onItemLongClick(t, entry) }) else null,
                                ) {
                                PaneBody(
                                    tab = t,
                                    viewMode = state.viewFor(t),
                                    gridStep = if (onSide) state.gridSizeWide else state.gridSize,
                                    gridFill = GRID_FILLS[state.gridFill.coerceIn(0, GRID_FILLS.lastIndex)],
                                    listScale = LIST_SCALES[state.listSize.coerceIn(0, LIST_SCALES.lastIndex)],
                                    sortKey = state.optionsFor(t).sortKey,
                                    descending = state.optionsFor(t).descending,
                                    grouped = state.optionsFor(t).grouped,
                                    foldersFirst = state.optionsFor(t).foldersFirst,
                                    elevated = elevated,
                                    onClick = { entry -> onItemClick(t, entry) },
                                    onLongClick = { entry -> onItemLongClick(t, entry) },
                                    onSelect = { paths ->
                                        if (t.id == state.activeId) vm.setSelection(t.id, paths)
                                    },
                                    onSwipe = { entry, choice -> onItemSwipe(t, entry, choice) },
                                    onPinch = { step, vertical -> vm.pinch(step, vertical, onSide).also { if (it) haptics.tick() } },
                                    onSetUpElevated = onOpenElevated,
                                    onRefresh = {
                                        if (app.strata.settings.AppSettings.pullShowsHidden) {
                                            val show = !state.options.showHidden
                                            vm.setOptions(state.options.copy(showHidden = show))
                                            android.widget.Toast.makeText(context, if (show) "Hidden files shown" else "Hidden files hidden", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        vm.refresh(t.id)
                                    },
                                    modifier = modifier,
                                    contentPadding = room,
                                    onCarry = { step, point, picked -> onCarry(t, step, point, picked) },
                                    onDropFromApp = { event -> receiveDrop(t.id, event) },
                                    toTop = t.toTop,
                                    peek = if (t.id == state.activeId) peek else remember { app.strata.motion.BackPeek() },
                                    behind = behind,
                                    onEmptyDoubleTap = onEmptyDoubleTap?.let { run -> { if (t.id == state.activeId) run() else { haptics.tick(); vm.focus(t.id) } } },
                                )
                                }
                            }
                            if (stacked) {
                                Column(Modifier.fillMaxSize().padding(padding).onGloballyPositioned { c -> rowWidth = c.size.height; rowOrigin = c.positionInWindow().y.toInt() }) {
                                    panes.forEachIndexed { i, t ->
                                        if (i > 0) divider()
                                        Column(Modifier.weight(share(i, panes.size)).fillMaxWidth()) {
                                            header(t, Modifier)
                                            body(t, Modifier.fillMaxSize(), PaddingValues(0.dp))
                                        }
                                    }
                                }
                            } else if (glassActive()) {
                                // Glass skins: the files fill the whole screen and scroll under the glass bars. They are the
                                // glass's source, so the path capsules sit beside them (over them), never inside them.
                                var headerPx by remember { mutableIntStateOf(0) }
                                val headerHeight = with(LocalDensity.current) { headerPx.toDp() }
                                val top = padding.calculateTopPadding()
                                val capsule = Corner.PANEL.shape
                                Box(Modifier.fillMaxSize()) {
                                    Row(Modifier.fillMaxSize().glassSource().onGloballyPositioned { c -> rowWidth = c.size.width; rowOrigin = c.positionInWindow().x.toInt() }) {
                                        panes.forEachIndexed { i, t ->
                                            if (i > 0) divider()
                                            body(
                                                t,
                                                Modifier.weight(share(i, panes.size)).fillMaxHeight(),
                                                PaddingValues(top = top + headerHeight, bottom = padding.calculateBottomPadding()),
                                            )
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(top = top).onSizeChanged { headerPx = it.height }) {
                                        panes.forEachIndexed { i, t ->
                                            if (i > 0) Spacer(Modifier.width(SPLIT_HANDLE))
                                            GlassOrSurface(
                                                shape = capsule,
                                                color = skinBarColor(),
                                                ink = { it.text },
                                                modifier = Modifier.weight(share(i, panes.size)).padding(horizontal = 8.dp, vertical = 6.dp),
                                                overText = true,
                                            ) {
                                                header(t, Modifier.clip(capsule))
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(Modifier.fillMaxSize().padding(padding).onGloballyPositioned { c -> rowWidth = c.size.width; rowOrigin = c.positionInWindow().x.toInt() }) {
                                    panes.forEachIndexed { i, t ->
                                        if (i > 0) divider()
                                        Column(Modifier.weight(share(i, panes.size)).fillMaxHeight()) {
                                            header(t, Modifier)
                                            body(t, Modifier.fillMaxSize(), PaddingValues(0.dp))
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
    CarryLayer(carry, besideOtherApp)
    }
    }

    localSend?.let { files -> app.strata.tools.LocalSendDialog(files) { localSend = null } }
    sendLink?.let { files -> app.strata.tools.SendLinkDialog(files) { sendLink = null } }
    if (app.strata.browser.LinkAsk.open) app.strata.tools.DownloadLinkDialog(onDismiss = { app.strata.browser.LinkAsk.open = false }, onDownload = { app.strata.browser.LinkAsk.open = false; vm.downloadLink(it) })
    toPlaylist?.let { songs ->
        app.strata.tools.PlaylistDialog(songs, onDismiss = { toPlaylist = null }, onDone = { toPlaylist = null; vm.clearSelection(); vm.refresh(); vm.showMessage(it) })
    }
    songTags?.let { songs ->
        app.strata.tools.SongTagDialog(songs, onDismiss = { songTags = null }, onDone = { songTags = null; vm.clearSelection(); vm.refresh(); vm.showMessage(it) })
    }
    when (nameDialog) {
        NameDialog.NEW_FOLDER -> NameInputDialog("New folder", "", "Create", validate = ::nameProblem, onDismiss = { nameDialog = null }) {
            vm.createFolder(it); nameDialog = null
        }
        NameDialog.NEW_FILE -> NameInputDialog("New file", "", "Create", validate = ::nameProblem, newFileKinds = true, onDismiss = { nameDialog = null }) {
            vm.createFile(it); nameDialog = null
        }
        NameDialog.RENAME -> {
            val path = tab.selection.firstOrNull()
            if (path == null) {
                nameDialog = null
            } else {
                NameInputDialog("Rename", Paths.name(path), "Rename", validate = ::nameProblem, renaming = path, onDismiss = { nameDialog = null; if (swipedAway) vm.clearSelection(); swipedAway = false }) {
                    swipedAway = false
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
        NameDialog.COMPRESS -> {
            // Suggest the item's own name for one item, the folder's name for several.
            val suggested = tab.selection.singleOrNull()?.let { Paths.name(it).substringBeforeLast('.') }
                ?: Paths.name(tab.path).ifEmpty { "Archive" }
            CompressDialog(
                suggested, onDismiss = { nameDialog = null }, several = tab.selection.size,
                onEach = { format, password, partBytes -> vm.compressEach(password, format, partBytes); nameDialog = null },
            ) { name, format, password, partBytes, _ ->
                vm.compressSelection(name, password, format, partBytes); nameDialog = null
            }
        }
        NameDialog.WORKSPACE -> NameInputDialog(
            "Save tabs as a workspace", "", "Save", label = "Name, such as Photos sorting",
            validate = { text -> if (text.contains('\u0001') || text.contains('\u0000')) "That name can't be used" else null },
            onDismiss = { nameDialog = null },
        ) {
            vm.saveWorkspace(it); nameDialog = null
        }
        NameDialog.SMART -> NameInputDialog(
            "Save as a smart folder", state.active.search?.let { s -> s.understood.joinToString(" ").ifBlank { s.text } }.orEmpty().take(40), "Save",
            label = "Name, such as Big videos", allowInitial = true,
            onDismiss = { nameDialog = null },
        ) {
            vm.saveSearch(it); nameDialog = null
        }
        NameDialog.SELECT -> NameInputDialog(
            "Select by name", "*.", "Select", label = "Name, or a pattern like *.jpg", allowInitial = false,
            onDismiss = { nameDialog = null },
        ) {
            val found = vm.selectMatching(it)
            if (found == 0) haptics.reject() else haptics.confirm()
            vm.showMessage(if (found == 0) "Nothing here fits \"${it.trim()}\"" else if (found == 1) "1 more selected" else "$found more selected")
            nameDialog = null
        }
        null -> Unit
    }

    if (batchRename) {
        val picked = tab.shown.filter { it.path in tab.selection }
        if (picked.size < 2) {
            batchRename = false
        } else {
            BatchRenameDialog(
                entries = picked,
                // Names to stay clear of: only known when the list is one folder, not search results.
                siblings = if (tab.search == null) tab.entries.map { it.name } else emptyList(),
                onDismiss = { batchRename = false },
                onRename = { plan -> batchRename = false; vm.batchRename(plan) },
            )
        }
    }

    properties?.let { entries ->
        PropertiesDialog(entries, onDismiss = { properties = null })
    }

    if (searchOptions) {
        val current = tab.search
        if (current == null) {
            searchOptions = false
        } else {
            SearchOptionsDialog(
                start = current.options,
                onDismiss = { searchOptions = false },
                onApply = { chosen ->
                    searchOptions = false
                    vm.searchDeep(current.text, current.size, current.age, current.inside, chosen)
                },
            )
        }
    }

    colourFolders?.let { folders ->
        MovingDialog(
            onDismissRequest = { colourFolders = null },
            title = { Text(if (folders.size == 1) "Look of ${Paths.name(folders.first())}" else "Look of ${folders.size} folders") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ColourDots(
                        choices = FolderColourChoices,
                        chosen = folders.map { folderColors.hexes[it] }.distinct().singleOrNull(),
                        none = "No colour",
                        onPick = { hex ->
                            folderColors.set(folders, hex)
                            colourFolders = null
                            vm.clearSelection()
                        },
                    )
                    // Refile-style folder looks: a symbol and a cover photo, beside the colour.
                    FolderLookPicker(folders) { colourFolders = null; vm.clearSelection() }
                }
            },
            confirmButton = { TextButton(onClick = { colourFolders = null }) { Text("Close") } },
        )
    }

    if (confirmDelete) {
        DeleteDialog(
            count = tab.selection.size,
            // Files only the helper can reach never go to the recycle bin, so don't offer it.
            useTrash = state.useTrash && tab.selection.none { RoutingFileSystem.skipsTrash(it) },
            onDismiss = {
                confirmDelete = false
                // A swiped file was only picked for this question.
                if (swipedAway) vm.clearSelection()
                swipedAway = false
            },
            onConfirm = { permanently -> confirmDelete = false; swipedAway = false; vm.deleteSelection(permanently) },
        )
    }

    // One question at a time; each job's clash is asked afresh (its own "for all" tick).
    conflict?.let { c -> androidx.compose.runtime.key(c) { ConflictDialog(c.existing, Operations::answerConflict, job = if (activeOps.size > 1) c.title else "") } }

    if (askLock) {
        PasswordDialog(
            title = "Lock",
            confirm = "Lock",
            locking = true,
            note = "A locked copy (.aes) of each selected file is made beside it. Without the password nobody can open it, and nobody can get the password back for you.",
            onDismiss = { askLock = false },
        ) { password, removeOriginals ->
            askLock = false
            vm.lockSelection(password, removeOriginals)
        }
    }
    app.strata.net.LockedDialogs { path -> vm.open(path) }
    if (askLockFor) {
        app.strata.tools.LockForDialog(state.active.shown.count { it.path in state.active.selection && !it.isDirectory }, onDismiss = { askLockFor = false }) { keys, names ->
            askLockFor = false
            vm.lockFor(keys, names)
        }
    }
    if (askOpenLocked) {
        PasswordDialog(
            title = "Unlock",
            confirm = "Open",
            locking = false,
            note = "The unlocked file is written beside the locked one.",
            onDismiss = { askOpenLocked = false },
        ) { password, _ ->
            askOpenLocked = false
            vm.openLockedSelection(password)
        }
    }
    tappedLocked?.let { file ->
        if (AesCrypt.isLocked(file.name)) {
            PasswordDialog(
                title = "Unlock ${file.name}",
                confirm = "Open",
                locking = false,
                note = "The unlocked file is written beside the locked one.",
                onDismiss = { tappedLocked = null },
            ) { password, _ ->
                tappedLocked = null
                vm.openLocked(listOf(file), password)
            }
        } else {
            app.strata.tools.OpenForMeDialog(
                file.name,
                onDismiss = { tappedLocked = null },
                onOther = { tappedLocked = null; vm.openFile(file, choose = true) },
            ) {
                tappedLocked = null
                vm.openForMe(listOf(file))
            }
        }
    }
    if (askSync) {
        val pair = vm.syncPair()
        if (pair == null) {
            askSync = false
            vm.showMessage("Open two different folders side by side to sync them")
        } else {
            SyncDialog(
                here = pair.first,
                there = pair.second,
                plan = vm::planSync,
                onStart = { plan, mode, everyHours, wifiOnly, chargingOnly ->
                    askSync = false
                    vm.runSync(plan)
                    if (everyHours > 0) {
                        app.strata.ops.SyncSchedules.put(context, pair.first, pair.second, mode, everyHours, wifiOnly, chargingOnly)
                        vm.showMessage("Syncing now, then ${app.strata.ops.SYNC_REPEATS.first { it.second == everyHours }.first.lowercase()}. Settings › Transfers and tasks lists it.")
                    }
                },
                onDismiss = { askSync = false },
            )
        }
    }

    askJoinPdfs?.let { files ->
        JoinPdfsDialog(files, onDismiss = { askJoinPdfs = null }) { order, name ->
            askJoinPdfs = null
            vm.joinPdfs(order, name)
        }
    }
    askSplit?.let { file ->
        SplitDialog(file.name, file.size, onDismiss = { askSplit = null }) { partBytes ->
            askSplit = null
            vm.splitSelection(partBytes)
        }
    }
    askOpenAs?.let { file ->
        val local = !Operations.fs.needsCopyToOpen(file.path)
        OpenAsDialog(
            name = file.name,
            builtIn = buildList<Pair<String, () -> Unit>> {
                add("Text, in the editor" to { askOpenAs = null; vm.clearSelection(); onEditAsText(file) })
                // These read the file where it is, so not behind the helper or on a server.
                if (local) add("Archive, to look inside" to { askOpenAs = null; vm.clearSelection(); onBrowseInside(file) })
                if (local) add("Video, in the player" to { askOpenAs = null; vm.clearSelection(); onPlayVideo(file) })
                fun tool(label: String, tool: app.strata.tools.BuiltIn) = add(label to { askOpenAs = null; vm.clearSelection(); onOpenTool(tool, file) })
                tool("Bytes, in the hex editor", app.strata.tools.BuiltIn.HEX)
                tool("Text of any size, for reading", app.strata.tools.BuiltIn.BIGTEXT)
                tool("Table", app.strata.tools.BuiltIn.TABLE)
                tool("Tree, for JSON and XML", app.strata.tools.BuiltIn.TREE)
                tool("Markdown page", app.strata.tools.BuiltIn.MARKDOWN)
                tool("Database", app.strata.tools.BuiltIn.DATABASE)
                tool("PDF", app.strata.tools.BuiltIn.PDF)
                tool("Web page", app.strata.tools.BuiltIn.HTML)
                tool("Music, in the player", app.strata.tools.BuiltIn.AUDIO)
                tool("E-book (EPUB)", app.strata.tools.BuiltIn.EPUB)
                tool("Comic book", app.strata.tools.BuiltIn.COMIC)
            },
            onOther = { kind -> askOpenAs = null; vm.clearSelection(); vm.openFile(file, kind.mime) },
            onDismiss = { askOpenAs = null },
        )
    }
    askDrop?.let { (paths, folder) ->
        DropDialog(paths.size, folder.label, onDismiss = { askDrop = null }) { move ->
            askDrop = null
            vm.dropInto(paths, folder.path, move)
        }
    }
    askDate?.let { from -> ChangeDateDialog(from, onDismiss = { askDate = null }) { time -> askDate = null; vm.changeDate(time) } }
    quickLook?.let { one ->
        QuickLookDialog(
            one,
            onDismiss = { quickLook = null },
            onOpen = { quickLook = null; vm.clearSelection(); if (one.isDirectory) vm.open(one.path) else if (!onOpenBuiltIn(one)) vm.openFile(one) },
            onDetails = { quickLook = null; properties = listOf(one) },
        )
    }
    askOrganise?.let { selected -> OrganiseDialog(selected, onDismiss = { askOrganise = null }) { by -> askOrganise = null; vm.organise(by) } }
    if (askHideNames) HidePatternsDialog(state.options.hide, onDismiss = { askHideNames = false }) { askHideNames = false; vm.setHidePatterns(it) }
    if (askTags) {
        val picked = tab.selection
        if (picked.isEmpty()) {
            askTags = false
        } else {
            TagDialog(
                count = picked.size,
                ticked = { colour -> picked.all { (state.tags[it] ?: 0) and (1 shl colour) != 0 } },
                onToggle = { colour, on -> haptics.tick(); vm.setTag(colour, on) },
                onDismiss = { askTags = false; if (swipedAway) vm.clearSelection(); swipedAway = false },
            )
        }
    }
    if (askResize > 0) {
        ResizeDialog(askResize, onDismiss = { askResize = 0 }) { side ->
            askResize = 0
            vm.resizePictures(side)
        }
    }
    if (askShred) {
        ShredDialog(
            count = tab.selection.size,
            onDismiss = { askShred = false },
            onConfirm = { askShred = false; vm.shredSelection() },
        )
    }
}

/** "12 folders, 30 files", "1 file" or "Empty": what the folder holds, under its name at the bottom. */
private fun holdsLine(entries: List<FileEntry>): String {
    if (entries.isEmpty()) return "Empty"
    val folders = entries.count { it.isDirectory }
    val files = entries.size - folders
    fun n(count: Int, one: String) = if (count == 1) "1 $one" else "$count ${one}s"
    return listOfNotNull(folders.takeIf { it > 0 }?.let { n(it, "folder") }, files.takeIf { it > 0 }?.let { n(it, "file") }).joinToString(", ")
}

/** True inside a title bar placed at the bottom of the screen. */
private val LocalBarBelow = androidx.compose.runtime.staticCompositionLocalOf { false }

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
    /** Bigger (+1) or smaller (-1) rows and tiles: the same as pinching. */
    onResize: (Int, Boolean) -> Unit = { _, _ -> },
    /** Gives the open folder its own view and sort order, or takes them away. */
    onOwnLook: (Boolean) -> Unit = {},
    onHideNames: () -> Unit = {},
    onOrganise: (() -> Unit)? = null,
    onPinFolder: () -> Unit = {},
    onCopyPath: () -> Unit = {},
    onAnalyze: (() -> Unit)? = null,
    /** Saves the text on the clipboard as a new file here. */
    onPasteText: () -> Unit = {},
    /** Null without a second pane. */
    onCompare: (() -> Unit)? = null,
    onSync: (() -> Unit)? = null,
) {
    val tab = state.active
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val motion = LocalMotion.current
    val inSearchField = searching && tab.search == null
    TopAppBar(
        colors = skinTopBarColors(transparent = true),
        // At the bottom the bar keeps clear of the gesture bar instead of the status bar.
        windowInsets = if (LocalBarBelow.current) WindowInsets(0) else TopAppBarDefaults.windowInsets,
        // Lower and quieter at the bottom, as MiXplorer's, so it doesn't crowd the files.
        expandedHeight = if (LocalBarBelow.current) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
        navigationIcon = { IconButton(onClick = onMenu) { PackIcon(IconRole.MENU, Icons.Filled.Menu, contentDescription = "Menu") } },
        title = {
            // The title gives way to the search field, which takes the keyboard as it arrives.
            AnimatedContent(targetState = inSearchField, transitionSpec = { fadeSwitch(motion) }, label = "search field") { field ->
                if (field) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    OutlinedTextField(
                        value = tab.filter,
                        onValueChange = onFilter,
                        placeholder = { Text("Filter this folder") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearchDeep() }),
                        // The skin picks the field's shape, and its colours follow the bar it sits on.
                        shape = if (LocalSkin.current.skin.bars.searchPill) CircleShape else OutlinedTextFieldDefaults.shape,
                        colors = LocalSkin.current.colors.let { c ->
                            OutlinedTextFieldDefaults.colors(
                                focusedTextColor = c.searchText,
                                unfocusedTextColor = c.searchText,
                                cursorColor = c.barMark,
                                focusedBorderColor = c.barMark,
                                unfocusedBorderColor = c.barQuiet.copy(alpha = 0.6f),
                                focusedPlaceholderColor = c.barQuiet,
                                unfocusedPlaceholderColor = c.barQuiet,
                            )
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                } else {
                    if (LocalBarBelow.current) {
                        // At the bottom, as MiXplorer's: the folder's name over what it holds.
                        Column {
                            androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                                AnimatedText(barTitle(tabTitle(tab, state.root)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            // Nothing to say while it loads or when it couldn't be read.
                            val holds = if (tab.loading || tab.error != null) "" else remember(tab.shown) { holdsLine(tab.shown) }
                            if (holds.isNotEmpty()) {
                                Text(holds, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.barQuiet, maxLines = 1)
                            }
                        }
                    } else {
                        AnimatedText(barTitle(tabTitle(tab, state.root)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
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
            // Shortcuts chosen under Settings › Customise sit before Sort.
            if (!inSearchField) {
                val marked = Paths.normalize(tab.path) in state.bookmarks
                for (shortcut in app.strata.settings.Customise.titleIcons) {
                    when (shortcut) {
                        app.strata.settings.TitleIcon.REFRESH -> IconButton(onClick = onRefresh) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh") }
                        app.strata.settings.TitleIcon.NEW_TAB -> IconButton(onClick = onNewTab) { Icon(Icons.Outlined.Tab, contentDescription = "New tab") }
                        app.strata.settings.TitleIcon.BOOKMARK -> IconButton(onClick = onToggleBookmark) {
                            Icon(if (marked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, contentDescription = if (marked) "Remove bookmark" else "Bookmark")
                        }
                        app.strata.settings.TitleIcon.GO_TO -> IconButton(onClick = onGoTo) { Icon(Icons.Outlined.FolderOpen, contentDescription = "Go to folder") }
                        app.strata.settings.TitleIcon.NEW_FILE -> IconButton(onClick = onNewFile) { Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = "New file") }
                    }
                }
            }
            if (!inSearchField) {
                IconButton(onClick = { sortMenu = true }) {
                    PackIcon(IconRole.SORT, Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort and view")
                }
            }
            var viewOptions by remember { mutableStateOf(false) }
            if (viewOptions) ViewOptionsDialog(state.viewFor(tab), onResize = onResize, onDismiss = { viewOptions = false })
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                val options = state.optionsFor(tab)
                val view = state.viewFor(tab)
                // Kept short: the views and the sort keys are rows of small buttons, the switches slim lines.
                MenuLabel("View \u00b7 ${view.label}")
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 8.dp).widthIn(max = 300.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
                    for (mode in ViewMode.entries) {
                        MenuChoice(viewIcon(mode), mode.label, view == mode) { onViewMode(mode); sortMenu = false }
                    }
                    // Icon size, text size, spacing, thumbnails and more, as in Finder's View Options.
                    MenuChoice(Icons.Outlined.Tune, "View options", false, answer = false) { sortMenu = false; viewOptions = true }
                }
                MenuLabel("Sort")
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
                    for ((key, label) in listOf(SortKey.NAME to "Name", SortKey.DATE to "Date", SortKey.SIZE to "Size", SortKey.TYPE to "Type")) {
                        val on = options.sortKey == key
                        // A second tap on the chosen key turns the order round, as on a table's column title.
                        SortChip(label, on, options.descending) {
                            onOptions(if (on) options.copy(descending = !options.descending) else options.copy(sortKey = key))
                        }
                    }
                }
                // Shuffle puts the list in a chance order; another tap deals a new one.
                Row(Modifier.padding(horizontal = 8.dp).padding(top = 2.dp)) {
                    SortChip("Shuffle", options.sortKey == SortKey.SHUFFLE, false, shuffle = true) {
                        onOptions(options.copy(sortKey = SortKey.SHUFFLE, descending = false, shuffleSeed = System.nanoTime()))
                    }
                }
                HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 2.dp))
                CheckItem("Group by ${when (options.sortKey) { SortKey.NAME -> "first letter"; SortKey.SIZE -> "size"; SortKey.TYPE -> "type"; else -> "day" }}", options.grouped) {
                    onOptions(options.copy(grouped = !options.grouped)); sortMenu = false
                }
                CheckItem("Folders first", options.foldersFirst) {
                    onOptions(options.copy(foldersFirst = !options.foldersFirst)); sortMenu = false
                }
                CheckItem("Hidden files", options.showHidden) {
                    onOptions(options.copy(showHidden = !options.showHidden)); sortMenu = false
                }
                CheckItem(if (options.hide.isEmpty()) "Hide by name…" else "Hide by name (${options.hide.size})…", null) { sortMenu = false; onHideNames() }
                // Folders that show what is inside them. Single folders can differ: Folder look, or a .strata file.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val previews = remember(app.strata.skin.FolderLooks.version) { PreviewChoice.everywhere(ctx) }
                CheckItem("Previews", previews) {
                    PreviewChoice.setEverywhere(ctx, !previews); sortMenu = false
                }
                if (tab.search == null) {
                    // Ticked: view, sort key and direction chosen here stay with this folder.
                    CheckItem("This folder only", state.lookOf(tab) != null) {
                        onOwnLook(state.lookOf(tab) == null); sortMenu = false
                    }
                }
            }
            IconButton(onClick = { moreMenu = true }) { PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More") }
            // Termux opens a terminal in this folder, once Strata may send it commands.
            val menuContextOuter = androidx.compose.ui.platform.LocalContext.current
            var termuxHelp by remember { mutableStateOf(false) }
            var termuxDir by remember { mutableStateOf("") }
            val termuxPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) runCatching { app.strata.shell.Termux.openFolder(menuContextOuter, termuxDir) }.onFailure { termuxHelp = true } else termuxHelp = true
            }
            fun onTermux(dir: String) {
                termuxDir = dir
                if (app.strata.shell.Termux.permitted(menuContextOuter)) runCatching { app.strata.shell.Termux.openFolder(menuContextOuter, dir) }.onFailure { termuxHelp = true }
                else termuxPermission.launch(app.strata.shell.Termux.PERMISSION)
            }
            if (termuxHelp) app.strata.shell.TermuxHelpDialog { termuxHelp = false }
            // What the menu can do here. The person can hide items and change their order (Edit menu), as in MiXplorer.
            val marked = Paths.normalize(tab.path) in state.bookmarks
            // Simple mode leaves the advanced items out (see AppSettings); Power shows them all.
            val power = app.strata.settings.AppSettings.power
            var taskFrom by remember { mutableStateOf<String?>(null) }
            val menuEntries = buildList {
                add(MenuEntry("newTab", "New tab", Icons.Outlined.Tab, 0, onNewTab))
                add(MenuEntry("newFile", "New file", Icons.AutoMirrored.Outlined.NoteAdd, 0, onNewFile))
                if (tab.search == null && power) add(MenuEntry("pasteText", "Paste as file", Icons.Outlined.ContentPaste, 0, onPasteText))
                if (tab.search == null && app.strata.settings.Features.on(app.strata.settings.Feature.LOCKED) && !app.strata.net.Unlocked.has(tab.path) && tab.path != app.strata.net.Net.ROOT) add(MenuEntry("newLocked", "New encrypted folder", Icons.Outlined.Lock, 0) { app.strata.net.Unlocked.making = tab.path })
                if (tab.search == null) add(MenuEntry("download", "Download from a link", Icons.Outlined.Download, 0) { LinkAsk.open = true })
                if (power) add(MenuEntry("goTo", "Go to folder", Icons.Outlined.FolderOpen, 1, onGoTo))
                add(MenuEntry("bookmark", if (marked) "Remove bookmark" else "Bookmark", if (marked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, 1, onToggleBookmark))
                if (marked) add(MenuEntry("bookmarkGroup", "Bookmark group…", Icons.Outlined.Bookmarks, 1) { bookmarkGrouping = tab.path })
                if (tab.search == null) {
                    if (power) add(MenuEntry("copyPath", "Copy path", Icons.Outlined.ContentCopy, 1, onCopyPath))
                    add(MenuEntry("pin", "Home shortcut", Icons.Outlined.AddToHomeScreen, 1, onPinFolder))
                    if (onAnalyze != null && app.strata.settings.Features.on(app.strata.settings.Feature.ANALYSER)) add(MenuEntry("analyse", "Storage use", Icons.Outlined.DonutLarge, 2, onAnalyze))
                    if (onOrganise != null) add(MenuEntry("organise", "Organise", Icons.Outlined.CreateNewFolder, 2, onOrganise))
                    if (onCompare != null && power && app.strata.settings.Features.on(app.strata.settings.Feature.COMPARE)) add(MenuEntry("compare", "Compare panes", Icons.Outlined.Compare, 2, onCompare))
                    if (power) add(MenuEntry("task", "Schedule a task…", Icons.Outlined.Schedule, 2) { taskFrom = Paths.real(tab.path) })
                    if (onSync != null && power) add(MenuEntry("sync", "Sync panes", Icons.Outlined.Sync, 2, onSync))
                    if (power && !RoutingFileSystem.isRemote(tab.path)) {
                        add(MenuEntry("terminal", "Terminal here", Icons.Outlined.Terminal, 2) { app.strata.shell.ShellNav.terminal(Paths.real(tab.path)) })
                        if (app.strata.shell.Termux.installed(menuContextOuter)) add(MenuEntry("termux", "Open in Termux", Icons.Outlined.Terminal, 2) { onTermux(Paths.real(tab.path)) })
                    }
                }
                add(MenuEntry("refresh", "Refresh", Icons.Outlined.Refresh, 3, onRefresh))
            }
            val menuContext = androidx.compose.ui.platform.LocalContext.current
            taskFrom?.let { from ->
                app.strata.ops.TaskDialog(from, onDismiss = { taskFrom = null }, onDone = {
                    taskFrom = null
                    android.widget.Toast.makeText(menuContext, "$it Settings lists it.", android.widget.Toast.LENGTH_LONG).show()
                })
            }
            var editMenu by remember { mutableStateOf(false) }
            if (editMenu) MenuEditDialog("browser", menuEntries, onDismiss = { editMenu = false })
            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                val arranged = MenuLayout.arrange(menuContext, "browser", menuEntries)
                // In its own order the menu is grouped by dividers; a rearranged one is a plain list.
                val grouped = !MenuLayout.isChanged(menuContext, "browser")
                arranged.forEachIndexed { index, entry ->
                    if (grouped && index > 0 && arranged[index - 1].group != entry.group) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    MenuItem(entry.label, entry.icon) { moreMenu = false; entry.onClick() }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                MenuItem("Edit menu…", Icons.Outlined.Tune) { moreMenu = false; editMenu = true }
            }
        },
    )
}

private fun tabTitle(tab: TabState, root: String): String = when {
    tab.search != null -> tab.search.title ?: "Search"
    Paths.normalize(tab.path) == Paths.normalize(root) -> "Internal storage"
    Paths.normalize(tab.path) == "/" -> "Device"
    else -> Paths.name(tab.path)
}

/** A menu row with its icon in front, in the colour of the text beside it. */
@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    // Slim rows: a menu should not cover half the screen. With large text a row grows instead of cutting its words short.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = if (big) Modifier.heightIn(min = 48.dp).widthIn(max = 300.dp) else Modifier.height(40.dp).widthIn(max = 230.dp),
    )
}

@Composable
private fun CheckItem(label: String, checked: Boolean?, onClick: () -> Unit) {
    // Slim, like the other menus.
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1) },
        onClick = onClick,
        trailingIcon = { if (checked == true) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) },
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = Modifier.height(40.dp).widthIn(min = 200.dp, max = 250.dp)
            .semantics { if (checked != null) { role = Role.Checkbox; toggleableState = ToggleableState(checked) } },
    )
}

/** A small heading inside a menu. */
@Composable
private fun MenuLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 4.dp),
    )
}

/** One of a row of icon buttons in a menu, lit when chosen. A long press says what it is. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MenuChoice(icon: ImageVector, label: String, on: Boolean, answer: Boolean = true, onClick: () -> Unit) {
    val accent = LocalSkin.current.colors.accent
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(
        Modifier.size(36.dp).clip(Corner.ROW.shape)
            .background(if (on) accent.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = { android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show() })
            .semantics { contentDescription = label; if (answer) { role = Role.RadioButton; selected = on } else role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** A sort key in the menu's row: lit when chosen, with an arrow for the order. */
@Composable
private fun SortChip(label: String, on: Boolean, descending: Boolean, shuffle: Boolean = false, onClick: () -> Unit) {
    val accent = LocalSkin.current.colors.accent
    Row(
        Modifier.height(32.dp).clip(Corner.ROW.shape)
            .background(if (on) accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            // In words, as the arrow would be read out as "upwards arrow".
            .semantics { contentDescription = if (on && !shuffle) "$label, ${if (descending) "descending" else "ascending"}" else label; role = Role.RadioButton; selected = on }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = if (on) accent else MaterialTheme.colorScheme.onSurface)
        if (on && !shuffle) Text(if (descending) " ↓" else " ↑", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = accent)
    }
}

private fun viewIcon(mode: ViewMode): ImageVector = when (mode) {
    ViewMode.LIST -> Icons.AutoMirrored.Outlined.List
    ViewMode.COMPACT -> Icons.AutoMirrored.Outlined.ViewList
    ViewMode.DETAILS -> Icons.Outlined.TableRows
    ViewMode.GRID -> Icons.Outlined.GridView
    ViewMode.GALLERY -> Icons.Outlined.PhotoLibrary
    ViewMode.MINIMAL -> Icons.Outlined.Reorder
    ViewMode.WRAPPED -> Icons.AutoMirrored.Outlined.WrapText
}

/** What the bottom bar offers while files are selected: the common actions as buttons, the rest under More. */
private class SelectionActions(val quick: List<MenuEntry>, val more: List<MenuEntry>, val menuName: String, val everything: List<MenuEntry>)

/** What sits along the selection bar until the person arranges it: copy, move, rename, share and delete. */
private val DEFAULT_DOCK = setOf("copy", "cut", "rename", "share", "delete")

/** The archive being tested, shown in [app.strata.tools.ArchiveTestDialog]. */
private var archiveTest by mutableStateOf<FileEntry?>(null)
/** The script being run in Termux. */
private var termuxRun by mutableStateOf<FileEntry?>(null)

/** The archive being converted to another format, asked about in [CompressDialog]. */
private var archiveConvert by mutableStateOf<FileEntry?>(null)

/** The bookmarked folder whose group is being chosen. */
private var bookmarkGrouping by mutableStateOf<String?>(null)

/** Filled by [SelectionBar], which knows what fits the selection, and drawn by [SelectionDock] at the bottom. */
private var selectionActions by mutableStateOf<SelectionActions?>(null)

@Composable
private fun SelectionDock(actions: SelectionActions) {
    val colors = LocalSkin.current.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var editMenu by remember { mutableStateOf(false) }
    if (editMenu) MenuEditDialog(actions.menuName, actions.everything, onDismiss = { editMenu = false }, dock = DEFAULT_DOCK)
    androidx.compose.material3.Surface(color = colors.bar, contentColor = colors.barText) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp)) {
            @Composable
            fun button(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
                Column(
                    modifier.clip(Corner.ROW.shape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, contentDescription = null, tint = colors.barText)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = colors.barText, maxLines = 1)
                }
            }
            for (entry in actions.quick) button(entry.label, entry.icon, Modifier.weight(1f), entry.onClick)
            Box(Modifier.weight(1f)) {
                button("More", Icons.Filled.MoreVert, Modifier.fillMaxWidth()) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val arranged = MenuLayout.arrange(context, actions.menuName, actions.more)
                    val grouped = !MenuLayout.isChanged(context, actions.menuName)
                    arranged.forEachIndexed { index, entry ->
                        if (grouped && index > 0 && arranged[index - 1].group != entry.group) HorizontalDivider(Modifier.padding(vertical = 2.dp))
                        MenuItem(entry.label, entry.icon) { menu = false; entry.onClick() }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 2.dp))
                    MenuItem("Arrange…", Icons.Outlined.Tune) { menu = false; editMenu = true }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    dock: (SelectionActions) -> Unit,
    count: Int,
    hasOtherPane: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    /** Null when no folder is selected. */
    onColour: (() -> Unit)?,
    onDelete: () -> Unit,
    onSendToOther: (move: Boolean) -> Unit,
    /** These are null when they don't fit what is selected. */
    onOpenWith: (() -> Unit)?,
    onEditText: (() -> Unit)?,
    onExtract: (() -> Unit)?,
    /** Null unless one archive is selected. */
    onTestArchive: (() -> Unit)? = null,
    onRunTermux: (() -> Unit)? = null,
    onConvertArchive: (() -> Unit)? = null,
    onExplore: (() -> Unit)? = null,
    /** Null unless exactly two files are selected. */
    onCompare: (() -> Unit)? = null,
    onCompress: () -> Unit,
    onBatchRename: (() -> Unit)?,
    onShare: (() -> Unit)?,
    /** Null when nothing is selected. */
    onNearby: (() -> Unit)? = null,
    /** Null when no file is selected. */
    onVault: (() -> Unit)? = null,
    onProperties: () -> Unit,
    onInvert: () -> Unit = {},
    onSelectByName: () -> Unit = {},
    /** Null with fewer than two selected: there is nothing between one item. */
    onSelectBetween: (() -> Unit)? = null,
    onSameType: () -> Unit = {},
    onOnlyFiles: () -> Unit = {},
    /** Whether everything selected is pinned already, and the action that pins or unpins. Null in search results. */
    onPinTop: Pair<Boolean, () -> Unit>? = null,
    onChangeDate: (() -> Unit)? = null,
    onQuickLook: (() -> Unit)? = null,
    /** Null unless every selected file is a song whose tags can be changed. */
    onEditTags: (() -> Unit)? = null,
    onPlaylist: (() -> Unit)? = null,
    onPrint: (() -> Unit)? = null,
    onSendLink: (() -> Unit)? = null,
    onLocalSend: (() -> Unit)? = null,
    onCast: (() -> Unit)? = null,
    onWriteChecksums: (() -> Unit)? = null,
    onCheckChecksums: (() -> Unit)? = null,
    onOrganise: (() -> Unit)? = null,
    onCopyPath: () -> Unit = {},
    onCopyName: () -> Unit = {},
    /** Null unless only cloud or server files are selected; true when all of them are kept already. */
    onOffline: Pair<Boolean, () -> Unit>? = null,
    /** Null unless one item on a cloud that makes links is selected. */
    onCopyLink: (() -> Unit)? = null,
    /** Null unless one folder is selected. */
    onPin: (() -> Unit)? = null,
    /** These are null when they don't fit what is selected. */
    onLock: (() -> Unit)? = null,
    onOpenLocked: (() -> Unit)? = null,
    onLockFor: (() -> Unit)? = null,
    onOpenAge: (() -> Unit)? = null,
    onOpenAs: (() -> Unit)? = null,
    onResize: (() -> Unit)? = null,
    /** True when everything selected is a favourite already. */
    allFavourites: Boolean = false,
    onFavourite: () -> Unit = {},
    onTags: () -> Unit = {},
    onSplit: (() -> Unit)? = null,
    onJoin: (() -> Unit)? = null,
    /** Null unless two or more PDFs are selected. */
    onJoinPdfs: (() -> Unit)? = null,
    onShred: (() -> Unit)? = null,
    /** Null unless something picked can be hidden (or, for [onUnhide], shown again). */
    onHide: (() -> Unit)? = null,
    onUnhide: (() -> Unit)? = null,
) {
    TopAppBar(
        colors = skinTopBarColors(transparent = true),
        // At the bottom the bar keeps clear of the gesture bar instead of the status bar.
        windowInsets = if (LocalBarBelow.current) WindowInsets(0) else TopAppBarDefaults.windowInsets,
        // Lower and quieter at the bottom, as MiXplorer's, so it doesn't crowd the files.
        expandedHeight = if (LocalBarBelow.current) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
        navigationIcon = { IconButton(onClick = onClose) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Clear selection") } },
        title = { AnimatedText(barTitle("$count selected"), maxLines = 1) },
        actions = {
            IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, contentDescription = "Select all") }
            // Every action the menu can hold, with the ones that fit this selection ready to run. The person
            // chooses which show and in what order (Edit menu…); Simple mode starts from a short list.
            val all: List<Pair<MenuEntry, Boolean>> = listOf(
                MenuEntry("copy", "Copy", Icons.Filled.ContentCopy, 0) { onCopy() } to (true),
                MenuEntry("cut", "Move", Icons.Filled.ContentCut, 0) { onCut() } to (true),
                MenuEntry("selectAll", "Select all", Icons.Filled.SelectAll, 0) { onSelectAll() } to (true),
                MenuEntry("invert", "Invert", Icons.Outlined.FlipToBack, 0) { onInvert() } to (true),
                MenuEntry("selectByName", "Select by name", Icons.Outlined.Rule, 0) { onSelectByName() } to (true),
                MenuEntry("selectBetween", "Select between", Icons.Outlined.UnfoldMore, 0) { onSelectBetween?.invoke() } to (onSelectBetween != null),
                MenuEntry("sameType", "Same type", Icons.Outlined.FilterAlt, 0) { onSameType() } to (true),
                MenuEntry("onlyFiles", "Only files", Icons.AutoMirrored.Outlined.InsertDriveFile, 0) { onOnlyFiles() } to (true),
                MenuEntry("quickLook", "Quick look", Icons.Outlined.RemoveRedEye, 1) { onQuickLook?.invoke() } to (onQuickLook != null),
                MenuEntry("rename", "Rename", Icons.Filled.DriveFileRenameOutline, 1) { onRename() } to (count == 1),
                MenuEntry("renameAll", "Rename all", Icons.Outlined.FormatListNumbered, 1) { onBatchRename?.invoke() } to (onBatchRename != null),
                MenuEntry("openWith", "Open with", Icons.AutoMirrored.Outlined.OpenInNew, 1) { onOpenWith?.invoke() } to (onOpenWith != null),
                MenuEntry("openAs", "Open as", Icons.Outlined.Category, 1) { onOpenAs?.invoke() } to (onOpenAs != null),
                MenuEntry("editText", "Edit as text", Icons.Outlined.EditNote, 1) { onEditText?.invoke() } to (onEditText != null),
                MenuEntry("songTags", "Edit song tags", Icons.Outlined.MusicNote, 1) { onEditTags?.invoke() } to (onEditTags != null),
                MenuEntry("playlist", "Add to a playlist", Icons.AutoMirrored.Outlined.PlaylistAdd, 1) { onPlaylist?.invoke() } to (onPlaylist != null),
                MenuEntry("print", "Print", Icons.Outlined.Print, 2) { onPrint?.invoke() } to (onPrint != null),
                MenuEntry("localSend", "LocalSend", Icons.Outlined.Devices, 2) { onLocalSend?.invoke() } to (onLocalSend != null),
                MenuEntry("cast", "Play on a TV", Icons.Outlined.Tv, 2) { onCast?.invoke() } to (onCast != null),
                MenuEntry("sendLink", "Send by link", Icons.Outlined.QrCode2, 2) { onSendLink?.invoke() } to (onSendLink != null),
                MenuEntry("checksumCheck", "Check the files", Icons.Outlined.FactCheck, 4) { onCheckChecksums?.invoke() } to (onCheckChecksums != null),
                MenuEntry("checksumWrite", "Write checksums", Icons.Outlined.FactCheck, 4) { onWriteChecksums?.invoke() } to (onWriteChecksums != null),
                MenuEntry("share", "Share", Icons.Outlined.Share, 2) { onShare?.invoke() } to (onShare != null),
                MenuEntry("nearby", "Quick Share", Icons.Outlined.Devices, 2) { onNearby?.invoke() } to (onNearby != null),
                MenuEntry("copyLink", "Share link", Icons.Filled.Link, 2) { onCopyLink?.invoke() } to (onCopyLink != null),
                MenuEntry("offline", if (onOffline?.first == true) "Remove offline copy" else "Keep offline", Icons.Filled.DownloadForOffline, 2) { onOffline?.second?.invoke() } to (onOffline != null),
                MenuEntry("favourite", if (allFavourites) "Unfavourite" else "Favourite", Icons.Outlined.StarBorder, 3) { onFavourite() } to (true),
                MenuEntry("tags", "Tags", Icons.AutoMirrored.Outlined.Label, 3) { onTags() } to (true),
                MenuEntry("pinTop", if (onPinTop?.first == true) "Unpin" else "Pin to top", Icons.Outlined.PushPin, 3) { onPinTop?.second?.invoke() } to (onPinTop != null),
                MenuEntry("changeDate", "Change date", Icons.Outlined.EditCalendar, 3) { onChangeDate?.invoke() } to (onChangeDate != null),
                MenuEntry("organise", "Organise", Icons.Outlined.CreateNewFolder, 4) { onOrganise?.invoke() } to (onOrganise != null),
                MenuEntry("hide", "Hide", Icons.Outlined.VisibilityOff, 3) { onHide?.invoke() } to (onHide != null),
                MenuEntry("unhide", "Unhide", Icons.Outlined.Visibility, 3) { onUnhide?.invoke() } to (onUnhide != null),
                MenuEntry("colour", "Folder look", Icons.Filled.Palette, 3) { onColour?.invoke() } to (onColour != null),
                MenuEntry("pin", "Home shortcut", Icons.Outlined.AddToHomeScreen, 3) { onPin?.invoke() } to (onPin != null),
                MenuEntry("explore", "Explore", Icons.Outlined.FolderOpen, 4) { onExplore?.invoke() } to (onExplore != null),
                MenuEntry("extract", "Extract here", Icons.Outlined.Unarchive, 4) { onExtract?.invoke() } to (onExtract != null),
                MenuEntry("testArchive", "Test archive", Icons.Outlined.FactCheck, 4) { onTestArchive?.invoke() } to (onTestArchive != null),
                MenuEntry("runTermux", "Run in Termux", Icons.Outlined.Terminal, 4) { onRunTermux?.invoke() } to (onRunTermux != null),
                MenuEntry("convertArchive", "Convert", Icons.Outlined.Transform, 4) { onConvertArchive?.invoke() } to (onConvertArchive != null),
                MenuEntry("compress", "Compress", Icons.Outlined.Archive, 4) { onCompress() } to (true),
                MenuEntry("compare", "Compare", Icons.Outlined.Compare, 4) { onCompare?.invoke() } to (onCompare != null && app.strata.settings.Features.on(app.strata.settings.Feature.COMPARE)),
                MenuEntry("resize", "Smaller copies", Icons.Outlined.PhotoSizeSelectLarge, 4) { onResize?.invoke() } to (onResize != null),
                MenuEntry("joinPdfs", "Join PDFs", Icons.Outlined.PictureAsPdf, 4) { onJoinPdfs?.invoke() } to (app.strata.settings.Features.on(app.strata.settings.Feature.JOIN_PDF) && onJoinPdfs != null),
                MenuEntry("join", "Join parts", Icons.Outlined.CallMerge, 4) { onJoin?.invoke() } to (onJoin != null),
                MenuEntry("split", "Split", Icons.Outlined.CallSplit, 4) { onSplit?.invoke() } to (onSplit != null),
                MenuEntry("openLocked", "Unlock", Icons.Outlined.LockOpen, 5) { onOpenLocked?.invoke() } to (onOpenLocked != null),
                MenuEntry("openAge", "Unlock with my key", Icons.Outlined.LockOpen, 5) { onOpenAge?.invoke() } to (onOpenAge != null),
                MenuEntry("lock", "Lock", Icons.Outlined.Lock, 5) { onLock?.invoke() } to (onLock != null),
                MenuEntry("lockFor", "Lock for a person", Icons.Outlined.Lock, 5) { onLockFor?.invoke() } to (onLockFor != null),
                MenuEntry("vault", "Move to vault", Icons.Outlined.Shield, 5) { onVault?.invoke() } to (onVault != null && app.strata.settings.Features.on(app.strata.settings.Feature.VAULT)),
                MenuEntry("delete", "Delete", Icons.Filled.Delete, 5) { onDelete() } to (true),
                MenuEntry("shred", "Shred", Icons.Outlined.DeleteForever, 5) { onShred?.invoke() } to (onShred != null),
                MenuEntry("copyPath", if (count == 1) "Copy path" else "Copy paths", Icons.Outlined.ContentCopy, 6) { onCopyPath() } to (true),
                MenuEntry("copyName", if (count == 1) "Copy name" else "Copy names", Icons.Outlined.TextFields, 6) { onCopyName() } to (true),
                MenuEntry("toOther", "Copy to pane", Icons.AutoMirrored.Outlined.ArrowForward, 6) { onSendToOther(false) } to (hasOtherPane),
                MenuEntry("moveOther", "Move to pane", Icons.AutoMirrored.Outlined.ArrowForward, 6) { onSendToOther(true) } to (hasOtherPane),
                MenuEntry("properties", "Properties", Icons.Outlined.Info, 7) { onProperties() } to (true),
            )
            // Simple and Power each keep their own arrangement of the More menu.
            val menuName = if (app.strata.settings.AppSettings.power) "selection" else "selection.simple"
            val fits = all.filter { it.second }.map { it.first }
            fun fit(id: String) = fits.firstOrNull { it.id == id }
            // Along the bottom: what the person placed on the bar (at first copy, move, rename, share and delete),
            // in the menu's order. Rename stands in for Rename all with several files; Details for Share
            // when nothing can be shared. Buttons that don't fit the selection are left out.
            val selContext = androidx.compose.ui.platform.LocalContext.current
            val onBar = MenuLayout.dock(selContext, menuName, DEFAULT_DOCK)
            val quick = MenuLayout.arrange(selContext, menuName, all.map { it.first }, all = true)
                .filter { it.id in onBar }
                .mapNotNull { e ->
                    when {
                        fit(e.id) != null -> fit(e.id)
                        e.id == "rename" && "renameAll" !in onBar -> fit("renameAll")
                        e.id == "share" && "properties" !in onBar -> fit("properties")
                        else -> null
                    }
                }
                .map { MenuEntry(it.id, shortLabel(it), it.icon, 0, it.onClick) }
            val shown = quick.map { it.id }.toSet() + "selectAll"
            androidx.compose.runtime.SideEffect {
                dock(SelectionActions(quick, fits.filter { it.id !in shown }, menuName, all.map { it.first }))
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(
    state: BrowserState,
    companionId: Long?,
    onFocus: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onNew: () -> Unit,
    onDuplicate: (Long) -> Unit,
    onCloseOthers: (Long) -> Unit,
    onMove: (Long, Int) -> Unit = { _, _ -> },
    onCloseBeside: (Long, right: Boolean) -> Unit = { _, _ -> },
    onPin: (Long) -> Unit = {},
    /** Brings back the tab closed last; null when none was closed. */
    onReopen: (() -> Unit)? = null,
) {
    val haptics = LocalHaptics.current
    val carry = LocalCarry.current
    // Hold a tab and slide it to move it along the strip; let go without sliding for its menu.
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val widths = remember { HashMap<Long, Int>() }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    val skin = LocalSkin.current
    val colors = skin.colors
    val motion = LocalMotion.current
    val shape = pillShape
    // The open tab's highlight is one pill that slides from tab to tab (a small lens on glass).
    val sliding = motion.enabled && skin.skin.glass.slidingTabs
    val pill = rememberTabPillState()
    val selected = state.tabs.indexOfFirst { it.id == state.activeId }.coerceAtLeast(0)
    LaunchedEffect(state.tabs.size) { pill.keep(state.tabs.size) }
    Box(Modifier.fillMaxWidth().background(colors.parts[Part.TAB_BAR] ?: Color.Transparent).clipToBounds().tabPillOrigin(pill)) {
        if (sliding) {
            SlidingTabPill(
                state = pill,
                selected = selected,
                backdrop = if (glassActive()) GlassHost.backdrop else null,
                shape = shape,
                color = colors.barAccent.copy(alpha = 0.2f),
                restBlur = skin.skin.glass.blur,
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.tabs.forEachIndexed { index, t ->
                key(t.id) {
                    val active = t.id == state.activeId
                    val second = t.id == companionId
                    val edge by animateColorAsState(
                        if (active || second) colors.barAccent else colors.barMuted.copy(alpha = 0.35f), motion.effect(), label = "tab edge",
                    )
                    val label by animateColorAsState(
                        if (active) colors.tabSelected else colors.barMuted, motion.effect(), label = "tab label",
                    )
                    val title = barTitle(tabTitle(t, state.root))
                    val aimed by remember(t.id) {
                        derivedStateOf { carry.spot.let { it is DropSpot.Folder && it.tabId == null && it.path == t.path } }
                    }
                    val dragged = draggingId == t.id
                    val latestIndex by rememberUpdatedState(index)
                    val tabCount by rememberUpdatedState(state.tabs.size)
                    Box(
                        Modifier
                            .zIndex(if (dragged) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (dragged) dragX else 0f
                                if (dragged) { scaleX = 1.05f; scaleY = 1.05f }
                            }
                            .onSizeChanged { widths[t.id] = it.width },
                    ) {
                    Row(
                        Modifier
                            .padding(end = 6.dp)
                            .tabPillSlot(pill, index)
                            .clip(shape)
                            .background(
                                when {
                                    aimed -> colors.barAccent.copy(alpha = 0.45f)
                                    active && !sliding -> colors.barAccent.copy(alpha = 0.2f)
                                    else -> Color.Transparent
                                },
                            )
                            .border(1.dp, edge, shape)
                            // Carried files let go on a tab land in that tab's folder.
                            .dropZone { if (t.search == null) DropSpot.Folder(t.path, title) else null }
                            .pointerInput(t.id) {
                                var moved = 0f
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.longPress()
                                        draggingId = t.id
                                        dragX = 0f
                                        moved = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragX += amount.x
                                        moved += kotlin.math.abs(amount.x)
                                        val step = (widths[t.id] ?: size.width).toFloat() * 0.6f
                                        if (dragX > step && latestIndex < tabCount - 1) {
                                            onMove(t.id, 1)
                                            dragX -= (widths[t.id] ?: size.width).toFloat()
                                        } else if (dragX < -step && latestIndex > 0) {
                                            onMove(t.id, -1)
                                            dragX += (widths[t.id] ?: size.width).toFloat()
                                        }
                                    },
                                    onDragEnd = {
                                        draggingId = null
                                        dragX = 0f
                                        if (moved < 12f) menuFor = t.id
                                    },
                                    onDragCancel = {
                                        // The tap below uses up the finger's lift, so a hold with no slide ends here.
                                        if (draggingId == t.id && moved < 12f) menuFor = t.id
                                        draggingId = null
                                        dragX = 0f
                                    },
                                )
                            }
                            .semantics { onLongClick("Tab menu") { menuFor = t.id; true } }
                            .combinedClickable(onClick = { onFocus(t.id) }, onLongClick = {})
                            .padding(start = 12.dp, end = if (state.tabs.size > 1) 0.dp else 12.dp)
                            .widthIn(max = 180.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelLarge,
                            color = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
                        )
                        // A pinned tab shows its pin where the others have their cross; its menu lets it go or closes it.
                        if (t.pinned) {
                            Icon(
                                Icons.Outlined.PushPin, contentDescription = "Pinned", tint = colors.barMuted,
                                modifier = Modifier.padding(start = 2.dp).padding(6.dp).size(14.dp),
                            )
                        } else if (state.tabs.size > 1) {
                            PackIcon(IconRole.CLOSE, Icons.Filled.Close,
                                contentDescription = "Close tab",
                                tint = colors.barMuted,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClose(t.id) }.padding(horizontal = 12.dp, vertical = 10.dp).size(16.dp),
                            )
                        }
                    }
                    DropdownMenu(expanded = menuFor == t.id, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(text = { Text("Duplicate tab") }, onClick = { menuFor = null; onDuplicate(t.id) })
                        DropdownMenuItem(text = { Text(if (t.pinned) "Unpin tab" else "Pin tab") }, onClick = { menuFor = null; onPin(t.id) })
                        val pins = state.tabs.count { it.pinned }
                        if (index > if (t.pinned) 0 else pins) DropdownMenuItem(text = { Text("Move left") }, onClick = { menuFor = null; onMove(t.id, -1) })
                        if (index < if (t.pinned) pins - 1 else state.tabs.lastIndex) DropdownMenuItem(text = { Text("Move right") }, onClick = { menuFor = null; onMove(t.id, 1) })
                        if (state.tabs.size > 1) {
                            androidx.compose.material3.HorizontalDivider()
                            DropdownMenuItem(text = { Text("Close tab") }, onClick = { menuFor = null; onClose(t.id) })
                            if (state.tabs.any { it.id != t.id && !it.pinned }) {
                                DropdownMenuItem(text = { Text("Close others") }, onClick = { menuFor = null; onCloseOthers(t.id) })
                            }
                            if (state.tabs.take(index).any { !it.pinned }) {
                                DropdownMenuItem(text = { Text("Close to the left") }, onClick = { menuFor = null; onCloseBeside(t.id, false) })
                            }
                            if (state.tabs.drop(index + 1).any { !it.pinned }) {
                                DropdownMenuItem(text = { Text("Close to the right") }, onClick = { menuFor = null; onCloseBeside(t.id, true) })
                            }
                        }
                        onReopen?.let { DropdownMenuItem(text = { Text("Reopen closed tab") }, onClick = { menuFor = null; it() }) }
                    }
                    }
                }
            }
            IconButton(onClick = onNew) { Icon(Icons.Filled.Add, contentDescription = "New tab") }
        }
    }
}

private val SPLIT_HANDLE = 14.dp

/**
 * The line between two panes, with room around it for a finger: drag it to give one pane more width,
 * double-tap it to swap the panes, hold it to share the width evenly again.
 */
@Composable
private fun SplitDivider(stacked: Boolean = false, onDrag: (Float) -> Unit, onSwap: () -> Unit, onReset: () -> Unit) {
    val colors = LocalSkin.current.colors
    val haptics = LocalHaptics.current
    var held by remember { mutableStateOf(false) }
    val latestDrag by rememberUpdatedState(onDrag)
    Box(
        (if (stacked) Modifier.fillMaxWidth().height(SPLIT_HANDLE) else Modifier.fillMaxHeight().width(SPLIT_HANDLE))
            .pointerInput(stacked) {
                if (stacked) {
                    detectVerticalDragGestures(
                        onDragStart = { held = true; haptics.tick() },
                        onDragEnd = { held = false },
                        onDragCancel = { held = false },
                    ) { change, dy ->
                        change.consume()
                        latestDrag(dy)
                    }
                } else {
                    detectHorizontalDragGestures(
                        onDragStart = { held = true; haptics.tick() },
                        onDragEnd = { held = false },
                        onDragCancel = { held = false },
                    ) { change, dx ->
                        change.consume()
                        latestDrag(dx)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onSwap() },
                    onLongPress = { haptics.longPress(); onReset() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val thin = 1.dp
        val thick = if (held) 6.dp else 4.dp
        Box((if (stacked) Modifier.fillMaxWidth().height(thin) else Modifier.fillMaxHeight().width(thin)).background(colors.line))
        Box(
            (if (stacked) Modifier.width(36.dp).height(thick) else Modifier.width(thick).height(36.dp))
                .clip(RoundedCornerShape(50))
                .background(if (held) colors.barAccent else colors.barMuted.copy(alpha = 0.5f)),
        )
    }
}

/** The New folder button: a glass pill in a glass skin, the usual floating button otherwise. It squeezes under a finger. */
@Composable
private fun NewFolderButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, showLabel: Boolean, onClick: () -> Unit, onNewFolder: () -> Unit, onNewFile: () -> Unit, onPasteText: () -> Unit) {
    val skin = LocalSkin.current
    val corner = skin.skin.shape.button.dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.7f, squeezeTo = 0.94f)
    val shape = RoundedCornerShape(press.corner)
    val haptics = LocalHaptics.current
    // Held down, the button offers the other new things instead. Its tap then doesn't also make a folder.
    var menu by remember { mutableStateOf(false) }
    val held = remember { booleanArrayOf(false) }
    val holdTime = LocalViewConfiguration.current.longPressTimeoutMillis
    LaunchedEffect(press.interaction) {
        press.interaction.interactions.collectLatest { interaction ->
            if (interaction is PressInteraction.Press) {
                held[0] = false
                delay(holdTime)
                held[0] = true
                haptics.longPress()
                menu = true
            }
        }
    }
    val tap: () -> Unit = {
        if (held[0]) {
            held[0] = false
        } else {
            onClick()
        }
    }
    Box {
        NewFolderFace(label, icon, showLabel, press, if (showLabel) shape else pillShape, tap)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("New folder") }, onClick = { menu = false; onNewFolder() })
            DropdownMenuItem(text = { Text("New file") }, onClick = { menu = false; onNewFile() })
            DropdownMenuItem(text = { Text("Paste as file") }, onClick = { menu = false; onPasteText() })
        }
    }
}

@Composable
private fun softBar(shape: androidx.compose.ui.graphics.Shape): Modifier =
    Modifier.softRaised(shape, 6.dp).clip(shape).background(LocalSkin.current.colors.bar)

@Composable
private fun NewFolderFace(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, showLabel: Boolean, press: PressFeel, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val backdrop = GlassHost.backdrop
    if (app.strata.skin.softActive()) {
        // Soft raised: a button pressed out of the background, the accent only in its symbol.
        Row(
            Modifier
                .squeeze(press)
                .softRaised(shape, 6.dp)
                .clip(shape)
                .background(skin.colors.background)
                .clickable(interactionSource = press.interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
                .height(56.dp)
                .then(if (showLabel) Modifier.padding(horizontal = 20.dp) else Modifier.width(56.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Icon(icon, contentDescription = if (showLabel) null else label, tint = skin.colors.accent)
            if (showLabel) {
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = skin.colors.text)
            }
        }
    } else if (glassActive() && backdrop != null) {
        Row(
            Modifier
                .squeeze(press)
                .glass(backdrop, shape, overText = true)
                .clip(shape)
                .clickable(
                    interactionSource = press.interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                )
                .height(56.dp)
                .then(if (showLabel) Modifier.padding(horizontal = 20.dp) else Modifier.width(56.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Icon(icon, contentDescription = if (showLabel) null else label, tint = skin.colors.accent)
            if (showLabel) {
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = skin.colors.text)
            }
        }
    } else if (showLabel) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            icon = { Icon(icon, contentDescription = null) },
            text = { Text(label) },
            modifier = Modifier.squeeze(press),
            shape = shape,
            interactionSource = press.interaction,
        )
    } else {
        // A small round button, as in Refile and Files by Google; held, it offers the other new things.
        FloatingActionButton(
            onClick = onClick,
            modifier = Modifier.squeeze(press).size(56.dp),
            shape = shape,
            interactionSource = press.interaction,
        ) { Icon(icon, contentDescription = label) }
    }
}

@Composable
private fun OperationStrip(ops: List<RunningOperation>, waiting: Int) {
    val op = ops.first()
    val several = ops.size > 1
    // Several jobs share one bar: their bytes added up where each knows its total.
    val p = if (several) null else op.progress
    val fraction = if (several) {
        val known = ops.mapNotNull { it.progress }.filter { it.bytesTotal > 0 }
        if (known.size == ops.size) known.sumOf { it.bytesDone }.toFloat() / known.sumOf { it.bytesTotal }.coerceAtLeast(1) else null
    } else if (p == null || p.bytesTotal <= 0) null else p.fraction
    val skinColors = LocalSkin.current.colors
    // The strip sits on the title bar, so its bar takes the bar's standout colour unless the skin names one.
    val barProgress = skinColors.parts[Part.PROGRESS] ?: skinColors.barMark
    val barTrack = skinColors.parts[Part.PROGRESS_TRACK] ?: skinColors.barQuiet.copy(alpha = 0.25f)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val head = if (several) "${ops.size} running at once" else op.title
                Text(
                    if (waiting > 0) "$head  ·  $waiting more queued" else head,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = when {
                    several -> ops.joinToString("  ·  ") { o ->
                        o.title + (o.progress?.takeIf { it.bytesTotal > 0 }?.let { "  ${(it.fraction * 100).toInt()}%" } ?: "")
                    }
                    // Packing and unpacking don't know the number of files ahead.
                    p != null && p.currentName.isNotEmpty() ->
                        (if (p.filesTotal > 0) "${p.filesDone} of ${p.filesTotal}" else "${p.filesDone} done") + "  ·  ${p.currentName}"
                    else -> null
                }
                if (detail != null) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalSkin.current.colors.barQuiet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (several) {
                // Each one can be paused or stopped on its own in Transfers.
                TextButton(onClick = Operations::cancelAll, colors = barTextButtonColors()) { Text("Cancel all") }
            } else {
                if (op.pausable) TextButton(onClick = { Operations.pause(op.id) }, colors = barTextButtonColors()) { Text("Pause") }
                TextButton(onClick = { Operations.cancel(op.id) }, colors = barTextButtonColors()) { Text("Cancel") }
            }
        }
        ProgressLine(
            fraction = fraction,
            color = barProgress,
            trackColor = barTrack,
            modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
        )
    }
}

@Composable
private fun PasteBar(
    clip: Clipboard,
    shelf: List<Clipboard>,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
    onUseShelf: (Int) -> Unit,
    onClearAll: () -> Unit,
    onPasteLinks: () -> Unit = {},
) {
    // A capsule floating over the files, not a slab across the bottom. Sharp-cornered skins keep their corners.
    val shape = pillShape
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)) {
        GlassOrSurface(
            shape = shape,
            color = skinBarColor(),
            ink = { it.barText },
            overText = true,
        ) {
            PasteBarRow(clip, shelf, onPaste, onCancel, onUseShelf, onClearAll, onPasteLinks)
        }
    }
}

@Composable
private fun PasteBarRow(
    clip: Clipboard,
    shelf: List<Clipboard>,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
    onUseShelf: (Int) -> Unit,
    onClearAll: () -> Unit,
    onPasteLinks: () -> Unit = {},
) {
    var shelfMenu by remember { mutableStateOf(false) }
    var pasteMenu by remember { mutableStateOf(false) }
    fun describe(set: Clipboard): String {
        val n = set.paths.size
        return "${if (set.cut) "Move" else "Copy"} ${if (n == 1) Paths.name(set.paths[0]) else "$n items"}"
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${describe(clip)} here",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (shelf.isNotEmpty()) {
            // Sets copied earlier wait on a shelf; any of them can be brought back to paste.
            TextButton(onClick = { shelfMenu = true }, colors = barTextButtonColors()) { Text("+${shelf.size}") }
            DropdownMenu(expanded = shelfMenu, onDismissRequest = { shelfMenu = false }) {
                shelf.forEachIndexed { index, set ->
                    DropdownMenuItem(
                        text = { Text(describe(set), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = { shelfMenu = false; onUseShelf(index) },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Forget all") }, onClick = { shelfMenu = false; onClearAll() })
            }
        }
        TextButton(onClick = onCancel, colors = barTextButtonColors()) { Text("Cancel") }
        TextButton(onClick = onPaste, colors = barTextButtonColors()) {
            PackIcon(IconRole.PASTE, Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Paste")
        }
        // Power users can leave links instead of copies (where the storage allows links).
        if (!clip.cut && app.strata.settings.AppSettings.power) {
            Box {
                IconButton(onClick = { pasteMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More ways to paste", tint = LocalSkin.current.colors.barIcons) }
                DropdownMenu(expanded = pasteMenu, onDismissRequest = { pasteMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Paste as links") },
                        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                        onClick = { pasteMenu = false; onPasteLinks() },
                    )
                }
            }
        }
    }
}

/** One button of the bottom bar: what it is, how it looks now, and what it does. */
private class BarButton(
    val action: app.strata.settings.BarAction,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val enabled: Boolean = true,
    val onLong: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** The docked bottom bar: the chosen buttons with their names, evenly spread, as Refile's and MiXplorer's tool bars. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderToolbar(buttons: List<BarButton>) {
    val colors = LocalSkin.current.colors
    // Without names the bar is a slim row of symbols, as MiXplorer's.
    val names = app.strata.settings.Customise.dockNames
    androidx.compose.material3.Surface(color = colors.bar, contentColor = colors.barText) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = if (names) 4.dp else 2.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
        ) {
            for (b in buttons) {
                Column(
                    Modifier.weight(1f).clip(Corner.ROW.shape)
                        .combinedClickable(enabled = b.enabled, role = Role.Button, onClickLabel = b.action.label, onLongClick = b.onLong, onClick = b.onClick)
                        .padding(vertical = if (names) 6.dp else 11.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val tint = if (b.enabled) colors.barText else colors.barText.copy(alpha = 0.35f)
                    Icon(b.icon, contentDescription = b.action.label, tint = tint)
                    if (names) Text(b.action.short, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The floating bottom bar: a pill of the chosen buttons, with New raised in the accent colour when it is
 * among them. Glass in a glass skin; the skin's bar colour with a soft shadow otherwise.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingBar(buttons: List<BarButton>) {
    val colors = LocalSkin.current.colors
    val shape = pillShape
    val backdrop = GlassHost.backdrop
    val glass = glassActive() && backdrop != null
    // A light pill in the page's own colours (the card colour, a hairline and a soft shadow), not the title
    // bar's: a dark slab over a light page shouts. The skin's glass or soft looks still apply.
    val look = if (glass) {
        Modifier.glass(backdrop!!, shape, overText = true)
    } else if (app.strata.skin.softActive()) {
        Modifier.padding(6.dp).softRaised(shape, 6.dp).clip(shape).background(colors.card)
    } else {
        Modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(shape).background(colors.card).border(0.5.dp, colors.line, shape)
    }
    val ink = if (glass) LocalSkin.current.onGlass.colors.barText else colors.text
    Row(
        Modifier.navigationBarsPadding().padding(bottom = 8.dp).then(look).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (b in buttons) {
            if (b.action == app.strata.settings.BarAction.NEW) {
                // New: the accent only in a pale wash behind its symbol. Holding it makes a file instead.
                Box(
                    Modifier.padding(horizontal = 2.dp).size(40.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.14f))
                        .combinedClickable(role = Role.Button, onClickLabel = b.action.label, onLongClickLabel = "New file", onLongClick = b.onLong, onClick = b.onClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(b.icon, contentDescription = b.action.label, tint = colors.accent, modifier = Modifier.size(22.dp))
                }
            } else {
                IconButton(onClick = b.onClick, enabled = b.enabled, modifier = Modifier.size(44.dp)) {
                    Icon(b.icon, contentDescription = b.action.label, tint = if (b.enabled) ink else ink.copy(alpha = 0.35f), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/** A word or two for a button on the selection bar, where a menu's longer label would not fit. */
private fun shortLabel(entry: MenuEntry): String = when (entry.id) {
    "renameAll" -> "Rename"
    "copyLink" -> "Link"
    "nearby" -> "Quick Share"
    "convertArchive" -> "Convert"
    "testArchive" -> "Test"
    "runTermux" -> "Run"
    "extract" -> "Extract"
    "properties" -> "Details"
    "toOther" -> "To other"
    "moveOther" -> "Move other"
    "copyPath" -> "Path"
    "copyName" -> "Name"
    "selectByName" -> "By name"
    "selectBetween" -> "Between"
    "onlyFiles" -> "Files"
    "pinTop" -> "Pin"
    "changeDate" -> "Date"
    "quickLook" -> "Look"
    "invert" -> "Invert"
    "joinPdfs" -> "Join PDF"
    "resize" -> "Smaller"
    "openLocked", "openAge" -> "Unlock"
    "lockFor" -> "Lock for"
    "vault" -> "Vault"
    "editText" -> "Edit"
    "offline" -> "Offline"
    else -> entry.label
}

/** Puts a bookmark in a named group: one already used, a new name, or none. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BookmarkGroupDialog(name: String, current: String?, groups: List<String>, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    var typed by remember { mutableStateOf("") }
    app.strata.motion.MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Group for $name") },
        text = {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                Text(
                    "Bookmarks in a group sit together under its name, in the side panel and on Home.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(selected = current == null, onClick = { onPick(null) }, label = { Text("No group") })
                    for (g in groups.sorted()) {
                        ChoiceChip(selected = current == g, onClick = { onPick(g) }, label = { Text(g) })
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(40) },
                    label = { Text("New group, such as Work or Photos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = typed.isNotBlank(), onClick = { onPick(typed.trim()) }) { Text("Make group") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Whether the folder menu asked for a link to download. */
internal object LinkAsk { var open by mutableStateOf(false) }
