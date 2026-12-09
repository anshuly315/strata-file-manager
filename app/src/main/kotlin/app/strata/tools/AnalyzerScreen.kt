package app.strata.tools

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
    // The biggest few items get a colour each, repeated on the bar at the top and on their rows.
    val tones = listOf(colors.accent, colors.accent2, colors.accent3, colors.folder, colors.error)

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
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                Text(
                    if (state.at.isEmpty()) "Starting…" else state.at.removePrefix(storage).ifEmpty { "/" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }
        } else {
            AnimatedContent(targetState = node, transitionSpec = { fadeSwitch(motion) }, label = "folder", modifier = Modifier.padding(padding)) { shown ->
                val children = shown.children
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(Joined.Gap),
                ) {
                    item(key = "\u0000bar") {
                        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).skinCard().padding(16.dp)) {
                            AnimatedText(Formatter.formatShortFileSize(context, shown.bytes), style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "${count(shown.files)} in ${if (shown.path == storage) "internal storage" else shown.path.removePrefix("$storage/")}",
                                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50)).background(colors.progressTrack)) {
                                children.take(tones.size).forEachIndexed { index, child ->
                                    val share = if (shown.bytes > 0) child.bytes.toFloat() / shown.bytes else 0f
                                    if (share > 0.004f) Box(Modifier.weight(share).fillMaxHeight().background(tones[index]))
                                }
                                val rest = children.drop(tones.size).sumOf { it.bytes }
                                val share = if (shown.bytes > 0) rest.toFloat() / shown.bytes else 0f
                                if (share > 0.004f) Box(Modifier.weight(share).fillMaxHeight().background(colors.textSecondary.copy(alpha = 0.45f)))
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
                                    Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(colors.progressTrack),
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
