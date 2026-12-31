package app.strata.browser

import app.strata.skin.tile
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.unit.sp
import app.strata.motion.BackPeek
import app.strata.motion.CardGround
import app.strata.motion.asCard
import app.strata.motion.cardSwitch
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.motion.rememberPages
import app.strata.skin.Corner
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import app.strata.feel.CarryState
import app.strata.feel.CarryStep
import app.strata.feel.DropSpot
import app.strata.feel.LocalCarry
import app.strata.feel.dropZone
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.strata.skin.SelectedRow
import app.strata.skin.Part
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.strata.ViewMode
import app.strata.feel.FastScroller
import app.strata.feel.LocalFeel
import android.content.Context
import android.text.format.DateUtils
import app.strata.vfs.SortKey
import app.strata.feel.LocalHaptics
import app.strata.feel.SwipeAct
import app.strata.feel.SwipeChoice
import app.strata.feel.SwipeRow
import app.strata.feel.dragSelect
import app.strata.feel.pinchSteps
import app.strata.feel.toAct
import androidx.compose.foundation.gestures.scrollBy
import app.strata.elevated.ElevatedMode
import app.strata.elevated.ElevatedState
import app.strata.elevated.RoutingFileSystem
import app.strata.net.Net
import app.strata.motion.LoadingRows
import app.strata.motion.LocalMotion
import app.strata.motion.SkinMotion
import app.strata.motion.entrance
import app.strata.motion.fadeSwitch
import app.strata.motion.popIn
import app.strata.motion.rememberEntrance
import app.strata.motion.rememberPressFeel
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import app.strata.motion.zoomSwitch
import app.strata.motion.screenSwitch
import app.strata.motion.squeeze
import app.strata.skin.Colors
import app.strata.skin.IconStyle
import androidx.compose.foundation.shape.CircleShape
import app.strata.skin.IconPacks
import app.strata.skin.folderRecolour
import app.strata.skin.FolderLooks
import app.strata.skin.monochrome
import app.strata.skin.iconRole
import app.strata.skin.rememberPackIcon
import app.strata.skin.LocalFolderColors
import app.strata.skin.LocalSkin
import app.strata.skin.Joined
import app.strata.skin.joinedRow
import app.strata.skin.skinCard
import app.strata.skin.toShape
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.strata.skin.SkinTonalButton

/**
 * The top of a pane: which pane has focus, the path (or the search), and the note that the helper is serving it.
 * A pane is this header over a [PaneBody]; two panes sit side by side on wide screens.
 */
@Composable
fun PaneHeader(
    tab: TabState,
    root: String,
    showFocus: Boolean,
    focused: Boolean,
    elevated: ElevatedState,
    onOpenPath: (String) -> Unit,
    onSearchChange: (size: Int, age: Int, inside: Boolean) -> Unit,
    onSearchOptions: () -> Unit = {},
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    /** A step of the path held down: open it in a new tab, or copy its path. */
    onStepNewTab: (String) -> Unit = {},
    onStepCopy: (String) -> Unit = {},
    /** A double tap on the path: back to the top of the list. */
    onToTop: () -> Unit = {},
    /** Back and forward through the folders visited in this tab; a jump goes straight to one of them. */
    onHistoryBack: () -> Unit = {},
    onHistoryForward: () -> Unit = {},
    onHistoryJump: (Int) -> Unit = {},
) {
    val colors = LocalSkin.current.colors
    val motion = LocalMotion.current
    val needsHelper = remember(tab.path) { RoutingFileSystem.needsHelper(tab.path) }
    Column(modifier) {
        if (showFocus) {
            val line by animateColorAsState(
                if (focused) colors.accent else colors.accent.copy(alpha = 0f), motion.effect(), label = "focus line",
            )
            Box(Modifier.fillMaxWidth().height(2.dp).background(line))
        }
        val search = tab.search
        if (search == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tab.past.isNotEmpty() || tab.ahead.isNotEmpty()) {
                    HistoryArrows(tab, root, onHistoryBack, onHistoryForward, onHistoryJump)
                }
                Box(Modifier.weight(1f)) { Breadcrumbs(tab.path, root, tab.id, onOpenPath, onStepNewTab, onStepCopy, onToTop) }
            }
        } else {
            SearchHeader(tab, search, onSearchChange, onSearchOptions, onCloseSearch)
        }
        val served = needsHelper && elevated.connected
        // Keeps its words while it folds away after the helper stops.
        val note = remember { mutableStateOf("") }
        if (served) {
            note.value = when (elevated.mode) {
                ElevatedMode.ROOT -> "Opened with root access"
                ElevatedMode.ADB -> "Opened through wireless debugging"
                else -> "Opened through Shizuku"
            }
        }
        AnimatedVisibility(visible = served, enter = foldIn(motion), exit = foldOut(motion)) { HelperStrip(note.value) }
    }
}

/** Where a folder's list was scrolled to, so coming back to it lands on the same spot. */
/** What makes a page of its own in a pane: a folder in a tab, or the search in it. What it shows may change; the page stays. */
data class PanePage(val tab: Long, val path: String, val searching: Boolean)

val TabState.page: PanePage get() = PanePage(id, path, search != null)

private class ScrollSpot(val index: Int, val offset: Int)

