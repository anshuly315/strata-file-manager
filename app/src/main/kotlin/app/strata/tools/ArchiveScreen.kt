package app.strata.tools

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.strata.motion.BackSwipe
import app.strata.motion.LeaveSwipe
import app.strata.motion.LocalMotion
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.TextButton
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
import app.strata.browser.PasswordDialog
import app.strata.vfs.PasswordNeededException
import app.strata.vfs.Paths
import app.strata.vfs.WrongPasswordException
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
    /** Files copied in the browser, which can be pasted into this archive. (Cut files aren't offered: an archive takes copies.) */
    copied: List<String> = emptyList(),
    /** Lets the browser forget the copied files once they are in, as a paste in a folder does. */
    onPasted: () -> Unit = {},
) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val operation by Operations.running.collectAsStateWithLifecycle()
    val archive = remember(path) { File(path) }
    var listing by remember(path) { mutableStateOf<ArchiveListing?>(null) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var inside by rememberSaveable(path) { mutableStateOf(ArchiveStart.take(path) ?: "/") }
    var selection by remember(path) { mutableStateOf(emptySet<String>()) }

    // The password of a protected archive, once it has been given and found to fit.
    var password by remember(path) { mutableStateOf<String?>(null) }
    // What waits for the password: null for nothing, else the step to take with it.
    var waiting by remember(path) { mutableStateOf<((String) -> Unit)?>(null) }
    var passwordError by remember(path) { mutableStateOf<String?>(null) }
    var checking by remember(path) { mutableStateOf(false) }
    // A 7z can protect its files without saying so in its list of names; this is set once one is met.
    var foundLocked by remember(path) { mutableStateOf(false) }
    fun firstFile() = listing?.children?.values?.flatten()?.firstOrNull { !it.isDirectory }

    fun load(with: String?) {
        scope.launch {
            try {
                listing = withContext(Dispatchers.IO) { Archives.list(archive, password = with) }
                password = with
                waiting = null
                passwordError = null
            } catch (_: PasswordNeededException) {
                // Even the list of names is protected.
                waiting = { typed -> load(typed) }
            } catch (_: WrongPasswordException) {
                passwordError = "That password doesn't open this archive"
                waiting = { typed -> load(typed) }
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't read ${archive.name}"
            }
        }
    }
    LaunchedEffect(path) { load(null) }

    /** Runs [step] with the archive's password: at once if none is needed or it is known, else after asking. */
    fun withPassword(step: (String?) -> Unit) {
        val known = password
        if ((listing?.locked != true && !foundLocked) || known != null) {
            step(known)
            return
        }
        waiting = { typed ->
            // Try the password on one small read before anything is unpacked with it.
            val first = firstFile()
            checking = true
            scope.launch {
                val fits = try {
                    withContext(Dispatchers.IO) { if (first != null) Archives.read(archive, first.path, 1, password = typed) }
                    true
                } catch (_: Exception) {
                    false
                }
                checking = false
                if (fits) {
                    password = typed
                    waiting = null
                    passwordError = null
                    step(typed)
                } else {
                    passwordError = "That password doesn't open this archive"
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        Operations.finished.collect {
            // After files were added the archive is a new file: read its list again.
            if (it.endsWith(" to ${archive.name}")) load(password)
            snackbar.showSnackbar(it)
        }
    }

    // Files copied in the browser can be pasted into the folder shown, in the formats Strata can write.
    val canAdd = remember(path) { Archives.addableFormat(archive.name) != null && archive.canWrite() }
    fun paste() {
        withPassword { secret ->
            val sources = copied
            val into = inside
            Operations.enqueue(context, "Adding to ${archive.name}") { addToArchive(archive, sources, into, password = secret) }
            onPasted()
        }
    }

    val steps = selection.isNotEmpty() || inside != "/"
    BackSwipe(enabled = steps) { if (selection.isNotEmpty()) selection = emptySet() else inside = Paths.parent(inside) ?: "/" }
    LeaveSwipe(enabled = !steps, onBack = onBack)

    // A tap on a file unpacks just that file to the cache and opens it from there.
    var peeking by remember(path) { mutableStateOf(false) }
    fun peek(entry: app.strata.vfs.FileEntry) {
        if (peeking) return
        if (entry.size > PEEK_LIMIT) {
            scope.launch { snackbar.showSnackbar("${entry.name} is large. Hold to pick it, then extract it to open it.") }
            return
        }
        withPassword { secret ->
            peeking = true
            scope.launch {
                val file = try {
                    withContext(Dispatchers.IO) {
                        val dir = File(File(context.cacheDir, PEEK_DIR), System.nanoTime().toString())
                        Archives.extract(archive, dir, only = setOf(entry.path), password = secret)
                        File(dir, entry.path.removePrefix("/")).takeIf { it.isFile }
                    }
                } catch (_: PasswordNeededException) {
                    // Now it is known: ask, and try this file again with the answer.
                    peeking = false
                    foundLocked = true
                    peek(entry)
                    return@launch
                } catch (_: Exception) {
                    null
                }
                peeking = false
                if (file != null) onOpenFile(file.path) else snackbar.showSnackbar("Couldn't open ${entry.name}")
            }
        }
    }

    fun unpack(only: Set<String>?) {
        val parent = archive.parent ?: return
        val total = listing?.totalBytes ?: 0
        scope.launch {
            if (password == null && listing?.locked != true && !foundLocked && Archives.format(archive.name) == Archives.Format.SEVEN_Z) {
                // One small read tells whether this 7z wants a password before the unpacking is queued.
                val first = firstFile()
                foundLocked = withContext(Dispatchers.IO) {
                    try {
                        if (first != null) Archives.read(archive, first.path, 1)
                        false
                    } catch (_: PasswordNeededException) {
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            withPassword { secret ->
                Operations.enqueue(context, "Extracting ${archive.name}") {
                    extractArchive(archive, parent, only, if (only == null) total else 0, password = secret)
                }
                selection = emptySet()
            }
        }
    }

    waiting?.let { step ->
        PasswordDialog(
            title = "Password for ${archive.name}",
            confirm = if (checking) "Checking…" else "Open",
            locking = false,
            note = "This archive is protected. Its password is only kept while this screen is open.",
            error = passwordError,
            onDismiss = {
                waiting = null
                passwordError = null
                // Without its list of names there is nothing to show.
                if (listing == null) onBack()
            },
        ) { typed, _ -> if (!checking) step(typed) }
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
                                            "${found.fileCount} ${if (found.fileCount == 1) "file" else "files"}, ${app.strata.settings.Sizes.short(context, found.totalBytes)} unpacked" +
                                                if (found.locked || foundLocked) ", password-protected" else ""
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
                            if (listing != null && selection.isEmpty() && canAdd && copied.isNotEmpty()) {
                                TextButton(colors = app.strata.skin.barTextButtonColors(), onClick = { paste() }, modifier = Modifier.semantics { contentDescription = "Paste ${copied.size} into the archive" }) { Text("Paste") }
                            }
                            if (listing != null && selection.isEmpty()) {
                                // The page's main action, so it says its name rather than leaving a symbol to be guessed.
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = { unpack(null) },
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    modifier = Modifier.padding(end = 8.dp),
                                ) {
                                    PackIcon(IconRole.EXTRACT, Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Extract all")
                                }
                            }
                        },
                    )
                    if (operation != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = Color.Transparent)
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(selection.isNotEmpty(), enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) {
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

/** The folder an archive should open at, set by a search result found inside it. Taken once. */
object ArchiveStart {
    private var archive: String? = null
    private var folder: String? = null

    fun at(archive: String, folder: String) {
        this.archive = archive
        this.folder = folder
    }

    fun take(path: String): String? = folder.takeIf { archive == path }.also { archive = null; folder = null }
}
