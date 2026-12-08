package app.strata.browser

import android.text.format.Formatter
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.ViewMode
import app.strata.elevated.ElevatedMode
import app.strata.elevated.ElevatedState
import app.strata.elevated.RoutingFileSystem
import app.strata.skin.IconStyle
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths

/** One folder view: its path bar and its files. Two of these sit side by side on wide screens. */
@Composable
fun Pane(
    tab: TabState,
    root: String,
    viewMode: ViewMode,
    showFocus: Boolean,
    focused: Boolean,
    onOpenPath: (String) -> Unit,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
    onSearchChange: (size: Int, age: Int) -> Unit,
    onCloseSearch: () -> Unit,
    elevated: ElevatedState,
    onSetUpElevated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSkin.current.colors
    val needsHelper = remember(tab.path) { RoutingFileSystem.needsHelper(tab.path) }
    Column(modifier) {
        if (showFocus) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(if (focused) colors.accent else Color.Transparent))
        }
        val search = tab.search
        if (search == null) {
            Breadcrumbs(tab.path, root, onOpenPath)
        } else {
            SearchHeader(tab, search, onSearchChange, onCloseSearch)
        }
        if (needsHelper && elevated.connected) {
            HelperStrip(
                when (elevated.mode) {
                    ElevatedMode.ROOT -> "Opened with root access"
                    ElevatedMode.ADB -> "Opened through wireless debugging"
                    else -> "Opened through Shizuku"
                },
            )
        }
        Box(Modifier.fillMaxSize()) {
            val shown = tab.shown
            when {
                search == null && tab.loading && shown.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                search == null && needsHelper && !elevated.connected && !tab.loading &&
                    (tab.error != null || (tab.entries.isEmpty() && tab.filter.isBlank())) ->
                    LockedFolder(elevated, onSetUpElevated, Modifier.align(Alignment.Center))
                search == null && tab.error != null -> Message(tab.error, Modifier.align(Alignment.Center))
                shown.isEmpty() -> Message(
                    when {
                        search != null && search.running -> "Searching…"
                        search != null -> "Nothing matches in this folder or its subfolders"
                        tab.filter.isNotBlank() -> "Nothing here matches \"${tab.filter}\""
                        else -> "This folder is empty"
                    },
                    Modifier.align(Alignment.Center),
                )
                viewMode == ViewMode.GRID -> FileGrid(tab, shown, onClick, onLongClick)
                else -> FileList(tab, shown, viewMode == ViewMode.COMPACT, onClick, onLongClick)
            }
        }
    }
}

@Composable
private fun Breadcrumbs(path: String, root: String, onOpen: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    val segments = remember(path, root) { Paths.segments(path, root) }
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.animateScrollTo(scroll.maxValue) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 2.dp),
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
private fun SearchHeader(tab: TabState, search: DeepSearch, onChange: (Int, Int) -> Unit, onClose: () -> Unit) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val n = search.results.size
                Text(
                    "${if (n == 1) "1 result" else "$n results"}${if (search.running) "…" else ""} for \"${search.text}\"",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "in ${Paths.name(tab.path).ifEmpty { "/" }} and its subfolders",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (search.running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close search") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { onChange((search.size + 1) % SIZE_FILTERS.size, search.age) },
                label = { Text(SIZE_FILTERS[search.size].first) },
            )
            AssistChip(
                onClick = { onChange(search.size, (search.age + 1) % AGE_FILTERS.size) },
                label = { Text(AGE_FILTERS[search.age].first) },
            )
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
        FilledTonalButton(onClick = onSetUp) { Text("Set up elevated access") }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(32.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = LocalSkin.current.colors.textSecondary,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun FileList(
    tab: TabState,
    shown: List<FileEntry>,
    compact: Boolean,
    onClick: (FileEntry) -> Unit,
    onLongClick: (FileEntry) -> Unit,
) {
    val active = LocalSkin.current
    val cards = active.skin.layout.rowCards && !compact
    LazyColumn(
        contentPadding = PaddingValues(
            start = if (cards) 12.dp else 0.dp, end = if (cards) 12.dp else 0.dp, top = 4.dp, bottom = 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(if (cards) 8.dp else 0.dp),
    ) {
        items(shown, key = { it.path }) { entry ->
            val selected = entry.path in tab.selection
            if (compact) {
                CompactRow(entry, selected, { onClick(entry) }, { onLongClick(entry) })
            } else {
                FileRow(entry, selected, tab.search != null, { onClick(entry) }, { onLongClick(entry) })
                if (active.skin.layout.dividers && !cards) {
                    HorizontalDivider(color = active.colors.line.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun FileGrid(tab: TabState, shown: List<FileEntry>, onClick: (FileEntry) -> Unit, onLongClick: (FileEntry) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(shown, key = { it.path }) { entry ->
            GridCell(entry, entry.path in tab.selection, { onClick(entry) }, { onLongClick(entry) })
        }
    }
}

/** The coloured icon for a file, drawn in the skin's icon style. */
@Composable
private fun KindIcon(entry: FileEntry, selected: Boolean, box: Dp) {
    val active = LocalSkin.current
    val colors = active.colors
    val style = active.skin.layout.iconStyle
    val kind = remember(entry.path, entry.isDirectory) { entry.kind() }
    val tint = kind.color(colors)
    Box(
        Modifier
            .size(box)
            .clip(RoundedCornerShape(active.skin.shape.thumbnail.dp))
            .background(
                when {
                    selected -> colors.accent
                    style == IconStyle.TONAL -> tint.copy(alpha = 0.16f)
                    style == IconStyle.FILLED -> tint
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
                style == IconStyle.FILLED -> if (colors.isDark) Color.Black else Color.White
                else -> tint
            },
            modifier = Modifier.size(if (style == IconStyle.PLAIN && !selected) box else box * 0.58f),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(entry: FileEntry, selected: Boolean, showFolder: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val active = LocalSkin.current
    val colors = active.colors
    val layout = active.skin.layout
    val context = LocalContext.current
    val details = remember(entry.path, entry.size, entry.lastModified, showFolder) {
        if (showFolder) Paths.parent(entry.path) ?: "/" else entry.details(context)
    }
    val base = if (layout.rowCards) Modifier.fillMaxWidth().skinCard() else Modifier.fillMaxWidth()
    Row(
        base
            .background(if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = layout.rowHeight.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindIcon(entry, selected, (layout.rowHeight - 24).coerceIn(28, 48).dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactRow(entry: FileEntry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .height(40.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindIcon(entry, selected, 24.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            entry.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!entry.isDirectory) {
            Spacer(Modifier.width(8.dp))
            Text(
                remember(entry.size) { Formatter.formatShortFileSize(context, entry.size) },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(entry: FileEntry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val active = LocalSkin.current
    val colors = active.colors
    val shape = RoundedCornerShape(active.skin.shape.card.coerceAtMost(20).dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KindIcon(entry, selected, 56.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            entry.name,
            style = MaterialTheme.typography.bodySmall,
            color = colors.text,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
