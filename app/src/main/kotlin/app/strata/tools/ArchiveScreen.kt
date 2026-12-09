package app.strata.tools

import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.home.HomeFileRow
import app.strata.motion.LoadingRows
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.Joined
import androidx.compose.foundation.lazy.itemsIndexed
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.vfs.ArchiveListing
import app.strata.vfs.Archives
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * An archive opened like a folder: look through it, then unpack all of it or only what is picked.
 * Nothing is unpacked until asked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(
    path: String,
    onBack: () -> Unit,
    onShowFolder: (String) -> Unit,
    /** Opens a file that was unpacked to the cache for a look, by its path there. */
    onOpenFile: (String) -> Unit = {},
) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val operation by Operations.running.collectAsStateWithLifecycle()
    val archive = remember(path) { File(path) }
    var listing by remember(path) { mutableStateOf<ArchiveListing?>(null) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var inside by rememberSaveable(path) { mutableStateOf("/") }
    var selection by remember(path) { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(path) {
        try {
            listing = withContext(Dispatchers.IO) { Archives.list(archive) }
        } catch (e: Exception) {
            problem = e.message ?: "Couldn't read ${archive.name}"
        }
    }
    LaunchedEffect(Unit) { Operations.finished.collect { snackbar.showSnackbar(it) } }

    BackHandler {
        when {
            selection.isNotEmpty() -> selection = emptySet()
            inside != "/" -> inside = Paths.parent(inside) ?: "/"
            else -> onBack()
        }
    }

    // A tap on a file unpacks just that file to the cache and opens it from there.
    var peeking by remember(path) { mutableStateOf(false) }
    fun peek(entry: app.strata.vfs.FileEntry) {
        if (peeking) return
        if (entry.size > PEEK_LIMIT) {
            scope.launch { snackbar.showSnackbar("${entry.name} is large. Hold to pick it, then extract it to open it.") }
            return
        }
        peeking = true
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) {
                    val dir = File(File(context.cacheDir, PEEK_DIR), System.nanoTime().toString())
                    Archives.extract(archive, dir, only = setOf(entry.path))
                    File(dir, entry.path.removePrefix("/")).takeIf { it.isFile }
                }
            } catch (_: Exception) {
                null
            }
            peeking = false
            if (file != null) onOpenFile(file.path) else snackbar.showSnackbar("Couldn't open ${entry.name}")
        }
    }

    fun unpack(only: Set<String>?) {
        val parent = archive.parent ?: return
        val total = listing?.totalBytes ?: 0
        Operations.enqueue(context, "Extracting ${archive.name}") { extractArchive(archive, parent, only, if (only == null) total else 0) }
        selection = emptySet()
    }

    val shown = remember(listing, inside) {
        listing?.list(inside).orEmpty().sortedWith(compareByDescending<app.strata.vfs.FileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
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
                        title = {
                            Column {
                                Text(
                                    barTitle(if (selection.isEmpty()) archive.name else "${selection.size} selected"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val found = listing
                                if (found != null && selection.isEmpty()) {
                                    Text(
                                        if (inside == "/") {
                                            "${found.fileCount} files, ${Formatter.formatShortFileSize(context, found.totalBytes)} unpacked"
                                        } else {
                                            inside
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.barMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (listing != null && selection.isEmpty()) {
                                IconButton(onClick = { unpack(null) }) { PackIcon(IconRole.EXTRACT, Icons.Filled.Unarchive, contentDescription = "Extract everything") }
                            }
                        },
                    )
                    if (operation != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = Color.Transparent)
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(selection.isNotEmpty(), enter = expandVertically(), exit = shrinkVertically()) {
                    Row(
                        Modifier.fillMaxWidth().skinCard(0.dp).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Goes into a new folder next to the archive", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = { unpack(selection) }) { Text("Extract ${selection.size}") }
                    }
                }
            },
        ) { padding ->
            val found = listing
            when {
                problem != null -> Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(problem.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = { onShowFolder(archive.parent ?: "/") }) { Text("Show in folder") }
                }
                found == null -> LoadingRows(Modifier.fillMaxSize().padding(padding))
                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(Joined.Gap),
                ) {
                    if (shown.isEmpty()) {
                        item(key = "empty") { Text("This folder is empty.", color = colors.textSecondary, modifier = Modifier.padding(top = 24.dp)) }
                    }
                    itemsIndexed(shown, key = { _, entry -> entry.path }) { index, entry ->
                        HomeFileRow(
                            entry = entry,
                            selected = entry.path in selection,
                            join = Joined.shape(index, shown.size, LocalSkin.current.skin.shape.card),
                            onLongClick = { selection = if (entry.path in selection) selection - entry.path else selection + entry.path },
                            onClick = {
                                when {
                                    selection.isNotEmpty() -> selection = if (entry.path in selection) selection - entry.path else selection + entry.path
                                    entry.isDirectory -> inside = entry.path
                                    else -> peek(entry)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Where files tapped inside an archive are unpacked for a look. Emptied when the app starts. */
const val PEEK_DIR = "peek"

/** The largest file unpacked to the cache just to look at it. */
private const val PEEK_LIMIT = 256L * 1024 * 1024
