package app.strata.tools

import androidx.compose.foundation.layout.aspectRatio
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.strata.browser.KindIcon
import app.strata.feel.LocalHaptics
import app.strata.motion.AnimatedText
import app.strata.motion.LocalMotion
import app.strata.motion.fadeSwitch
import app.strata.skin.Joined
import app.strata.skin.LocalSkin
import app.strata.skin.barTextButtonColors
import app.strata.skin.joinedRow
import app.strata.skin.skinCard
import app.strata.vfs.FileEntry
import app.strata.vfs.FolderSizes
import app.strata.vfs.Paths
import app.strata.vfs.SizeNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AnalyzerState(
    /** The folder that was measured. */
    val root: String = "",
    val tree: SizeNode? = null,
    val scanning: Boolean = false,
    /** The folder the walk is in right now. */
    val at: String = "",
    /** The folder being looked at, inside [root]. */
    val inside: String = "",
)

/** Holds the measured folder tree, so it survives turning the phone and looking at other screens. */
class AnalyzerViewModel : ViewModel() {
    private val _state = MutableStateFlow(AnalyzerState())
    val state: StateFlow<AnalyzerState> = _state.asStateFlow()
    private var job: Job? = null

    /** Measures [root], unless that is what is already shown. */
    fun show(root: String) {
        val now = _state.value
        if (now.root == root && (now.tree != null || now.scanning)) return
        scan(root)
    }

    fun scan(root: String = _state.value.root) {
        job?.cancel()
        _state.value = AnalyzerState(root = root, scanning = true, inside = root)
        job = viewModelScope.launch {
            val tree = withContext(Dispatchers.IO) {
                var last = 0L
                FolderSizes.scan(
                    File(root),
                    isCancelled = { !isActive },
                    onFolder = { path ->
                        // Often enough to look alive, seldom enough not to slow the walk.
                        val t = System.nanoTime()
                        if (t - last > 80_000_000L) {
                            last = t
                            _state.update { it.copy(at = path) }
                        }
                    },
                )
            }
            if (tree != null) _state.update { it.copy(tree = tree, scanning = false, at = "") }
        }
    }

    fun open(path: String) = _state.update { it.copy(inside = path) }

    /** One folder up, while that is still inside what was measured. False at the top. */
    fun up(): Boolean {
        val s = _state.value
        if (s.inside == s.root || s.inside.isEmpty()) return false
        _state.update { it.copy(inside = Paths.parent(s.inside)?.takeIf { p -> Paths.isInside(p, s.root) } ?: s.root) }
        return true
    }
}

/**
 * Where the space went: every folder with everything in it added up, biggest first.
 * Tap a folder to look inside it; the bars show each item's share of the folder it is in.
 */