/** The files of a pane. [contentPadding] is the room taken by glass bars that the list scrolls under. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PaneBody(
    tab: TabState,
    viewMode: ViewMode,
    /** The grid's column step and how much of a cell an icon fills, and how much bigger than normal list rows are. All set by pinching. */
    gridStep: Int,
    gridFill: Float,
    listScale: Float,
    /** How the folder is sorted, for the words in the fast-scroll bubble. */
    sortKey: SortKey,
    elevated: ElevatedState,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
    /** The files picked by dragging over them. */
    onSelect: (Set<String>) -> Unit,
    onSwipe: (FileEntry, SwipeChoice) -> Unit,
    /** Two fingers spread (+1) or closed (-1) by a step, side by side or one above the other. */
    onPinch: (step: Int, vertical: Boolean) -> Boolean,
    onSetUpElevated: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /** Picked files carried by the finger, from a long press on one of them. */
    onCarry: (CarryStep, Offset, Set<String>) -> Unit = { _, _, _ -> },
    /** Files or text dropped on this pane from another app open beside Strata. */
    onDropFromApp: (DragAndDropEvent) -> Boolean = { false },
    /** Bumped to send the list back to its top. */
    toTop: Int = 0,
    /** Headings split the list by what it is sorted by (day, type, size, first letter). */
    grouped: Boolean = false,
    descending: Boolean = false,
    foldersFirst: Boolean = true,
    /** A double tap on a spot with no file under it. */
    onEmptyDoubleTap: (() -> Unit)? = null,
    /** The back swipe over this pane, and the folder it leads to, which then lies behind. */
    peek: BackPeek<PanePage> = remember { BackPeek() },
    behind: TabState? = null,
) {
    val motion = LocalMotion.current
    val feel = LocalFeel.current
    // Lit while something from another app hovers over the pane.
    var appHover by remember { mutableStateOf(false) }
    val dropNow by rememberUpdatedState(onDropFromApp)
    val appTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { appHover = true }
            override fun onExited(event: DragAndDropEvent) { appHover = false }
            override fun onEnded(event: DragAndDropEvent) { appHover = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                appHover = false
                return dropNow(event)
            }
        }
    }
    val haptics by rememberUpdatedState(LocalHaptics.current)
    val pinch by rememberUpdatedState(onPinch)
    val emptyTap by rememberUpdatedState(onEmptyDoubleTap)
    // The files swell or shrink a little under a pinch, so the hand feels the size about to change.
    var stretch by remember { mutableFloatStateOf(1f) }
    val swell by animateFloatAsState(
        (1f + (stretch - 1f) * 0.22f).coerceIn(0.94f, 1.06f), motion.press(), label = "pinch swell",
    )
    val spots = remember(tab.id) { HashMap<String, ScrollSpot>() }
    // Where the last finger went down in the pane, and where each opened folder was, for the zoom.
    val lastTap = remember { floatArrayOf(0.5f, 0.4f) }
    val origins = remember(tab.id) { HashMap<String, TransformOrigin>() }
    // Each folder is its own page: a tapped folder zooms open from where it was, other jumps slide.
    val here = tab.page
    // A page on its way out keeps showing what it had.
    val held = remember { HashMap<PanePage, TabState>() }
    held[here] = tab
    val pages = rememberPages(here, peek, "folder")
    if (!pages.isRunning && peek.to == null) {
        held.keys.retainAll(setOf(here, pages.currentState))
        origins.keys.retainAll { it == here.path || Paths.isInside(here.path, it) }
    }
    pages.AnimatedContent(
        modifier = modifier
            // Strata's own hand-over to other apps is not taken back by itself.
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.mimeTypes().isNotEmpty() && event.toAndroidDragEvent().localState !is OwnDrag },
                target = appTarget,
            )
            .then(if (appHover) Modifier.border(2.dp, LocalSkin.current.colors.accent, Corner.TILE.shape) else Modifier)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press && size.width > 0 && size.height > 0) {
                            val at = event.changes.first().position
                            lastTap[0] = (at.x / size.width).coerceIn(0f, 1f)
                            lastTap[1] = (at.y / size.height).coerceIn(0f, 1f)
                        }
                    }
                }
            }
            .pointerInput(Unit) { emptyDoubleTaps { emptyTap?.invoke() } }
            .pinchSteps(feel.pinchView, onStretch = { stretch = it }) { step, vertical -> pinch(step, vertical) }
            .graphicsLayer {
                scaleX = swell
                scaleY = swell
            },
        transitionSpec = {
            val from = initialState
            val to = targetState
            when {
                from.tab != to.tab || from.searching != to.searching -> fadeSwitch(motion)
                // Back by a swipe: the folder being left is a card under the finger.
                peek.card == from -> cardSwitch(motion, origins[from.path] ?: TransformOrigin.Center)
                // One folder deeper by a tap: it opens out of the spot that was tapped.
                from.path != to.path && Paths.parent(to.path) == from.path -> {
                    // Kept while the folder is open: a swipe that was let go again also ends here, with the finger at the edge.
                    val origin = origins.getOrPut(to.path) { TransformOrigin(lastTap[0], lastTap[1]) }
                    zoomSwitch(motion, forward = true, origin = origin)
                }
                // One folder back out of a folder that was opened that way: it closes into the same spot.
                from.path != to.path && Paths.parent(from.path) == to.path && origins[from.path] != null ->
                    zoomSwitch(motion, forward = false, origin = origins.getValue(from.path))
                from.path != to.path && Paths.isInside(to.path, from.path) -> screenSwitch(motion, forward = true)
                from.path != to.path && Paths.isInside(from.path, to.path) -> screenSwitch(motion, forward = false)
                else -> fadeSwitch(motion)
            }
        },
    ) { page ->
        val t = if (page == here) tab else behind?.takeIf { it.page == page } ?: held[page] ?: tab
        val needsHelper = remember(t.path) { RoutingFileSystem.needsHelper(t.path) }
        val search = t.search
        // Pull down to load the folder again. The spinner stays for a moment even when the folder is quick,
        // so the pull always gets an answer.
        val loadingNow by rememberUpdatedState(t.loading)
        val scope = rememberCoroutineScope()
        var refreshing by remember { mutableStateOf(false) }
        val pull = rememberPullToRefreshState()
        // A tap in the hand when the pull has gone far enough to refresh on letting go.
        LaunchedEffect(pull) {
            snapshotFlow { pull.distanceFraction >= 1f }.collect { far -> if (far && !refreshing) haptics.threshold() }
        }
        val folderName = Paths.name(t.path).ifEmpty { "/" }
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                onRefresh()
                scope.launch {
                    delay(450)
                    snapshotFlow { loadingNow }.first { !it }
                    refreshing = false
                }
            },
            // Files let go anywhere on the pane that isn't a folder land in the pane's own folder.
            modifier = Modifier.fillMaxSize().asCard(page, peek).dropZone { if (search == null) DropSpot.Folder(t.path, folderName, t.id) else null },
            state = pull,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pull,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = contentPadding.calculateTopPadding()),
                    containerColor = LocalSkin.current.colors.card,
                    color = LocalSkin.current.colors.accent,
                )
            },
        ) {
            CardGround(page, peek)
            val shown = t.shown
            val middle = Modifier.align(Alignment.Center).padding(contentPadding)
            when {
                search == null && t.loading && shown.isEmpty() ->
                    LoadingRows(Modifier.align(Alignment.TopCenter).padding(contentPadding).padding(top = 4.dp))
                search == null && needsHelper && !elevated.connected && !t.loading &&
                    (t.error != null || (t.entries.isEmpty() && t.filter.isBlank())) ->
                    LockedFolder(elevated, onSetUpElevated, middle)
                search == null && t.error != null ->
                    app.strata.ui.EmptyState(androidx.compose.material.icons.Icons.Outlined.ErrorOutline, "This folder can't be opened", t.error, middle)
                shown.isEmpty() && search != null && search.running -> Message("Searching\u2026", middle)
                shown.isEmpty() && search != null -> app.strata.ui.EmptyState(
                    androidx.compose.material.icons.Icons.Outlined.SearchOff, "No matches",
                    "Nothing in this folder or its subfolders matches. Try fewer words or another kind.", middle,
                )
                shown.isEmpty() && t.filter.isNotBlank() -> app.strata.ui.EmptyState(
                    androidx.compose.material.icons.Icons.Outlined.FilterAltOff, "Nothing matches \"${t.filter}\"", "Clear the filter to see everything here.", middle,
                )
                shown.isEmpty() -> app.strata.ui.EmptyState(
                    androidx.compose.material.icons.Icons.Outlined.FolderOpen, "This folder is empty", "Tap the new folder button below to make one, or paste files here.", middle,
                )
                else -> ViewMorph(viewMode) { mode ->
                    if (mode == ViewMode.GRID || mode == ViewMode.GALLERY) {
                        FileGrid(
                            t, shown, gridStep, gridFill, sortKey, contentPadding, spots, onClick, onLongClick, onSelect, onCarry, toTop,
                            gallery = mode == ViewMode.GALLERY, groups = rememberGroups(shown, grouped, sortKey, foldersFirst),
                        )
                    } else {
                        val style = when (mode) { ViewMode.MINIMAL -> RowStyle.MINIMAL; ViewMode.WRAPPED -> RowStyle.WRAPPED; else -> RowStyle.NORMAL }
                        androidx.compose.runtime.CompositionLocalProvider(LocalRowStyle provides style) {
                            FileList(
                                t, shown, mode == ViewMode.COMPACT || mode == ViewMode.MINIMAL, listScale, sortKey, contentPadding, spots, onClick, onLongClick,
                                onSelect, onSwipe, onCarry, toTop,
                                details = mode == ViewMode.DETAILS, descending = descending,
                                groups = rememberGroups(shown, grouped, sortKey, foldersFirst),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Back and Forward through the folders visited in this tab, shown once there is somewhere to go.
 * Holding Back lists the earlier folders to jump to.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryArrows(tab: TabState, root: String, onBack: () -> Unit, onForward: () -> Unit, onJump: (Int) -> Unit) {
    val colors = LocalSkin.current.colors
    val haptics = LocalHaptics.current
    var list by remember { mutableStateOf(false) }
    fun nameOf(path: String) = when (Paths.normalize(path)) {
        Paths.normalize(root) -> "Internal storage"
        "/" -> "Device"
        else -> Paths.name(path)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            val can = tab.past.isNotEmpty()
            Box(
                Modifier
                    // 44 dp, the comfortable size for a finger; the arrow itself stays small.
                    .size(44.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        enabled = can,
                        onClickLabel = "Back to ${tab.past.lastOrNull()?.let(::nameOf).orEmpty()}",
                        onClick = onBack,
                        onLongClick = { haptics.longPress(); list = true },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                    tint = if (can) colors.pathText else colors.pathText.copy(alpha = 0.3f), modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(expanded = list, onDismissRequest = { list = false }) {
                tab.past.withIndex().reversed().take(15).forEach { (i, p) ->
                    DropdownMenuItem(text = { Text(nameOf(p), maxLines = 1) }, onClick = { list = false; onJump(i) })
                }
            }
        }
        val can = tab.ahead.isNotEmpty()
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .combinedClickable(enabled = can, onClickLabel = "Forward", onClick = onForward),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward",
                tint = if (can) colors.pathText else colors.pathText.copy(alpha = 0.3f), modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Breadcrumbs(
    path: String,
    root: String,
    tabId: Long,
    onOpen: (String) -> Unit,
    onNewTab: (String) -> Unit,
    onCopy: (String) -> Unit,
    onToTop: () -> Unit,
) {
    val colors = LocalSkin.current.colors
    val haptics = LocalHaptics.current
    // Network folders count from the network root, so a server's name comes right after "Network".
    val top = if (RoutingFileSystem.isRemote(path)) Net.ROOT else root
    val segments = remember(path, top) { Paths.segments(path, top) }
    val scroll = rememberScrollState()
    val carry = LocalCarry.current
    LaunchedEffect(path) { scroll.animateScrollTo(scroll.maxValue) }
    // The step whose menu is open.
    var menuFor by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { haptics.tick(); onToTop() }) }
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { i, (label, target) ->
            val last = i == segments.lastIndex
            val shown = when {
                i == 0 && target == Net.ROOT -> "Network"
                i == 0 && target == Paths.normalize(root) -> "Internal storage"
                else -> label
            }
            val aimed by remember(target) {
                derivedStateOf { carry.spot.let { it is DropSpot.Folder && it.path == target && it.tabId == tabId } }
            }
            Box {
                val stepModifier = Modifier
                    .clip(Corner.SMALL.shape)
                    .then(if (aimed) Modifier.background(colors.accent.copy(alpha = 0.2f)) else Modifier)
                    // Files carried onto a step of the path land in that folder; resting there opens it.
                    .dropZone { DropSpot.Folder(target, shown, tabId, opensOnHover = !last) }
                    .combinedClickable(
                        onClick = { onOpen(target) },
                        onLongClick = { haptics.longPress(); menuFor = target },
                    )
                // The starting place is a symbol, as in Explorer and Finder: the bar's title already names it, and
                // the words would only repeat it.
                val startIcon = when {
                    i != 0 -> null
                    target == Net.ROOT -> Icons.Outlined.Cloud
                    target == Paths.normalize(root) -> Icons.Outlined.PhoneAndroid
                    else -> null
                }
                if (startIcon != null) {
                    Icon(
                        startIcon,
                        contentDescription = shown,
                        tint = if (last) colors.pathCurrent else colors.pathText,
                        modifier = stepModifier.padding(horizontal = 6.dp, vertical = 13.dp).size(18.dp),
                    )
                } else Text(
                    text = shown,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) colors.pathCurrent else colors.pathText,
                    fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                    // Each step is 44 dp high to the finger, whatever the size of its word.
                    modifier = stepModifier.heightIn(min = 44.dp).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 6.dp),
                )
                DropdownMenu(expanded = menuFor == target, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(text = { Text("New tab") }, onClick = { menuFor = null; onNewTab(target) })
                    DropdownMenuItem(text = { Text("Copy path") }, onClick = { menuFor = null; onCopy(target) })
                }
            }
            if (!last) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.pathText, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SearchHeader(tab: TabState, search: DeepSearch, onChange: (Int, Int, Boolean) -> Unit, onOptions: () -> Unit, onClose: () -> Unit) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val n = search.results.size
                Text(
                    if (search.title != null) {
                        "${search.title}: ${if (n == 1) "1 item" else "$n items"}${if (search.running) "…" else ""}"
                    } else {
                        val count = "${if (n == 1) "1 result" else "$n results"}${if (search.running) "…" else ""}"
                        if (search.understood.isNotEmpty()) "$count · ${search.understood.joinToString(" · ")}"
                        else "$count ${if (search.inside) "with" else "for"} \"${search.text}\"${if (search.inside) " inside" else ""}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        search.title != null -> "Select items to take them off the list"
                        search.options.everywhere -> "in all of the storage"
                        else -> "in ${Paths.name(tab.path).ifEmpty { "/" }} and its subfolders"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (search.running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            IconButton(onClick = onClose) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Close search") }
        }
        // A kept list, such as the favourites, has nothing to filter.
        if (search.title == null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Kinds, ranges, regular expressions and where to look: MiXplorer's finer search choices.
            AssistChip(
                onClick = onOptions,
                label = { Text(if (search.options.count > 0) "Options · ${search.options.count}" else "Options") },
                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            AssistChip(
                onClick = { onChange((search.size + 1) % SIZE_FILTERS.size, search.age, search.inside) },
                label = { Text(SIZE_FILTERS[search.size].first) },
            )
            AssistChip(
                onClick = { onChange(search.size, (search.age + 1) % AGE_FILTERS.size, search.inside) },
                label = { Text(AGE_FILTERS[search.age].first) },
            )
            // Looks for the words in the text of files instead of in their names. Slower, as each file is read.
            AssistChip(
                onClick = { onChange(search.size, search.age, !search.inside) },
                label = { Text(if (search.inside) "Inside files" else "In names") },
            )
            // Keeps this search as a smart folder in the side panel, to run again in one tap.
            LocalSaveSearch.current?.let { save ->
                AssistChip(
                    onClick = save,
                    label = { Text("Save") },
                    leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

/** A thin line under the path that says the helper is serving this folder. */
@Composable
private fun HelperStrip(text: String) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().background(colors.accent.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Security, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.accent)
    }
}

/** Shown for a folder that normal storage access can't open, with the way to fix it. */
@Composable
private fun LockedFolder(elevated: ElevatedState, onSetUp: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.Security, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                elevated.connecting -> "Connecting elevated access\u2026"
                elevated.enabled -> "Android keeps this folder closed to file managers. Elevated access is on, but no method is ready yet."
                else -> "Android keeps this folder closed to file managers. Elevated access can open it."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        SkinTonalButton(onClick = onSetUp) { Text("Set up elevated access") }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.popIn().padding(32.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = LocalSkin.current.colors.textSecondary,
        textAlign = TextAlign.Center,
    )
}

/** Rows fade in and out and slide to their new place when the folder's contents or sorting change. */
private fun LazyItemScope.moving(motion: SkinMotion): Modifier =
    if (motion.enabled) {
        Modifier.animateItem(
            fadeInSpec = motion.effect<Float>(),
            placementSpec = motion.spatial<IntOffset>(),
            fadeOutSpec = motion.effect<Float>(),
        )
    } else {
        Modifier
    }

private fun LazyGridItemScope.moving(motion: SkinMotion): Modifier =
    if (motion.enabled) {
        Modifier.animateItem(
            fadeInSpec = motion.effect<Float>(),
            placementSpec = motion.spatial<IntOffset>(),
            fadeOutSpec = motion.effect<Float>(),
        )
    } else {
        Modifier
    }

@Composable
private fun FileList(
    tab: TabState,
    shown: List<FileEntry>,
    compact: Boolean,
    scale: Float,
    sortKey: SortKey,
    contentPadding: PaddingValues,
    spots: MutableMap<String, ScrollSpot>,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
    onSelect: (Set<String>) -> Unit,
    onSwipe: (FileEntry, SwipeChoice) -> Unit,
    onCarry: (CarryStep, Offset, Set<String>) -> Unit,
    toTop: Int,
    details: Boolean = false,
    descending: Boolean = false,
    groups: Map<Int, String> = emptyMap(),
) {
    val active = LocalSkin.current
    val carry = LocalCarry.current
    val motion = LocalMotion.current
    val feel = LocalFeel.current
    val haptics = LocalHaptics.current
    val direction = LocalLayoutDirection.current
    val cards = active.skin.layout.rowCards && !compact
    val spotKey = if (tab.search != null) "search:${tab.path}" else tab.path
    val saved = remember { spots[spotKey] }
    // Compose's list state doesn't survive leaving a shared layout: having been in one, it no longer scrolls outside. So the
    // list gets a new one, at the same place, whenever ViewMorph puts it in one or takes it out.
    val inMorph = LocalMorph.current != null
    val lastState = remember { arrayOfNulls<LazyListState>(1) }
    val listState = rememberSaveable(inMorph, saver = LazyListState.Saver) {
        Snapshot.withoutReadObservation {
            lastState[0]?.let { LazyListState(it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset) } ?: LazyListState(saved?.index ?: 0, saved?.offset ?: 0)
        }
    }
    SideEffect { lastState[0] = listState }
    DisposableEffect(listState) {
        onDispose { spots[spotKey] = ScrollSpot(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
    }
    val entrance = rememberEntrance(saved?.index ?: 0)
    BackToTop(toTop) { listState.animateScrollToItem(0) }
    // Plain rows of a rounded skin are drawn as one joined list, like Lede's.
    val joined = !cards && Joined.on(active.skin)
    // Rows that aren't cards still stand a little in from the edges, so their press and selection shapes can be round.
    val side = if (cards || joined) 12.dp else 6.dp
    val paths = remember(shown) { shown.map { it.path } }
    val swipeShape = RoundedCornerShape(if (cards) active.skin.shape.card.dp else rowCorner(active.skin.shape.card, compact))
    val context = LocalContext.current
    // Headings sit between the rows, so a row is found by its key rather than its place in the list.
    val pathIndex = remember(shown) { HashMap<String, Int>(shown.size * 2).apply { shown.forEachIndexed { i, e -> put(e.path, i) } } }
    val rowAt: (Offset) -> Int? = { point ->
        // Rows are measured from under the top padding, the finger from the top of the list.
        val info = listState.layoutInfo
        val y = point.y + info.viewportStartOffset
        info.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }?.let { (it.key as? String)?.let(pathIndex::get) }
    }
    val starts = remember(groups, shown.size) { if (groups.isEmpty()) listOf(0) else groups.keys.sorted() }
    val lead = if (details && groups.isEmpty()) 1 else 0
    // A row's place among the list's items, headings counted, and the other way round, for the fast scroller.
    fun lazyOf(row: Int): Int = row + lead + if (groups.isEmpty()) 0 else starts.count { it <= row }
    fun rowOf(item: Int): Int {
        var row = item - lead
        if (groups.isNotEmpty()) for (st in starts) { if (lazyOf(st) - 1 <= item) row-- else break }
        return row.coerceIn(0, (shown.size - 1).coerceAtLeast(0))
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 560.dp
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().dragSelect(
            enabled = feel.dragSelect,
            paths = paths,
            selection = tab.selection,
            topRoom = contentPadding.calculateTopPadding(),
            bottomRoom = contentPadding.calculateBottomPadding(),
            itemAt = rowAt,
            scrollBy = { listState.scrollBy(it) },
            onSelect = onSelect,
            canCarry = tab.search?.title == null,
            onCarry = onCarry,
        ).dropZone { point -> folderSpot(tab, shown, rowAt(point)) },
        contentPadding = PaddingValues(
            start = side + contentPadding.calculateStartPadding(direction),
            end = side + contentPadding.calculateEndPadding(direction),
            top = 4.dp + contentPadding.calculateTopPadding(),
            bottom = 96.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(if (cards) 8.dp else if (joined) Joined.Gap else 0.dp),
    ) {
        // Only one heading stays on top at a time, so in groups each group's heading carries the column titles.
        if (details && groups.isEmpty()) stickyHeader(key = "\u0000details") { DetailsHeader(wide, sortKey, descending, scale) }
        starts.forEachIndexed { g, start ->
        val part = shown.subList(start, starts.getOrNull(g + 1) ?: shown.size)
        groups[start]?.let { label ->
            stickyHeader(key = "\u0000g$start") {
                GroupHeading(label, part.size, if (details) ({ DetailsHeader(wide, sortKey, descending, scale) }) else null)
            }
        }
        itemsIndexed(part, key = { _, entry -> entry.path }) { local, entry ->
            val index = start + local
            val selected = entry.path in tab.selection
            val join = if (joined) Joined.shape(local, part.size, active.skin.shape.card, small = compact || details) else null
            val rowShape = join ?: swipeShape
            val place = moving(motion).entrance(entrance, index).carryLook(carry, entry, rowShape)
            val click = {
                if (tab.selecting) haptics.tick() else haptics.tap()
                onClick(entry)
            }
            val longClick = { onLongClick(entry) }
            val right = rowSwipe(feel.swipeRight, tab.selecting, entry, onSwipe)
            val left = rowSwipe(feel.swipeLeft, tab.selecting, entry, onSwipe)
            if (details) {
                SwipeRow(right, left, place, rowShape) { DetailRow(entry, selected, wide, join, click, longClick, scale = scale) }
            } else if (compact) {
                SwipeRow(right, left, place, rowShape) { CompactRow(entry, selected, join, click, longClick) }
            } else if (active.skin.layout.dividers && !cards) {
                Column(place) {
                    SwipeRow(right, left, shape = rowShape) { FileRow(entry, selected, tab.search != null, scale, join, click, longClick) }
                    HorizontalDivider(color = active.colors.parts[Part.DIVIDER] ?: active.colors.line.copy(alpha = 0.6f))
                }
            } else {
                SwipeRow(right, left, place, rowShape) { FileRow(entry, selected, tab.search != null, scale, join, click, longClick) }
            }
        }
        }
    }
    FastScroller(
        count = shown.size,
        first = { rowOf(listState.firstVisibleItemIndex) },
        visible = { listState.layoutInfo.visibleItemsInfo.size },
        moving = listState.isScrollInProgress,
        topRoom = contentPadding.calculateTopPadding(),
        // Stops above the New folder button.
        bottomRoom = contentPadding.calculateBottomPadding() + 88.dp,
        label = { row -> scrollLabel(shown.getOrNull(row), sortKey, context) },
        scrollTo = { row -> listState.scrollToItem(lazyOf(row)) },
    )
    }
}

@Composable
private fun FileGrid(
    tab: TabState,
    shown: List<FileEntry>,
    /** The column step (an index into GRID_COLUMNS) and the share of a cell an icon fills. */
    step: Int,
    fill: Float,
    sortKey: SortKey,
    contentPadding: PaddingValues,
    spots: MutableMap<String, ScrollSpot>,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
    onSelect: (Set<String>) -> Unit,
    onCarry: (CarryStep, Offset, Set<String>) -> Unit,
    toTop: Int,
    /** Pictures edge to edge, with no names under them. */
    gallery: Boolean = false,
    groups: Map<Int, String> = emptyMap(),
) {
    val motion = LocalMotion.current
    val carry = LocalCarry.current
    val feel = LocalFeel.current
    val haptics = LocalHaptics.current
    val direction = LocalLayoutDirection.current
    val spotKey = if (tab.search != null) "grid:search:${tab.path}" else "grid:${tab.path}"
    val saved = remember { spots[spotKey] }
    // A new state at the same place on the way in and out of a shared layout: see FileList.
    val inMorph = LocalMorph.current != null
    val lastState = remember { arrayOfNulls<LazyGridState>(1) }
    val gridState = rememberSaveable(inMorph, saver = LazyGridState.Saver) {
        Snapshot.withoutReadObservation {
            lastState[0]?.let { LazyGridState(it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset) } ?: LazyGridState(saved?.index ?: 0, saved?.offset ?: 0)
        }
    }
    SideEffect { lastState[0] = gridState }
    DisposableEffect(gridState) {
        onDispose { spots[spotKey] = ScrollSpot(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) }
    }
    val entrance = rememberEntrance(saved?.index ?: 0)
    BackToTop(toTop) { gridState.animateScrollToItem(0) }
    val paths = remember(shown) { shown.map { it.path } }
    val edge = if (gallery) 2.dp else 8.dp
    val gap = if (gallery) 2.dp else ViewTuning.gridGap
    val startRoom = with(LocalDensity.current) { (edge + contentPadding.calculateStartPadding(direction)).toPx() }
    val cellIndex = remember(shown) { HashMap<String, Int>(shown.size * 2).apply { shown.forEachIndexed { i, e -> put(e.path, i) } } }
    val starts = remember(groups, shown.size) { if (groups.isEmpty()) listOf(0) else groups.keys.sorted() }
    val context = LocalContext.current
    val cellAt: (Offset) -> Int? = { point ->
        // Cells are measured from inside the padding, the finger from the corner of the grid.
        val info = gridState.layoutInfo
        val x = point.x - startRoom
        val y = point.y + info.viewportStartOffset
        info.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height
        }?.let { (it.key as? String)?.let(cellIndex::get) }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // The number of columns comes from the pane's width, and each cell's size from that, so an icon
    // can be sized to fill its cell at every step.
    val sideRoom = edge * 2 + contentPadding.calculateStartPadding(direction) + contentPadding.calculateEndPadding(direction)
    // A gallery keeps one column more than the grid at the same size, as its squares carry no names.
    val columns = app.strata.gridColumns(step, (maxWidth - sideRoom).value) + if (gallery) 1 else 0
    val tile = ((maxWidth - sideRoom - gap * (columns - 1)) / columns).value.toInt().coerceAtLeast(24)
    // A change of size is a morph, as in Poweramp: every tile grows or shrinks from the size it had while it
    // slides to its new place, on the same curve. The cells are laid out at the new size at once and only
    // drawn smaller or bigger, so the morph costs no layout.
    val pitch = ((maxWidth - sideRoom + gap) / columns).value
    // The same sum the grid does, in pixels, so names are cut to their cell without asking each one for its width. What
    // doesn't divide evenly goes to the first columns, a pixel each.
    val cellsWidth = with(LocalDensity.current) {
        val sides = (edge + contentPadding.calculateStartPadding(direction)).roundToPx() + (edge + contentPadding.calculateEndPadding(direction)).roundToPx()
        constraints.maxWidth - sides - gap.roundToPx() * (columns - 1)
    }
    val morphFrom = remember { mutableFloatStateOf(1f) }
    val morphAt = remember { mutableFloatStateOf(1f) }
    // The pitch the cells were last laid out at, and how big they are drawn just now: a step that comes while
    // the last one is still settling carries on from the size on screen.
    val lastPitch = remember { floatArrayOf(pitch, 1f) }
    if (lastPitch[0] != pitch) {
        if (motion.enabled) {
            morphFrom.floatValue = lastPitch[1] * lastPitch[0] / pitch
            morphAt.floatValue = 0f
            lastPitch[1] = morphFrom.floatValue
        }
        lastPitch[0] = pitch
    }
    LaunchedEffect(pitch) {
        if (lastPitch[1] != 1f) {
            val from = morphFrom.floatValue
            androidx.compose.animation.core.animate(0f, 1f, animationSpec = motion.spatial()) { v, _ ->
                morphAt.floatValue = v
                lastPitch[1] = from + (1f - from) * v
            }
            morphAt.floatValue = 1f
            lastPitch[1] = 1f
        }
    }
    val morphing = Modifier.graphicsLayer {
        val t = morphAt.floatValue
        if (t != 1f) {
            val by = morphFrom.floatValue + (1f - morphFrom.floatValue) * t
            scaleX = by
            scaleY = by
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalInGrid provides true) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize().dragSelect(
            enabled = feel.dragSelect,
            paths = paths,
            selection = tab.selection,
            topRoom = contentPadding.calculateTopPadding(),
            bottomRoom = contentPadding.calculateBottomPadding(),
            itemAt = cellAt,
            scrollBy = { gridState.scrollBy(it) },
            onSelect = onSelect,
            canCarry = tab.search?.title == null,
            onCarry = onCarry,
        ).dropZone { point -> folderSpot(tab, shown, cellAt(point)) },
        contentPadding = PaddingValues(
            start = edge + contentPadding.calculateStartPadding(direction),
            end = edge + contentPadding.calculateEndPadding(direction),
            top = 4.dp + contentPadding.calculateTopPadding(),
            bottom = 96.dp + contentPadding.calculateBottomPadding(),
        ),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        starts.forEachIndexed { g, start ->
        val part = shown.subList(start, starts.getOrNull(g + 1) ?: shown.size)
        groups[start]?.let { label ->
            item(key = "\u0000g$start", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { GroupHeading(label, part.size) }
        }
        itemsIndexed(part, key = { _, entry -> entry.path }) { local, entry ->
            val index = start + local
            if (gallery) {
                GalleryCell(
                    entry, entry.path in tab.selection, tile,
                    {
                        if (tab.selecting) haptics.tick() else haptics.tap()
                        onClick(entry)
                    },
                    { onLongClick(entry) },
                    moving(motion).then(morphing).entrance(entrance, index).carryLook(carry, entry, Corner.TINY.shape),
                )
                return@itemsIndexed
            }
            GridCell(
                entry,
                entry.path in tab.selection,
                {
                    if (tab.selecting) haptics.tick() else haptics.tap()
                    onClick(entry)
                },
                { onLongClick(entry) },
                tile,
                cellsWidth / columns + if (local % columns < cellsWidth % columns) 1 else 0,
                fill,
                moving(motion).then(morphing).entrance(entrance, index).carryLook(carry, entry, Corner.TILE.shape),
            )
        }
        }
    }
    }
    FastScroller(
        count = shown.size,
        first = { gridState.firstVisibleItemIndex },
        visible = { gridState.layoutInfo.visibleItemsInfo.size },
        moving = gridState.isScrollInProgress,
        topRoom = contentPadding.calculateTopPadding(),
        bottomRoom = contentPadding.calculateBottomPadding() + 88.dp,
        label = { row -> scrollLabel(shown.getOrNull(row), sortKey, context) },
        scrollTo = { row -> gridState.scrollToItem(row) },
    )
    }
}

/** The folder under a row or cell, as a place carried files can land. Files never land on a file. */
private fun folderSpot(tab: TabState, shown: List<FileEntry>, index: Int?): DropSpot? {
    val entry = index?.let { shown.getOrNull(it) }?.takeIf { it.isDirectory } ?: return null
    return DropSpot.Folder(entry.path, entry.name, tab.id, opensOnHover = true)
}

/** Carried files fade where they were picked up, and a folder they hover over lights up. */
@Composable
private fun Modifier.carryLook(carry: CarryState, entry: FileEntry, shape: Shape): Modifier {
    val carried by remember(entry.path) { derivedStateOf { carry.active && entry.path in carry.paths } }
    val target by remember(entry.path) {
        derivedStateOf { carry.spot.let { it is DropSpot.Folder && it.path == entry.path } }
    }
    val accent = LocalSkin.current.colors.accent
    return this
        .graphicsLayer { alpha = if (carried) 0.4f else 1f }
        .then(if (target) Modifier.background(accent.copy(alpha = 0.16f), shape).border(2.dp, accent, shape) else Modifier)
}

/** Runs [scroll] each time [signal] changes after the list first appears, such as after a tap on the open tab. */
@Composable
private fun BackToTop(signal: Int, scroll: suspend () -> Unit) {
    val seen = remember { intArrayOf(signal) }
    LaunchedEffect(signal) {
        if (signal != seen[0]) {
            seen[0] = signal
            scroll()
        }
    }
}

/** The words in the fast-scroll bubble: whatever the list is sorted by, for the row at the top. */
private fun scrollLabel(entry: FileEntry?, sortKey: SortKey, context: Context): String = when {
    entry == null -> ""
    sortKey == SortKey.DATE && entry.lastModified > 0 -> DateUtils.formatDateTime(
        context, entry.lastModified,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR,
    )
    sortKey == SortKey.SIZE && !entry.isDirectory -> app.strata.settings.Sizes.short(context, entry.size)
    sortKey == SortKey.TYPE ->
        if (entry.isDirectory) "Folders" else entry.name.substringAfterLast('.', "").uppercase().take(6).ifEmpty { "No type" }
    else -> entry.name.firstOrNull()?.uppercaseChar()?.toString() ?: ""
}

/** What a swipe on a row does right now. While files are being picked, only "Select" stays. */
@Composable
private fun rowSwipe(
    choice: SwipeChoice,
    selecting: Boolean,
    entry: FileEntry,
    onSwipe: (FileEntry, SwipeChoice) -> Unit,
): SwipeAct? = if (selecting && choice != SwipeChoice.SELECT) null else choice.toAct { onSwipe(entry, choice) }

private val NO_DOT = FolderDot()

/**
 * Two quick taps in the same spot that no file took: files and buttons use up their own taps, so what
 * reaches here last, unused, landed on empty space. A drag, a scroll or a second finger cancels it.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.emptyDoubleTaps(onDouble: () -> Unit) {
    val slop = viewConfiguration.touchSlop
    val gap = viewConfiguration.doubleTapTimeoutMillis
    var lastUp = 0L
    var lastAt = Offset.Zero
    var downAt = Offset.Zero
    var moved = false
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val change = event.changes.first()
            when (event.type) {
                PointerEventType.Press -> {
                    downAt = change.position
                    moved = event.changes.size > 1
                }
                PointerEventType.Move -> if ((change.position - downAt).getDistance() > slop || event.changes.size > 1) moved = true
                PointerEventType.Release -> if (moved || change.isConsumed) {
                    lastUp = 0L
                } else if (lastUp != 0L && change.uptimeMillis - lastUp < gap && (change.position - lastAt).getDistance() < slop * 3) {
                    lastUp = 0L
                    onDouble()
                } else {
                    lastUp = change.uptimeMillis
                    lastAt = change.position
                }
            }
        }
    }
}

/** The two views on either side of a change between list and grid, so each file's icon can travel between them. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class Morph(val shared: SharedTransitionScope, val side: AnimatedVisibilityScope)

internal val LocalMorph = androidx.compose.runtime.staticCompositionLocalOf<Morph?> { null }

/**
 * Changing the view (list, compact, details, grid, gallery) morphs rather than jumps: the names and
 * details cross-fade while every icon in sight moves and resizes from its old place to its new one.
 *
 * Tying an icon to its other self is costly, and so is the shared layout around them, which measures every cell twice: with
 * both there all the time, twice as many frames came late in a fast scroll (measured on the owner's phone, six photos
 * across). So they are there only from the moment a new view is asked for until it has settled.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ViewMorph(mode: ViewMode, content: @Composable (ViewMode) -> Unit) {
    val motion = LocalMotion.current
    val tied = remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(mode) }
    val change = updateTransition(if (motion.enabled) ready else mode, label = "view")
    LaunchedEffect(mode) {
        if (mode == ready) return@LaunchedEffect
        if (motion.enabled) {
            tied.value = true
            // One frame puts the ties on, the next one starts from where they found the icons.
            withFrameNanos { }
            withFrameNanos { }
        }
        ready = mode
    }
    val settled = mode == ready && change.currentState == mode && !change.isRunning
    LaunchedEffect(settled) { if (settled) tied.value = false }
    val body by rememberUpdatedState(content)
    val speed by rememberUpdatedState(motion)
    // The files themselves, able to move in and out of the shared layout without being built again or losing their place.
    val files = remember(change) {
        androidx.compose.runtime.movableContentOf<SharedTransitionScope?> { shared ->
            change.AnimatedContent(transitionSpec = { fadeSwitch(speed) }) { shown ->
                val morph = shared?.let { remember(it, this) { Morph(it, this) } }
                androidx.compose.runtime.CompositionLocalProvider(LocalMorph provides morph) { body(shown) }
            }
        }
    }
    if (tied.value) SharedTransitionLayout(Modifier.fillMaxSize()) { files(this) } else Box(Modifier.fillMaxSize()) { files(null) }
}

/** Ties a file's icon to the same file's icon in the other view while the view changes. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.morphing(path: String): Modifier {
    val morph = LocalMorph.current ?: return this
    val motion = LocalMotion.current
    if (!motion.enabled) return this
    return with(morph.shared) {
        this@morphing.sharedBounds(
            rememberSharedContentState("icon\u0000$path"),
            morph.side,
            boundsTransform = { _, _ -> motion.spatial() },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Fit),
        )
    }
}

/** What a tap on a file's icon does when it isn't the same as a tap on its name (Settings: select by icon). */
internal val LocalIconTap = androidx.compose.runtime.compositionLocalOf<((FileEntry) -> Unit)?> { null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.iconTap(entry: FileEntry, onLongClick: () -> Unit): Modifier {
    val tap = LocalIconTap.current ?: return this
    val haptics = LocalHaptics.current
    return clip(Corner.ROW.shape).combinedClickable(onClickLabel = "Select", onClick = { haptics.tick(); tap(entry) }, onLongClick = onLongClick)
}

/** Tells TalkBack that something is among the picked ones; the tint and tick that show it are only for the eye. */
@Composable
internal fun Modifier.saysPicked(picked: Boolean): Modifier {
    // Only what was picked and let go again is "not selected": said of everything, it would be noise.
    var touched by remember { mutableStateOf(picked) }
    if (picked) touched = true
    return semantics { if (touched) selected = picked }
}

/**
 * Everything a screen reader needs to know of a file's row or cell, in one piece: its whole name (even where the screen cuts
 * it), its marks and tags, [details], and whether it is picked, which the tint and tick only tell the eye.
 *
 * One piece also keeps scrolling smooth. While any accessibility service is on, not only a screen reader, Compose reads every
 * item on the screen ten times a second; with the icon, its layers and the texts each an item of their own, six photos across,
 * each reading held up scrolling for about 25 ms on the owner's phone.
 *
 * Goes after the row's own click, which stays, and hides what is inside the row.
 */
@Composable
internal fun Modifier.saysFile(entry: FileEntry, picked: Boolean, details: String? = null): Modifier {
    // Only a file that was picked and let go again is "not selected": said of every file, it would be noise.
    var touched by remember { mutableStateOf(picked) }
    if (picked) touched = true
    val tags = LocalTags.current[entry.path]
    val pinned = entry.path in LocalPinned.current
    val iconTap = LocalIconTap.current
    return clearAndSetSemantics {
        text = AnnotatedString(spokenFile(entry, details, tags, pinned, app.strata.net.OfflineFiles.kept.containsKey(entry.path)))
        if (touched) selected = picked
        // Where a tap on the icon picks the file (Settings), a reader offers the same among the row's actions.
        if (iconTap != null) customActions = listOf(CustomAccessibilityAction("Select") { iconTap(entry); true })
    }
}

/** The words for [saysFile]. A type hidden from the name is said after it, and a folder without details is called one. */
internal fun spokenFile(
    entry: FileEntry, details: String?, tags: Int?, pinned: Boolean, kept: Boolean,
    name: String = app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
): String {
    return listOfNotNull(
        name,
        if (name != entry.name) entry.typeLabel() else null,
        if (entry.isDirectory && details.isNullOrBlank()) "folder" else null,
        if (pinned) "Pinned to the top" else null,
        if (kept) "Kept on this phone" else null,
        tags?.let { bits -> TAG_COLOURS.indices.filter { bits and (1 shl it) != 0 }.takeIf { it.isNotEmpty() }?.joinToString(prefix = "tag ") { TagNames.of(it) } },
        details?.takeIf { it.isNotBlank() },
    ).joinToString()
}

/** A name's colour: the accent's for a folder already opened, when Settings marks those. */
@Composable
internal fun nameTint(entry: FileEntry, plain: Color, selected: Boolean): Color =
    if (!selected && entry.isDirectory && app.strata.settings.AppSettings.markVisited && entry.path in Visited) lerp(plain, LocalSkin.current.colors.accent, 0.7f) else plain

/** True for what is drawn inside the grid, where icons are sized to fill their cells. */
internal val LocalInGrid = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The icon for a file or folder. A folder also carries its marks: its app's icon and what it mostly holds. */
@Composable
internal fun KindIcon(entry: FileEntry, selected: Boolean, base: Dp) {
    if (!entry.isDirectory) {
        Box(Modifier.morphing(entry.path)) { KindIconCore(entry, selected, base) }
        return
    }
    val active = LocalSkin.current
    val context = LocalContext.current
    val box = base * active.skin.layout.iconScale.coerceIn(0.7f, 1.4f)
    val set = active.skin.layout.iconSet
    val looks = FolderLooks.version
    // No symbol over a folder that shows a picture or symbol of its own.
    val own = remember(entry.path, looks) { FolderLooks.cover(context, entry.path) != null || FolderLooks.role(context, entry.path) != null }
    val dot by produceState(NO_DOT, entry.path, entry.lastModified) {
        value = withContext(Dispatchers.IO) { runCatching { FolderDots.read(entry.path, entry.lastModified) }.getOrDefault(NO_DOT) }
    }
    val facts by produceState(FolderFacts(), entry.path, entry.lastModified) { value = FolderBadges.of(context, entry) }
    // Folders coloured and stamped by what they are for, as on Windows, macOS and Ubuntu. A colour the
    // person gave the folder comes first, and icon packs keep their own folder pictures.
    // The colour given to this one folder. The colour for all folders is only the base for plain ones.
    val chosen = LocalFolderColors.current.byPath[entry.path]
    val type = if (ViewTuning.folderTypes && !set.drawn) FolderTypes.of(entry.name, facts.mostly, set) else null
    val tint = chosen ?: type?.color ?: LocalFolderColors.current.all ?: active.colors.folder
    val plain = !own && !set.drawn && FolderDots.shownIcon(dot) == null && dot.cover == null
    Box(Modifier.morphing(entry.path), contentAlignment = Alignment.Center) {
        // The symbol goes on the plain folder only: a folder showing its pictures already says what it holds.
        val stamp = if (!selected && ViewTuning.folderBadges && plain) type?.icon ?: facts.mostly?.icon(set) else null
        KindIconCore(entry, selected, base, folderTint = if (chosen == null) type?.color else null, stamp = stamp, stampTint = tint)
        if (!selected && ViewTuning.folderBadges) {
            FolderMarks(facts, box, tint, symbol = null)
        }
    }
}

/** The coloured icon for a file, drawn in the skin's icon style. */
@Composable
private fun KindIconCore(entry: FileEntry, selected: Boolean, base: Dp, folderTint: Color? = null, stamp: androidx.compose.ui.graphics.vector.ImageVector? = null, stampTint: Color = Color.Unspecified, bigTick: Boolean = !ViewTuning.cornerTick) {
    if (!bigTick) {
        // The file stays as it is, picture and all; a small tick pops onto the icon's bottom-right corner.
        val box = base * LocalSkin.current.skin.layout.iconScale.coerceIn(0.7f, 1.4f)
        val shown by animateFloatAsState(if (selected) 1f else 0f, LocalMotion.current.spatial(), label = "corner tick")
        // In a grid the tick sits on the cell's icon box, the folder's size, so a smaller file icon gets the
        // same tick in the same place instead of one that covers its label.
        val cell = LocalTickBox.current?.coerceAtLeast(box) ?: box
        Box(Modifier.size(cell), contentAlignment = Alignment.Center) {
            KindIconCore(entry, false, base, folderTint, stamp, stampTint, bigTick = true)
            if (shown > 0.01f) CornerTick(cell, shown, Modifier.align(Alignment.BottomEnd))
        }
        return
    }
    val active = LocalSkin.current
    val colors = active.colors
    // The skin can make every file icon a little larger or smaller.
    val box = base * active.skin.layout.iconScale.coerceIn(0.7f, 1.4f)
    val motion = LocalMotion.current
    val kind = remember(entry.path, entry.isDirectory) { entry.kind() }
    val set = active.skin.layout.iconSet
    // A skin can drop the badge behind folders, files or both.
    // In the grid a folder is the whole folder shape, filling its box, rather than a small symbol on a badge.
    val bare = if (kind == FileKind.FOLDER) active.skin.layout.bareFolders || LocalInGrid.current else active.skin.layout.bareFiles
    val style = if (bare) IconStyle.PLAIN else active.skin.layout.iconStyle
    val tint = if (kind == FileKind.FOLDER) {
        // The person's colour for this folder or for all folders, else the icon set's or the skin's.
        LocalFolderColors.current.byPath[entry.path] ?: (if (set.drawn) null else folderTint)
            ?: LocalFolderColors.current.all ?: if (set.drawn) IconPacks.folderColor(set.pack!!) else colors.folder
    } else if (active.skin.layout.oneKindColor) {
        colors.accent
    } else {
        extensionColor(entry.extension) ?: kind.color(colors)
    }
    val solid = style == IconStyle.FILLED || style == IconStyle.GRADIENT
    val wash = (0.16f * active.skin.layout.badgeStrength).coerceIn(0.04f, 0.6f)
    // What the icon is painted in, and the symbol on it: a tile that carries its symbol, or a symbol that shows on the page.
    // A folder without a tile keeps exactly the colour the skin or the person gave it.
    val (paint, glyph) = remember(active, tint, style, kind) {
        when {
            solid -> tint.tile()
            kind == FileKind.FOLDER -> tint to tint
            else -> active.symbol(tint, if (style == IconStyle.TONAL) wash else 0f).let { it to it }
        }
    }
    // 0 = the file's icon, 1 = the tick. Halfway the icon has shrunk away and the tick starts to grow.
    val tick by animateFloatAsState(if (selected) 1f else 0f, motion.spatial(), label = "tick")
    val ticked = tick > 0.5f
    val fill by animateColorAsState(
        when {
            selected -> colors.accent
            style == IconStyle.TONAL -> tint.copy(alpha = wash)
            style == IconStyle.FILLED -> paint
            else -> colors.accent.copy(alpha = 0f)
        },
        motion.effect(160),
        label = "icon fill",
    )
    val shape = remember(active.skin.layout.iconShape, active.skin.shape.thumbnail) {
        active.skin.layout.iconShape.toShape(active.skin.shape.thumbnail.dp)
    }
    // Under the fill: the gradient badge or the ring, which the selection colour then covers.
    val badge = when (style) {
        IconStyle.GRADIENT -> Modifier.background(
            Brush.linearGradient(listOf(lerp(paint, Color.White, 0.35f), paint, lerp(paint, Color.Black, 0.25f))),
        )
        IconStyle.OUTLINED -> Modifier.border(1.5.dp, paint.copy(alpha = 0.8f), shape)
        else -> Modifier
    }
    // A photo, a video or an app shows itself instead of an icon, once its small picture is ready.
    // A folder can carry a cover photo and its own symbol, chosen from Folder look.
    val context = LocalContext.current
    val looks = FolderLooks.version
    val isFolder = kind == FileKind.FOLDER
    val ownCover = remember(entry.path, isFolder, looks) { if (isFolder) FolderLooks.cover(context, entry.path) else null }
    val symbol = remember(entry.path, isFolder, looks) { if (isFolder) FolderLooks.role(context, entry.path) else null }
    // What the folder's own .strata file and pictures say about it (see FolderDots).
    val dot by produceState(if (isFolder) null else NO_DOT, entry.path, entry.lastModified, isFolder) {
        if (isFolder) value = withContext(Dispatchers.IO) { runCatching { FolderDots.read(entry.path, entry.lastModified) }.getOrDefault(NO_DOT) }
    }
    // A picture named icon.png (or named in .strata) becomes the folder's icon, as MiXplorer's icon files do.
    // MiXplorer's .foldericon has no extension, so it is named as a picture for the loader.
    val shownIcon = FolderDots.shownIcon(dot)
    val dotIconEntry = remember(shownIcon) {
        shownIcon?.let { FileEntry(it.path, if ('.' in it.name.drop(1)) it.name else it.name + ".png", false, it.length(), it.lastModified()) }
    }
    val dotIcon = dotIconEntry?.let { rememberThumbnail(it, box) }
    val dotCoverEntry = remember(dot?.cover) { dot?.cover?.let { FileEntry(it.path, it.name, false, it.length(), it.lastModified()) } }
    val dotCover = dotCoverEntry?.let { rememberThumbnail(it, box) }
    // A picture named folder.jpg or cover.jpg (or one named in .strata) sits inside the folder, as in Windows.
    if (isFolder && ownCover == null && dotIcon == null && symbol == null && !set.drawn && tick < 0.01f && dotCover != null) {
        FolderWithPictures(listOf(dotCover), tint, box, set)
        return
    }
    val cover = ownCover ?: dotIcon ?: dotCover
    // A plain folder with photos, videos or PDFs inside shows a few of them peeking out, as in Windows,
    // unless the person or the folder's .strata file turned that off. Packs keep their own folder
    // pictures, and picking a folder shows the tick instead.
    val previewOn = remember(dot, looks) { dot?.let { FolderDots.previewOn(context, entry.path, it) } ?: false }
    // Only where folders are drawn as the whole folder shape: on a small badge the pictures could not be made out.
    if (isFolder && previewOn && style == IconStyle.PLAIN && cover == null && symbol == null && !set.drawn && tick < 0.01f && FolderWithPreview(entry, tint, box, set, 1f)) return
    val thumb = rememberThumbnail(entry, box)
    val thumbnail = cover ?: thumb
    if (thumbnail != null) {
        Box(Modifier.size(box), contentAlignment = Alignment.Center) {
            Image(
                bitmap = thumbnail,
                contentDescription = null,
                // A cover chosen for a folder always fills it; a file's own picture as set in View options.
                contentScale = if (cover != null || ViewTuning.cropThumbnails) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.size(box).clip(shape).graphicsLayer { alpha = 1f - 0.65f * tick },
            )
            if (tick > 0.01f) {
                Box(
                    Modifier
                        .size(box * 0.62f)
                        .graphicsLayer {
                            scaleX = tick
                            scaleY = tick
                        }
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(box * 0.4f))
                }
            }
        }
        return
    }
    val role = remember(entry.path, entry.isDirectory, symbol) { symbol ?: entry.iconRole() }
    val picture = rememberPackIcon(set, role)
    if (picture != null) {
        // A pack's full-colour picture carries no badge; the tick grows over it when selected.
        // A folder colour the person chose turns the pack's folder to that colour.
        val chosen = if (kind == FileKind.FOLDER) LocalFolderColors.current.colorFor(entry.path) else null
        val mono = active.skin.layout.oneKindColor && kind != FileKind.FOLDER
        val recolour = remember(set, chosen, mono, colors.accent) {
            if (mono) monochrome(colors.accent) else folderRecolour(set.pack!!, chosen)
        }
        Box(Modifier.size(box), contentAlignment = Alignment.Center) {
            Image(
                bitmap = picture,
                contentDescription = null,
                colorFilter = recolour,
                modifier = Modifier.size(box).graphicsLayer { alpha = 1f - 0.65f * tick },
            )
            if (tick > 0.01f) {
                Box(
                    Modifier
                        .size(box * 0.62f)
                        .graphicsLayer {
                            scaleX = tick
                            scaleY = tick
                        }
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(box * 0.4f))
                }
            }
        }
        return
    }
    Box(
        Modifier
            .size(box)
            .clip(shape)
            .then(badge)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (ticked) Icons.Filled.Check else symbol?.let { FolderLooks.vector(it) } ?: kind.icon(active.skin.layout.iconSet),
            contentDescription = null,
            tint = when {
                ticked -> colors.onAccent
                else -> glyph
            },
            modifier = Modifier
                .size(if (style == IconStyle.PLAIN && !ticked) box else box * 0.58f)
                .graphicsLayer {
                    val pop = 0.55f + 0.45f * abs(tick - 0.5f) * 2f
                    scaleX = pop
                    scaleY = pop
                },
        )
        if (stamp != null && tick < 0.01f) FolderStamp(stamp, box, stampTint)
        // The type, written on a tag across the foot of the icon, so a PDF, an EPUB and a TXT are told
        // apart without reading the name, as Samsung's My Files and MiXplorer do.
        val label = remember(entry.path, kind) { if (kind == FileKind.FOLDER || kind == FileKind.IMAGE || kind == FileKind.VIDEO) null else entry.typeLabel() }
        if (label != null && box >= 28.dp) {
            val density = LocalDensity.current
            val size = with(density) { (box * 0.2f).toSp() }.value.coerceIn(7f, 12f).sp
            Text(
                label,
                color = Color(Colors.onColor(paint.toArgb())),
                fontSize = size,
                lineHeight = size,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = box * 0.1f)
                    .graphicsLayer { alpha = 1f - tick }
                    .clip(RoundedCornerShape(3.dp)) // look: the label drawn on a file's icon
                    .background(paint)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: FileEntry,
    selected: Boolean,
    showFolder: Boolean,
    /** 1 is the skin's own row size; pinching makes it larger. */
    scale: Float,
    /** The row's shape in a joined list, or null when the list isn't one. */
    join: RoundedCornerShape?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = LocalSkin.current
    val colors = active.colors
    val layout = active.skin.layout
    val motion = LocalMotion.current
    val context = LocalContext.current
    val corner = if (layout.rowCards) active.skin.shape.card.dp else rowCorner(active.skin.shape.card, compact = false)
    val press = rememberPressFeel(rest = corner, held = corner * 0.6f, squeezeTo = if (layout.rowCards) 0.97f else 0.985f)
    val (nameColor, detailColor) = rowTextColors(selected)
    // A folder says how many things it holds; the count is made off the main thread the first time the row shows.
    val folderItems by androidx.compose.runtime.produceState(
        initialValue = if (entry.isDirectory) FolderCounts.cached(entry.path, entry.lastModified) else null,
        entry.path, entry.lastModified,
    ) {
        if (entry.isDirectory && value == null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FolderCounts.count(entry.path, entry.lastModified) }
        }
    }
    val details = remember(entry.path, entry.size, entry.lastModified, showFolder, folderItems) {
        when {
            showFolder -> Paths.parent(entry.path) ?: "/"
            entry.isDirectory -> folderDetails(context, folderItems, entry.lastModified)
            else -> entry.details(context)
        }
    }
    val base = modifier.fillMaxWidth().squeeze(press)
    Row(
        // A plain row is see-through, but its press and selection still get the skin's round corners.
        (
            when {
                layout.rowCards -> base.skinCard(press.corner)
                join != null -> base.joinedRow(join)
                else -> base.clip(RoundedCornerShape(press.corner))
            }
            )
            .selectedLook(selected, if (join != null && !layout.rowCards) join else RoundedCornerShape(press.corner))
            .combinedClickable(
                interactionSource = press.interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .saysFile(entry, selected, details)
            .heightIn(min = layout.rowHeight.dp * scale * ViewTuning.rowHeightScale)
            .padding(horizontal = if (layout.rowCards || join != null) 16.dp else 12.dp, vertical = ViewTuning.rowPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.iconTap(entry, onLongClick)) { KindIcon(entry, selected, (layout.rowHeight - 24).coerceIn(28, 48).dp * scale) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileNameText(
                    app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
                    style = if (scale >= 1.4f) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    color = nameTint(entry, nameColor, selected),
                    fontWeight = if (layout.boldNames) FontWeight.SemiBold else null,
                    // Wrapped: a long name runs on to more lines instead of being cut.
                    maxLines = if (LocalRowStyle.current == RowStyle.WRAPPED) 6 else 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TagDots(entry.path)
            }
            Text(
                details,
                style = if (scale >= 1.4f) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                color = detailColor,
                maxLines = if (LocalRowStyle.current == RowStyle.WRAPPED) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The corner of a list row that isn't a card: the skin's card corner, kept small enough to suit a row. */
private fun rowCorner(card: Int, compact: Boolean): Dp = card.coerceAtMost(if (compact) 12 else 22).dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactRow(
    entry: FileEntry,
    selected: Boolean,
    join: RoundedCornerShape?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSkin.current.colors
    val motion = LocalMotion.current
    val context = LocalContext.current
    val (nameColor, detailColor) = rowTextColors(selected)
    val shape = join ?: RoundedCornerShape(rowCorner(LocalSkin.current.skin.shape.card, compact = true))
    // Minimal: names only, in thinner rows.
    val minimal = LocalRowStyle.current == RowStyle.MINIMAL
    Row(
        modifier
            .fillMaxWidth()
            .then(if (join != null) Modifier.joinedRow(join) else Modifier.clip(shape))
            .selectedLook(selected, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .saysFile(entry, selected, if (entry.isDirectory || minimal) null else app.strata.settings.Sizes.short(context, entry.size))
            .height(if (minimal) 32.dp else 40.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.iconTap(entry, onLongClick)) { KindIcon(entry, selected, if (minimal) 18.dp else 24.dp) }
        Spacer(Modifier.width(if (minimal) 10.dp else 12.dp))
        FileNameText(
            app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = nameTint(entry, nameColor, selected),
            fontWeight = if (LocalSkin.current.skin.layout.boldNames) FontWeight.SemiBold else null,
            maxLines = 1,
        )
        TagDots(entry.path, 6.dp)
        if (!entry.isDirectory && !minimal) {
            Spacer(Modifier.width(8.dp))
            Text(
                remember(entry.size) { app.strata.settings.Sizes.short(context, entry.size) },
                style = MaterialTheme.typography.bodySmall,
                color = detailColor,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** How big a file's icon is next to a folder's in the grid. */
private const val FILE_SHARE = 0.84f

/** The icon size of the grid cell being drawn, so a smaller file icon gets the same corner tick as a folder. */
internal val LocalTickBox = androidx.compose.runtime.compositionLocalOf<Dp?> { null }

@Composable
private fun GridCell(
    entry: FileEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The cell's width in dp, and the share of it the icon fills. Both are set by pinching. */
    tile: Int,
    /** The cell's width in pixels. */
    cellWidth: Int,
    fill: Float,
    modifier: Modifier = Modifier,
) {
    val active = LocalSkin.current
    val colors = active.colors
    val motion = LocalMotion.current
    val corner = active.skin.shape.card.coerceAtMost(if (tile >= 132) 28 else 20).dp
    val press = rememberPressFeel(rest = corner, held = corner * 0.6f)
    val (nameColor, detailColor) = rowTextColors(selected)
    val room = if (tile < 76) 3.dp else 6.dp
    Column(
        modifier
            .fillMaxWidth()
            .squeeze(press)
            // Picked cells are square boxes that reach the gap, so neighbours meet exactly, as in MiXplorer.
            .then(if (ViewTuning.cornerTick) Modifier.squareSelection(selected, ViewTuning.gridGap / 2) else Modifier)
            .clip(RoundedCornerShape(press.corner))
            .then(if (ViewTuning.cornerTick) Modifier else Modifier.selectedLook(selected, RoundedCornerShape(press.corner)))
            .combinedClickable(
                interactionSource = press.interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .saysFile(entry, selected)
            .padding(horizontal = room, vertical = ViewTuning.gridPad),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The icon fills its share of the cell, and never spills over when the skin enlarges icons.
        val inner = tile - if (tile < 76) 6 else 12
        val scale = active.skin.layout.iconScale.coerceIn(0.7f, 1.4f)
        val full = minOf(inner * fill, inner / scale)
        // A file's badge is a full square, where a folder picture has air around it: files are drawn a little
        // smaller so both look the same size, in a box of the same height so names line up across a row.
        Box(Modifier.padding(top = 4.dp).size((full * scale).dp).iconTap(entry, onLongClick), contentAlignment = Alignment.Center) {
            // An icon pack's pictures are already evened against its own folder (EvenSize), so they keep their size.
            val share = if (entry.isDirectory || active.skin.layout.iconSet.drawn) 1f else FILE_SHARE
            androidx.compose.runtime.CompositionLocalProvider(LocalTickBox provides (full * scale).dp) {
                KindIcon(entry, selected, (full * share).dp)
            }
            Box(Modifier.align(Alignment.BottomEnd)) { TagDots(entry.path, 7.dp) }
        }
        Spacer(Modifier.height(4.dp))
        FileNameText(
            app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
            style = when {
                tile >= 180 -> MaterialTheme.typography.bodyLarge
                tile >= 108 -> MaterialTheme.typography.bodyMedium
                tile >= 72 -> MaterialTheme.typography.bodySmall
                else -> MaterialTheme.typography.labelSmall
            },
            color = nameTint(entry, nameColor, selected),
            fontWeight = if (active.skin.layout.boldNames) FontWeight.SemiBold else null,
            maxLines = ViewTuning.nameLines,
            textAlign = TextAlign.Center,
            width = with(LocalDensity.current) { (cellWidth - room.roundToPx() * 2).coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The small tick on a picked grid icon's corner, ringed in the card colour so it stands clear of any picture. */
@Composable
private fun CornerTick(box: Dp, shown: Float, modifier: Modifier = Modifier) {
    val active = LocalSkin.current
    val colors = active.colors
    val own = colors.parts[Part.SELECTED_ROW]
    val tint = own ?: colors.accent
    // On a filled selection the tick turns over, so it still shows against the fill.
    val solid = active.skin.layout.selected == SelectedRow.SOLID
    val fill = if (solid) (own?.let { Color(Colors.onColor(it.toArgb())) } ?: colors.onAccent) else tint
    val mark = if (solid) tint else colors.onAccent
    val size = (box * 0.38f).coerceIn(16.dp, 26.dp)
    Box(
        modifier
            .offset(x = size * 0.3f, y = size * 0.3f)
            .size(size)
            .graphicsLayer { scaleX = shown; scaleY = shown; alpha = shown.coerceIn(0f, 1f) }
            .clip(CircleShape)
            .background(if (solid) tint else colors.card)
            .padding(2.dp)
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = mark, modifier = Modifier.size(size * 0.62f))
    }
}

/**
 * A picked grid cell: a plain square fill in the skin's selection colour, grown by [bleed] on every side so
 * picked neighbours touch with no gap and no rounded corners. Nothing is cut off or left outside it.
 */
@Composable
private fun Modifier.squareSelection(selected: Boolean, bleed: Dp): Modifier {
    val active = LocalSkin.current
    val amount by animateFloatAsState(if (selected) 1f else 0f, LocalMotion.current.effect<Float>(160), label = "square selection")
    if (amount <= 0f) return this
    val own = active.colors.parts[Part.SELECTED_ROW]
    val tint = own ?: active.colors.accent
    // A skin whose accent is as dark as its page (Ayu) would show no fill at all: the text colour carries it then.
    val page = active.colors.background
    val hidden = kotlin.math.abs(tint.luminance() - page.luminance()) < 0.06f
    val wash = if (hidden) active.colors.text.copy(alpha = 0.16f) else tint.copy(alpha = app.strata.skin.PALE)
    val fill = if (active.skin.layout.selected == SelectedRow.SOLID) tint else (own?.takeIf { it.alpha < 0.5f } ?: wash)
    return drawBehind {
        val b = bleed.toPx()
        drawRect(fill.copy(alpha = fill.alpha * amount), topLeft = Offset(-b, -b), size = Size(size.width + b * 2, size.height + b * 2))
    }
}

/** How the skin marks a selected row or cell, eased in and out. */
@Composable
internal fun Modifier.selectedLook(selected: Boolean, shape: Shape = RectangleShape): Modifier {
    val active = LocalSkin.current
    val amount by animateFloatAsState(if (selected) 1f else 0f, LocalMotion.current.effect<Float>(160), label = "selected")
    if (amount <= 0f) return this
    val own = active.colors.parts[Part.SELECTED_ROW]
    val tint = own ?: active.colors.accent
    if (ViewTuning.cornerTick) return cardSelection(amount, shape, active.skin.layout.selected, tint, own)
    return when (active.skin.layout.selected) {
        SelectedRow.WASH -> (own ?: tint.copy(alpha = 0.18f)).let { wash -> background(wash.copy(alpha = wash.alpha * amount), shape) }
        SelectedRow.SOLID -> background(tint.copy(alpha = tint.alpha * amount), shape)
        SelectedRow.OUTLINE -> border(2.dp, tint.copy(alpha = tint.alpha * amount), shape)
        SelectedRow.BAR -> background(tint.copy(alpha = 0.1f * amount), shape).drawBehind {
            drawRect(tint.copy(alpha = amount), size = Size(4.dp.toPx(), size.height))
        }
    }
}

/**
 * A picked cell or row drawn a little inside its bounds, so picked neighbours never touch, in the skin's
 * own style: a wash becomes an outline with a light fill; filled, outline and bar skins keep theirs.
 */
private fun Modifier.cardSelection(
    amount: Float, shape: Shape, style: SelectedRow, tint: Color, own: Color?,
): Modifier = drawWithContent {
    val inset = 3.dp.toPx()
    val box = Size(size.width - inset * 2, size.height - inset * 2)
    val outline = shape.createOutline(box, layoutDirection, this)
    translate(inset, inset) {
        when (style) {
            // As MiXplorer does: a soft fill of the skin's colour and no line round it; the round tick says the rest.
            SelectedRow.WASH, SelectedRow.OUTLINE -> {
                val wash = own?.takeIf { it.alpha < 0.5f } ?: tint.copy(alpha = 0.22f)
                drawOutline(outline, wash.copy(alpha = wash.alpha * amount))
            }
            SelectedRow.SOLID -> drawOutline(outline, tint.copy(alpha = tint.alpha * amount))
            SelectedRow.BAR -> {
                drawOutline(outline, tint.copy(alpha = 0.1f * amount))
                // The bar follows the row's rounded corners.
                clipPath(androidx.compose.ui.graphics.Path().apply {
                    when (outline) {
                        is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
                        is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
                        is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
                    }
                }) {
                    drawRect(tint.copy(alpha = amount), size = Size(4.dp.toPx(), box.height))
                }
            }
        }
    }
    // The icon carries the tick (CornerTick).
    drawContent()
}

/** The colours of a row's name and details. On a filled selection both turn to the colour that reads on it. */
@Composable
internal fun rowTextColors(selected: Boolean): Pair<Color, Color> {
    val active = LocalSkin.current
    val colors = active.colors
    if (!selected) return colors.fileName to colors.fileDetails
    // What selectedLook and squareSelection really draw: with the corner tick, a wash is light even in a skin whose own colour
    // is solid, unless that colour is see-through already.
    val ownIsLight = (colors.parts[Part.SELECTED_ROW]?.alpha ?: 1f) < 0.5f
    when (active.skin.layout.selected) {
        SelectedRow.WASH -> return if (ViewTuning.cornerTick && !ownIsLight) active.pickedPale else active.pickedText
        SelectedRow.OUTLINE -> return if (ViewTuning.cornerTick) active.pickedPale else colors.fileName to colors.fileDetails
        // A bar down the side over a faint wash, never a filled row.
        SelectedRow.BAR -> return active.pickedPale
        SelectedRow.SOLID -> Unit
    }
    val on = colors.parts[Part.SELECTED_ROW]?.let { Color(Colors.onColor(it.toArgb())) } ?: colors.onAccent
    return on to on.copy(alpha = 0.9f)
}

/** The group headings for [shown], kept while the list and its sorting stay the same. */
@Composable
private fun rememberGroups(shown: List<FileEntry>, grouped: Boolean, sortKey: SortKey, foldersFirst: Boolean): Map<Int, String> {
    val context = LocalContext.current
    return remember(shown, grouped, sortKey, foldersFirst) { if (grouped) groupHeads(shown, sortKey, foldersFirst, context) else emptyMap() }
}
