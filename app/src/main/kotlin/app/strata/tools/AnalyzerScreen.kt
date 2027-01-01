package app.strata.tools

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.strata.feel.ChoiceChip
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import app.strata.motion.BackSwipe
import app.strata.skin.Corner
import app.strata.vfs.Treemap
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.aspectRatio
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.text.format.Formatter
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
import androidx.compose.material.icons.rounded.Speed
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
import app.strata.skin.progressBars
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
    var testing by remember { mutableStateOf<String?>(null) }
    testing?.let { SpeedDialog(it) { testing = null } }
    var asMap by remember { mutableStateOf(mapPrefs(context).getBoolean("map", false)) }
    BackSwipe(enabled = state.inside != state.root && state.tree != null) { vm.up() }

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
        title = if (node != null) title(node.path) else "Storage use",
        subtitle = when {
            node != null -> "${app.strata.settings.Sizes.short(context, node.bytes)} · ${count(node.files)}"
            state.scanning -> "Adding up folder sizes…"
            else -> null
        },
        onBack = { if (!vm.up()) onBack() },
        actions = {
            if (node != null) {
                TextButton(onClick = { onOpenFolder(node.path) }, colors = barTextButtonColors()) { Text("Open") }
                IconButton(onClick = { testing = node.path }) { Icon(Icons.Rounded.Speed, contentDescription = "Test the write speed") }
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
                            // Ring or map: the map shows every item at once, each folder with what is inside it.
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                                for ((label, map) in listOf("Ring" to false, "Map" to true)) {
                                    ChoiceChip(
                                        selected = asMap == map,
                                        onClick = { asMap = map; mapPrefs(context).edit().putBoolean("map", map).apply() },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            if (asMap) {
                                SizeMap(
                                    shown, tones, restTone, grow.value,
                                    onOpen = { child ->
                                        haptics.tap()
                                        when {
                                            child.isDirectory -> vm.open(child.path)
                                            // A type box stands for files in this very folder.
                                            child.path == shown.path -> onOpenFolder(shown.path)
                                            else -> onOpenFolder(Paths.parent(child.path) ?: shown.path)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.95f),
                                    onUp = { if (vm.up()) haptics.tap() },
                                )
                                Text(
                                    "${app.strata.settings.Sizes.short(context, shown.bytes)} · ${count(shown.files)}. Tap a folder, or spread two fingers on it, to go in; pinch to come back out.",
                                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
                                )
                            }
                            // A large ring in the middle, the total inside it, and the key beneath in two columns.
                            if (!asMap) Box(Modifier.fillMaxWidth(0.68f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                ShareRing(
                                    shares = top.map { it.bytes / whole } + rest / whole,
                                    tones = tones.take(top.size) + restTone,
                                    track = colors.progressTrack,
                                    grow = grow.value,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AnimatedText(
                                        app.strata.settings.Sizes.short(context, shown.bytes),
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
                            if (!asMap) Spacer(Modifier.height(18.dp))
                            val keys = if (asMap) emptyList() else top.mapIndexed { index, child ->
                                KeyItem(tones[index], child.name, child.bytes, child.bytes / whole, if (child.isDirectory && !child.isRest) ({ haptics.tap(); vm.open(child.path) }) else null)
                            } + (if (!asMap && rest / whole > 0.004f) listOf(KeyItem(restTone, "Everything else", rest, rest / whole, null)) else emptyList())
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
                                // The colours here are explained under the bar, so it is never a wave, which has only one.
                                app.strata.skin.StorageBar(
                                    listOf(shown.bytes.toFloat() / total to filesTone, hidden.toFloat() / total to systemTone), colors.progressTrack, filesTone,
                                    height = 14.dp, grow = { grow.value },
                                    style = active.skin.progressBars.takeIf { it != app.strata.skin.ProgressBars.WAVY } ?: app.strata.skin.ProgressBars.SOLID,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PhonePart(filesTone, "Your files", app.strata.settings.Sizes.short(context, shown.bytes), Modifier.weight(1f).semantics(mergeDescendants = true) {})
                                    PhonePart(systemTone, "Apps, system", app.strata.settings.Sizes.short(context, hidden), Modifier.weight(1f).semantics(mergeDescendants = true) {})
                                    PhonePart(colors.progressTrack, "Free", app.strata.settings.Sizes.short(context, free), Modifier.weight(1f).semantics(mergeDescendants = true) {})
                                }
                                UsedOverTime(filesTone)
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
                            } else if (toned) {
                                // In the ring's colour, so each row is plainly its slice: a folder's own colour here
                                // would say one thing while its bar and slice said another.
                                Box(
                                    Modifier.size(40.dp).clip(Corner.ROW.shape).background(tone.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (child.isDirectory) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = tone,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            } else {
                                KindIcon(FileEntry(child.path, child.name, child.isDirectory, child.bytes, 0L), false, 40.dp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(child.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(
                                        app.strata.settings.Sizes.short(context, child.bytes),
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

/**
 * Used space over the days Strata has looked, from the storage history, with how much it changed.
 * Shown once there are snapshots from at least two days.
 */
@Composable
private fun UsedOverTime(tone: Color) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val points = remember { app.strata.home.StorageHistory.read(context) }
    if (points.size < 2) return
    val first = points.first()
    val last = points.last()
    val change = last.used - first.used
    val days = (last.day - first.day).coerceAtLeast(1)
    Spacer(Modifier.height(16.dp))
    Text("Over time", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
    Text(
        (if (change >= 0) "${app.strata.settings.Sizes.short(context, change)} more used" else "${app.strata.settings.Sizes.short(context, -change)} freed") +
            " in $days day${if (days == 1L) "" else "s"}" +
            (if (change > 0 && days >= 7) {
                val perDay = change / days
                val free = (last.total - last.used).coerceAtLeast(0)
                if (perDay > 0) " · full in about ${free / perDay} days at this rate" else ""
            } else ""),
        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    val low = points.minOf { it.used }
    val high = points.maxOf { it.used }
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        val span = (high - low).coerceAtLeast(1L).toFloat()
        val startDay = first.day
        val width = (last.day - startDay).coerceAtLeast(1L).toFloat()
        val path = androidx.compose.ui.graphics.Path()
        points.forEachIndexed { i, p ->
            val x = size.width * (p.day - startDay) / width
            val y = size.height - 4f - (size.height - 8f) * ((p.used - low) / span)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, tone, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        val y = size.height - 4f - (size.height - 8f) * ((last.used - low) / span)
        drawCircle(tone, 4.dp.toPx(), Offset(size.width, y))
    }
}

private fun mapPrefs(context: android.content.Context) = context.getSharedPreferences("analyser", android.content.Context.MODE_PRIVATE)

/**
 * The folder as a treemap: every item a box whose area is its size, biggest at the top left, and each big
 * enough folder showing its own biggest items inside it. A tap on a box opens it.
 */
@Composable
private fun SizeMap(
    node: SizeNode,
    tones: List<Color>,
    restTone: Color,
    grow: Float,
    onOpen: (SizeNode) -> Unit,
    modifier: Modifier = Modifier,
    /** Pinching in: back to the folder this one is in. */
    onUp: () -> Unit = {},
) {
    val context = LocalContext.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var canvas by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val gap = with(density) { 2.dp.toPx() }
    val nameLine = MaterialTheme.typography.labelMedium.lineHeight
    val labelH = with(density) { maxOf(30.dp.toPx(), nameLine.toPx() + 10.dp.toPx()) }
    // Up to 60 items each get a box. A crowded folder (hundreds of songs) keeps its folders and its very big
    // files as boxes, and puts the other files together by type ("MP3 · 612 files"), each type box showing
    // its biggest files inside it.
    val items = remember(node) {
        val all = node.children.filter { it.bytes > 0 }
        if (all.size <= 60) return@remember all
        val big = node.bytes / 50
        val own = all.filter { it.isDirectory || it.isRest || it.bytes >= big }.take(60)
        val grouped = (all - own.toSet()).groupBy { child -> child.name.substringAfterLast('.', "").takeIf { it.length in 1..5 && '.' in child.name }?.uppercase() ?: "Other" }
            .map { (type, files) ->
                SizeNode("$type · ${files.size} file${if (files.size == 1) "" else "s"}", node.path, false, files.sumOf { it.bytes }, files.size, files.sortedByDescending { it.bytes })
            }
        (own + grouped).sortedByDescending { it.bytes }
    }
    val boxes = remember(items, canvas) {
        Treemap.layout(items.map { it.bytes.toDouble() }, Treemap.Box(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat()))
    }
    val inner = remember(items, boxes) {
        items.mapIndexed { i, item ->
            val b = boxes[i]
            if (item.children.isEmpty() || item.isRest || b.w < labelH * 2.4f || b.h < labelH * 2.2f) emptyList()
            else {
                val kids = item.children.filter { it.bytes > 0 }.take(40)
                val area = Treemap.Box(b.x + gap * 2, b.y + labelH, b.w - gap * 4, b.h - labelH - gap * 2)
                kids.zip(Treemap.layout(kids.map { it.bytes.toDouble() }, area))
            }
        }
    }
    fun tone(i: Int, item: SizeNode): Color = when {
        item.isRest -> restTone
        i < tones.size -> tones[i]
        else -> androidx.compose.ui.graphics.lerp(tones[i % tones.size], restTone, 0.45f)
    }
    val corner = with(density) { 8.dp.toPx() }
    // What a see-through box lies on.
    val ground = LocalSkin.current.colors.card.compositeOver(LocalSkin.current.colors.background)
    val label = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val small = MaterialTheme.typography.labelSmall
    // A pinch grows the map under the fingers; spread far enough, the folder there opens, as if zooming in.
    var zoom by remember(node) { mutableStateOf(1f) }
    var focus by remember(node) { mutableStateOf(Offset.Zero) }
    val openNow by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val upNow by androidx.compose.runtime.rememberUpdatedState(onUp)
    fun under(p: Offset): SizeNode? {
        val i = boxes.indexOfFirst { (p.x to p.y) in it }
        val item = items.getOrNull(i) ?: return null
        val deeper = inner.getOrNull(i)?.firstOrNull { (p.x to p.y) in it.second }?.first
        return when {
            deeper != null && deeper.isDirectory -> deeper
            item.isDirectory && !item.isRest -> item
            else -> null
        }
    }
    Canvas(
        modifier
            .onSizeChanged { canvas = it }
            .clipToBounds()
            // Its boxes are only drawn; the same folders and files stand in the list under it, where each can be opened.
            .semantics { contentDescription = "Map of sizes. Everything on it is in the list below." }
            .pointerInput(items, boxes) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var start = 0f
                    var acted = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.filter { it.pressed }
                        if (fingers.isEmpty()) break
                        if (fingers.size < 2 || acted) continue
                        val a = fingers[0].position
                        val b = fingers[1].position
                        val span = (a - b).getDistance()
                        val middle = (a + b) / 2f
                        if (start == 0f) { start = span; focus = middle }
                        val ratio = span / start
                        zoom = ratio.coerceIn(0.7f, 1.8f)
                        event.changes.forEach { it.consume() }
                        when {
                            ratio > 1.5f -> under(focus)?.let { acted = true; openNow(it) }
                            ratio < 0.7f -> { acted = true; upNow() }
                        }
                    }
                    zoom = 1f
                }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                transformOrigin = if (size.width > 0) androidx.compose.ui.graphics.TransformOrigin(focus.x / size.width, focus.y / size.height) else androidx.compose.ui.graphics.TransformOrigin.Center
            }
            .pointerInput(items, boxes) {
                detectTapGestures { p ->
                    val i = boxes.indexOfFirst { (p.x to p.y) in it }
                    val item = items.getOrNull(i) ?: return@detectTapGestures
                    // A tap inside a folder's own boxes goes straight to that item.
                    val deeper = inner.getOrNull(i)?.firstOrNull { (p.x to p.y) in it.second }?.first
                    when {
                        deeper != null && !deeper.isRest -> onOpen(deeper)
                        // A box of one type of file opens the folder they are in.
                        !item.isDirectory && item.children.isNotEmpty() -> onOpen(SizeNode(item.name, item.path, false, item.bytes, item.files))
                        !item.isRest -> onOpen(item)
                    }
                }
            },
    ) {
        items.forEachIndexed { i, item ->
            val b = boxes[i]
            if (b.w < 1f || b.h < 1f) return@forEachIndexed
            // Thin gaps between tiny boxes, so a crowd of them doesn't turn into gaps alone.
            val g = minOf(gap, b.w * 0.2f, b.h * 0.2f)
            val w = (b.w - g) * grow
            val h = (b.h - g) * grow
            val tone = tone(i, item)
            // Small boxes keep small corners, so they stay boxes rather than pills.
            val round = minOf(corner, w / 4f, h / 4f)
            drawRoundRect(tone, Offset(b.x, b.y), Size(w, h), androidx.compose.ui.geometry.CornerRadius(round))
            if (grow < 0.98f) return@forEachIndexed
            // Black or white, whichever reads better on this box.
            val ink = Color(app.strata.skin.Colors.onColor(tone.compositeOver(ground).toArgb()))
            val nameHeight = measurer.measure("A", label).size.height
            for ((kid, kb) in inner[i]) {
                if (kb.w < 2f || kb.h < 2f) continue
                drawRoundRect(
                    Color.White.copy(alpha = if (kid.isDirectory) 0.22f else 0.14f),
                    Offset(kb.x, kb.y), Size(kb.w - gap, kb.h - gap),
                    androidx.compose.ui.geometry.CornerRadius(minOf(corner * 0.6f, kb.w / 4f, kb.h / 4f)),
                )
                if (kb.w > 110f && kb.h > 44f) {
                    val t = measurer.measure(kid.name, small, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (kb.w - gap * 4).toInt().coerceAtLeast(1)))
                    if (kb.h > t.size.height + gap * 2) drawText(t, ink, topLeft = Offset(kb.x + gap * 2, kb.y + gap))
                }
            }
            // The name and size, where they fit.
            if (b.w > 90f && b.h > maxOf(52f, nameHeight + gap * 4)) {
                val maxW = (b.w - gap * 6).toInt().coerceAtLeast(1)
                val name = measurer.measure(item.name, label, maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW))
                drawText(name, ink, topLeft = Offset(b.x + gap * 3, b.y + gap * 2))
                val size = measurer.measure(app.strata.settings.Sizes.short(context, item.bytes), small, maxLines = 1,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW))
                // The size only where it fits whole and clear of the names; a cut-off "1.2" says less than nothing.
                if (!size.hasVisualOverflow) {
                    val right = b.x + b.w - size.size.width - gap * 4
                    val place = when {
                        inner[i].isEmpty() -> Offset(b.x + gap * 3, b.y + gap * 2 + name.size.height).takeIf { b.h > name.size.height + size.size.height + gap * 3 }
                        b.h > labelH + size.size.height * 2 + gap * 5 -> Offset(right, b.y + b.h - size.size.height - gap * 3)
                        // Beside the name where there is no room below.
                        name.size.width + size.size.width + gap * 9 < b.w -> Offset(right, b.y + gap * 2)
                        else -> null
                    }
                    if (place != null) drawText(size, ink, topLeft = place)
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
            .clip(Corner.ROW.shape)
            .then(if (item.onClick != null) Modifier.clickable(onClick = item.onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(item.tone))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${app.strata.settings.Sizes.short(context, item.bytes)} · ${percent(item.share)}",
                style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 2,
            )
        }
    }
}

/** One part of the whole-phone bar's key. */
@Composable
private fun PhonePart(tone: Color, name: String, size: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Ringed, so a pale swatch (free space) still shows on a pale card.
        Box(Modifier.size(10.dp).clip(CircleShape).background(tone).border(1.dp, LocalSkin.current.colors.textSecondary.copy(alpha = 0.35f), CircleShape))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(name, style = MaterialTheme.typography.labelSmall, color = LocalSkin.current.colors.textSecondary, maxLines = 2)
            Text(size, style = MaterialTheme.typography.labelLarge, maxLines = 2)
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