@Composable
fun AnalyzerScreen(root: String, onBack: () -> Unit, onOpenFolder: (String) -> Unit) {
    val vm: AnalyzerViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    val motion = LocalMotion.current

    LaunchedEffect(root) { vm.show(root) }
    BackHandler(enabled = state.inside != state.root && state.tree != null) { vm.up() }

    val node = remember(state.tree, state.inside) { state.tree?.find(state.inside) ?: state.tree }
    val storage = remember { android.os.Environment.getExternalStorageDirectory().absolutePath }
    fun title(path: String): String = if (path == storage) "Internal storage" else Paths.name(path).ifEmpty { "Device" }
    // The biggest few items get a colour each, repeated on the ring at the top and on their rows.
    val tones = SLICES
    val restTone = colors.textSecondary.copy(alpha = 0.45f)
    val space = remember(state.tree) {
        runCatching { android.os.StatFs(storage).let { it.availableBytes to it.totalBytes } }.getOrNull()
    }
    // The way down from the measured folder to the one shown, for stepping back up in one tap.
    val crumbs = remember(state.root, node?.path) {
        val out = ArrayList<String>()
        var at: String? = node?.path
        while (at != null && out.size < 40) {
            out.add(at)
            if (at == state.root || at == "/") break
            at = Paths.parent(at)
        }
        out.reversed()
    }

    ToolScaffold(
        title = if (node != null) title(node.path) else "Storage analyser",
        subtitle = when {
            node != null -> "${Formatter.formatShortFileSize(context, node.bytes)} · ${count(node.files)}"
            state.scanning -> "Adding up folder sizes…"
            else -> null
        },
        onBack = { if (!vm.up()) onBack() },
        actions = {
            if (node != null) {
                TextButton(onClick = { onOpenFolder(node.path) }, colors = barTextButtonColors()) { Text("Open") }
                IconButton(onClick = { vm.scan() }) { PackIcon(IconRole.REFRESH, Icons.Filled.Refresh, contentDescription = "Measure again") }
            }
        },
    ) { padding ->
        if (node == null) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(
                    Modifier.size(64.dp),
                    color = colors.progress,
                    trackColor = colors.progressTrack,
                    strokeWidth = 6.dp,
                )
                Spacer(Modifier.height(20.dp))
                Text("Adding up folder sizes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (state.at.isEmpty()) "Starting…" else state.at.removePrefix(storage).ifEmpty { "/" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }
        } else {
            Column(Modifier.padding(padding)) {
            if (crumbs.size > 1) {
                val scroll = rememberScrollState()
                LaunchedEffect(crumbs) { scroll.animateScrollTo(Int.MAX_VALUE) }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    crumbs.forEachIndexed { index, path ->
                        val last = index == crumbs.lastIndex
                        if (index > 0) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            title(path),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (last) colors.text else colors.textSecondary,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .then(if (last) Modifier else Modifier.clickable { haptics.tap(); vm.open(path) })
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            AnimatedContent(targetState = node, transitionSpec = { fadeSwitch(motion) }, label = "folder") { shown ->
                val children = shown.children
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(Joined.Gap),
                ) {
                    item(key = "\u0000bar") {
                        // The folder as a ring: a slice for each of its biggest items, and one for all the rest.
                        val top = children.take(tones.size).filter { it.bytes > 0 }
                        val rest = (shown.bytes - top.sumOf { it.bytes }).coerceAtLeast(0)
                        val whole = shown.bytes.coerceAtLeast(1).toFloat()
                        val grow = remember(shown.path) { Animatable(0f) }
                        LaunchedEffect(shown.path) { grow.animateTo(1f, motion.effect(620)) }
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp).skinCard().padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // A large ring in the middle, the total inside it, and the key beneath in two columns.
                            Box(Modifier.fillMaxWidth(0.68f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                ShareRing(
                                    shares = top.map { it.bytes / whole } + rest / whole,
                                    tones = tones.take(top.size) + restTone,
                                    track = colors.progressTrack,
                                    grow = grow.value,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AnimatedText(
                                        Formatter.formatShortFileSize(context, shown.bytes),
                                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(count(shown.files), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, maxLines = 1)
                                    Text(
                                        if (shown.path == storage) "Internal storage" else shown.name,
                                        style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp).fillMaxWidth(0.6f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            val keys = top.mapIndexed { index, child ->
                                KeyItem(tones[index], child.name, child.bytes, child.bytes / whole, if (child.isDirectory && !child.isRest) ({ haptics.tap(); vm.open(child.path) }) else null)
                            } + (if (rest / whole > 0.004f) listOf(KeyItem(restTone, "Everything else", rest, rest / whole, null)) else emptyList())
                            for (pair in keys.chunked(2)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (k in pair) RingKey(k, Modifier.weight(1f))
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                            if (shown.path == storage && space != null) {
                                // The whole phone: what is counted here, what apps and the system use (which no file
                                // manager can read), and what is free.
                                val total = space.second.coerceAtLeast(1)
                                val free = space.first
                                val hidden = (total - free - shown.bytes).coerceAtLeast(0)
                                Spacer(Modifier.height(16.dp))
                                Text("The whole phone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(8.dp))
                                val filesTone = colors.accent
                                val systemTone = colors.textSecondary.copy(alpha = 0.55f)
                                Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50))) {
                                    drawRect(colors.progressTrack)
                                    val a = size.width * (shown.bytes.toFloat() / total) * grow.value
                                    val b = size.width * (hidden.toFloat() / total) * grow.value
                                    drawRect(filesTone, size = Size(a, size.height))
                                    drawRect(systemTone, topLeft = Offset(a, 0f), size = Size(b, size.height))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PhonePart(filesTone, "Your files", Formatter.formatShortFileSize(context, shown.bytes), Modifier.weight(1f))
                                    PhonePart(systemTone, "Apps, system", Formatter.formatShortFileSize(context, hidden), Modifier.weight(1f))
                                    PhonePart(colors.progressTrack, "Free", Formatter.formatShortFileSize(context, free), Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (children.isEmpty()) {
                        item(key = "\u0000empty") { Text("Nothing in here.", color = colors.textSecondary, modifier = Modifier.padding(16.dp)) }
                    }
                    itemsIndexed(children, key = { _, child -> if (child.isRest) "\u0000rest" else child.path }) { index, child ->
                        val shape = Joined.shape(index, children.size, active.skin.shape.card)
                        val share = if (shown.bytes > 0) child.bytes.toFloat() / shown.bytes else 0f
                        val grown by animateFloatAsState(share, motion.effect(420), label = "share")
                        val tone = tones.getOrNull(index) ?: colors.textSecondary.copy(alpha = 0.6f)
                        val toned = index < tones.size
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .joinedRow(shape)
                                .then(
                                    when {
                                        child.isRest -> Modifier
                                        child.isDirectory -> Modifier.clickable { haptics.tap(); vm.open(child.path) }
                                        // A file leads to the folder it is in.
                                        else -> Modifier.clickable { onOpenFolder(shown.path) }
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (child.isRest) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(colors.textSecondary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.MoreHoriz, contentDescription = null, tint = colors.textSecondary)
                                }
                            } else {
                                KindIcon(FileEntry(child.path, child.name, child.isDirectory, child.bytes, 0L), false, 40.dp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(child.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(
                                        Formatter.formatShortFileSize(context, child.bytes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                                Box(
                                    Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().height(if (toned) 8.dp else 6.dp).clip(RoundedCornerShape(50)).background(colors.progressTrack),
                                ) {
                                    Box(Modifier.fillMaxWidth(grown.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(tone))
                                }
                                Text(
                                    buildString {
                                        append(percent(share))
                                        if (child.isDirectory) append(" · ${count(child.files)}")
                                    },
                                    style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** The chart's own colours: vivid and far apart, the same in every skin, so one slice is easy to tell from the next. */
private val SLICES = listOf(Color(0xFF4F8DFF), Color(0xFF2CC5B5), Color(0xFFFFB83D), Color(0xFFFF6FA5), Color(0xFF9B7BF2))

/** A ring cut into slices, starting at the top and going clockwise. [grow] from 0 to 1 draws it in. */
@Composable
private fun ShareRing(shares: List<Float>, tones: List<Color>, track: Color, grow: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.14f
        val corner = Offset(stroke / 2, stroke / 2)
        val arc = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, useCenter = false, topLeft = corner, size = arc, style = Stroke(stroke))
        // A sliver of space between slices, unless there is only one.
        val gap = if (shares.count { it > 0.004f } > 1) 2.6f else 0f
        var start = -90f
        shares.forEachIndexed { index, share ->
            val sweep = 360f * share * grow
            if (sweep - gap > 0.5f) {
                drawArc(tones[index], start + gap / 2, sweep - gap, useCenter = false, topLeft = corner, size = arc, style = Stroke(stroke, cap = StrokeCap.Butt))
            }
            start += sweep
        }
    }
}

private class KeyItem(val tone: Color, val name: String, val bytes: Long, val share: Float, val onClick: (() -> Unit)?)

/** One entry of the ring's key: the slice's colour, what it is, its size and share. A folder's entry opens it. */
@Composable
private fun RingKey(item: KeyItem, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (item.onClick != null) Modifier.clickable(onClick = item.onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(item.tone))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${Formatter.formatShortFileSize(context, item.bytes)} · ${percent(item.share)}",
                style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1,
            )
        }
    }
}

/** One part of the whole-phone bar's key. */
@Composable
private fun PhonePart(tone: Color, name: String, size: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(name, style = MaterialTheme.typography.labelSmall, color = LocalSkin.current.colors.textSecondary, maxLines = 1)
            Text(size, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

private fun count(files: Int): String = if (files == 1) "1 file" else "%,d files".format(files)

private fun percent(share: Float): String {
    val p = share * 100
    return when {
        p <= 0f -> "0%"
        p < 0.1f -> "under 0.1%"
        p < 10f -> "%.1f%%".format(p)
        else -> "%.0f%%".format(p)
    }
}
