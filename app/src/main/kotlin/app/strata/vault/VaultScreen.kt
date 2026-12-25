package app.strata.vault

import android.os.Environment
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.feel.LocalHaptics
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.tools.PEEK_DIR
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import app.strata.vfs.Vault
import app.strata.vfs.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where the vault lives: a hidden folder at the top of the phone's storage, so it outlasts reinstalling Strata. */
val vaultFolder: File get() = File(Environment.getExternalStorageDirectory(), ".StrataVault")

/**
 * The vault: files locked with a password (and, if wanted, opened with a fingerprint). [toAdd] holds files picked in
 * the browser to move in; they go in once the vault is open. [onOpenFile] shows an unlocked copy.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VaultScreen(toAdd: List<String>, onAdded: () -> Unit, onBack: () -> Unit, onOpenFile: (FileEntry) -> Unit, onShowFolder: (String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val vault = remember { Vault(vaultFolder) }
    var exists by remember { mutableStateOf(vault.exists) }
    var password by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf(listOf<VaultItem>()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var fingerprintOn by remember { mutableStateOf(VaultKeys.isOn(context)) }

    /** A picked backup, waiting for the password it was made with. */
    var backup by remember { mutableStateOf<android.net.Uri?>(null) }
    val saveBackup = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val key = password
        if (uri == null || key == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Backing up the vault…"
            val total = items.sumOf { it.size }.coerceAtLeast(1)
            message = withContext(Dispatchers.IO) {
                try {
                    val n = (context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Couldn't write there")).use { out -> vault.backUp(key, out) { progress = (it.toFloat() / total).coerceIn(0f, 1f) } }
                    // Read back whole: a backup that can't be read is worse than none.
                    context.contentResolver.openInputStream(uri)?.use { input -> java.util.zip.ZipInputStream(input.buffered()).let { zip -> while (zip.nextEntry != null) zip.skip(Long.MAX_VALUE) } }
                    "${if (n == 1) "1 file is" else "$n files are"} in the backup. It opens only with today's vault password, even if you change the password later."
                } catch (e: Exception) {
                    runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    "Couldn't make the backup: ${e.message}"
                }
            }
            progress = null
            busy = null
        }
    }
    val pickBackup = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> backup = uri }

    // Leaving the screen locks the vault again.
    DisposableEffect(Unit) { onDispose { password = null } }

    suspend fun reload(pw: String) {
        val now = withContext(Dispatchers.IO) { runCatching { vault.items(pw) } }
        now.exceptionOrNull()?.let { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Its password was changed since, from another window of this screen: ask again rather than fall over.
            password = null
            message = if (e is app.strata.vfs.WrongPasswordException) "The vault's password has changed. Open it with the new one." else "The vault couldn't be read: ${e.message}"
        }
        items = now.getOrDefault(emptyList()).sortedByDescending { it.added }
    }

    // Files sent from the browser go in once the vault is open; each original is deleted only after its locked copy checks out.
    suspend fun addPending(pw: String) {
        if (toAdd.isEmpty()) return
        busy = "Moving into the vault…"
        var moved = 0
        var skipped = 0
        val problems = mutableListOf<String>()
        withContext(Dispatchers.IO) {
            val entries = toAdd.mapNotNull { runCatching { Operations.fs.stat(it) }.getOrNull() }
            val total = entries.filter { !it.isDirectory }.sumOf { it.size }.coerceAtLeast(1)
            var doneBefore = 0L
            for (entry in entries) {
                if (entry.isDirectory) {
                    skipped++
                    continue
                }
                try {
                    Operations.fs.openInput(entry.path).use { input ->
                        vault.add(pw, entry.name, Paths.parent(entry.path) ?: "", entry.size, entry.lastModified, input) { bytes ->
                            progress = ((doneBefore + bytes).toFloat() / total).coerceIn(0f, 1f)
                        }
                    }
                    Operations.fs.delete(entry.path)
                    moved++
                } catch (e: Exception) {
                    problems += "${entry.name}: ${e.message ?: "failed"}"
                }
                doneBefore += entry.size
            }
        }
        progress = null
        busy = null
        onAdded()
        reload(pw)
        message = buildString {
            append(if (moved == 1) "1 file moved into the vault." else "$moved files moved into the vault.")
            if (skipped > 0) append(" Folders were left out; move the files inside them instead.")
            if (problems.isNotEmpty()) append("\n\nNot moved (the originals are untouched):\n" + problems.joinToString("\n"))
        }
    }

    fun opened(pw: String) {
        password = pw
        haptics.confirm()
        scope.launch {
            reload(pw)
            addPending(pw)
        }
    }

    fun fingerprint() {
        VaultKeys.unlock(context) { pw, problem ->
            if (pw != null && vault.opens(pw)) opened(pw)
            else if (problem != null) message = problem
            fingerprintOn = VaultKeys.isOn(context)
        }
    }

    // Opens with the fingerprint straight away when that is set up.
    LaunchedEffect(Unit) { if (exists && fingerprintOn) fingerprint() }

    val pw = password
    val chosen = items.filter { it.id in selected }
    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle(if (chosen.isNotEmpty()) "${chosen.size} selected" else "Vault")) },
                    actions = {
                        if (pw != null && chosen.isNotEmpty()) {
                            IconButton(onClick = {
                                scope.launch {
                                    busy = "Taking out…"
                                    val (out, folder) = withContext(Dispatchers.IO) { takeOut(vault, pw, chosen) }
                                    busy = null
                                    selected = emptySet()
                                    reload(pw)
                                    message = "${out.size} file${if (out.size == 1) "" else "s"} put back" + (folder?.let { " (some into $it, as their old folder is gone)" } ?: "") + "."
                                }
                            }) { Icon(Icons.Filled.Unarchive, contentDescription = "Take out of the vault") }
                            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.DeleteForever, contentDescription = "Delete forever") }
                        } else if (pw != null) {
                            IconButton(onClick = { password = null; items = emptyList() }) { Icon(Icons.Filled.Lock, contentDescription = "Lock") }
                            IconButton(onClick = { menu = true }) {
                                PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More")
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (VaultKeys.canUse(context)) {
                                        DropdownMenuItem(
                                            text = { Text(if (fingerprintOn) "Fingerprint off" else "Fingerprint on") },
                                            onClick = {
                                                menu = false
                                                if (fingerprintOn) {
                                                    VaultKeys.turnOff(context)
                                                    fingerprintOn = false
                                                } else {
                                                    VaultKeys.turnOn(context, pw) { problem ->
                                                        fingerprintOn = VaultKeys.isOn(context)
                                                        problem?.let { message = it }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    DropdownMenuItem(text = { Text("Password") }, onClick = { menu = false; changing = true })
                                    DropdownMenuItem(text = { Text("Back up") }, enabled = items.isNotEmpty(), onClick = {
                                        menu = false
                                        saveBackup.launch("Strata vault ${java.time.LocalDate.now()}.stratavault")
                                    })
                                    DropdownMenuItem(text = { Text("Bring back a backup") }, onClick = { menu = false; pickBackup.launch(arrayOf("*/*")) })
                                    DropdownMenuItem(text = { Text("Vault folder") }, onClick = { menu = false; onShowFolder(vaultFolder.absolutePath) })
                                }
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
                when {
                    !exists -> CreateVault(onBackup = { pickBackup.launch(arrayOf("*/*")) }) { newPassword ->
                        scope.launch {
                            val problem = withContext(Dispatchers.IO) { runCatching { vault.create(newPassword) }.exceptionOrNull() }
                            if (problem != null) {
                                message = "Couldn't make the vault: ${problem.message}"
                            } else {
                                exists = true
                                opened(newPassword)
                            }
                        }
                    }
                    pw == null -> Unlock(
                        fingerprint = if (fingerprintOn) ({ fingerprint() }) else null,
                        pending = toAdd.size,
                    ) { typed ->
                        scope.launch {
                            if (withContext(Dispatchers.IO) { vault.opens(typed) }) opened(typed)
                            else { haptics.reject(); message = "That password doesn't open the vault." }
                        }
                    }
                    items.isEmpty() && busy == null -> Text(
                        "The vault is empty.\n\nTo lock files away, select them in a folder and pick More › Move to vault. " +
                            "They are locked with your password, their names too, and the originals are deleted.",
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        color = colors.textSecondary,
                    )
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(items, key = { it.id }) { item ->
                            val isSelected = item.id in selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = {
                                            if (selected.isNotEmpty()) {
                                                haptics.tick()
                                                selected = if (isSelected) selected - item.id else selected + item.id
                                            } else {
                                                scope.launch {
                                                    busy = "Unlocking ${item.name}…"
                                                    val copy = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            val dir = File(File(context.cacheDir, PEEK_DIR), "vault-" + System.nanoTime()).apply { mkdirs() }
                                                            File(dir, item.name).also { f -> f.outputStream().buffered().use { vault.open(pw, item, it) } }
                                                        }
                                                    }
                                                    busy = null
                                                    copy.onSuccess { f -> onOpenFile(FileEntry(f.path, f.name, isDirectory = false, size = f.length(), lastModified = item.modified)) }
                                                        .onFailure { message = "Couldn't open ${item.name}: ${it.message}" }
                                                }
                                            }
                                        },
                                        onLongClick = { haptics.tick(); selected = if (isSelected) selected - item.id else selected + item.id },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (isSelected) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (isSelected) colors.accent else colors.kindOther,
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${app.strata.settings.Sizes.short(context, item.size)} · locked ${DateUtils.getRelativeTimeSpanString(item.added)} · from ${Paths.name(item.from).ifEmpty { "/" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                busy?.let { text ->
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text)
                        val p = progress
                        app.strata.motion.ProgressLine(
                            fraction = p,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    message?.let { text ->
        MovingDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }

    backup?.let { uri ->
        BackupPassword(newVault = !exists, onCancel = { backup = null }) { theirs ->
            backup = null
            scope.launch {
                busy = "Bringing back the backup…"
                val made = !exists
                var added = 0
                message = withContext(Dispatchers.IO) {
                    try {
                        if (made) vault.create(theirs)
                        val key = if (made) theirs else password ?: throw IllegalStateException("The vault is locked")
                        val (n, known) = (context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Couldn't read the backup")).use { input ->
                            vault.bringBack(input, theirs, key) { i, all -> progress = i.toFloat() / all.coerceAtLeast(1) }
                        }
                        added = n
                        "${if (n == 1) "1 file" else "$n files"} brought back." + if (known > 0) " $known were in the vault already." else ""
                    } catch (_: app.strata.vfs.WrongPasswordException) {
                        "That isn't the password this backup was made with."
                    } catch (e: Exception) {
                        "Couldn't bring it back: ${e.message}"
                    }
                }
                progress = null
                busy = null
                if (made) {
                    // A vault made just for a backup that then didn't open would only be in the way.
                    if (added == 0) withContext(Dispatchers.IO) { if (vault.opens(theirs) && vault.items(theirs).isEmpty()) vault.dir.deleteRecursively() }
                    else { exists = true; opened(theirs) }
                } else password?.let { reload(it) }
            }
        }
    }

    if (confirmDelete && pw != null) {
        MovingDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${chosen.size} forever?") },
            text = { Text("They don't go to the recycle bin. Nobody, not even Strata, can bring them back.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) { vault.remove(pw, chosen) }
                        selected = emptySet()
                        reload(pw)
                    }
                }) { Text("Delete forever") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    if (changing && pw != null) {
        PasswordPair(
            title = "Change the vault's password",
            note = "Every file is locked again with the new password, which can take a while.",
            onCancel = { changing = false },
        ) { next ->
            changing = false
            scope.launch {
                busy = "Locking again with the new password…"
                val hadFingerprint = VaultKeys.isOn(context)
                val app = context.applicationContext
                val (changed, problem) = withContext(Dispatchers.IO) {
                    val failure = runCatching { vault.changePassword(pw, next) }.exceptionOrNull()
                    val done = failure == null || vault.opens(next)
                    // The fingerprint held the old password. Done here, where leaving the screen can't skip it.
                    if (done && hadFingerprint) VaultKeys.turnOff(app)
                    done to failure
                }
                busy = null
                if (changed) {
                    password = next
                    if (hadFingerprint) fingerprintOn = false
                    message = "Password changed." + if (hadFingerprint) " Turn fingerprint opening on again from the menu." else ""
                } else {
                    message = "Couldn't change it: ${problem?.message}"
                }
            }
        }
    }
}

/** Puts [items] back in the folders they came from, or in Download when that is gone. Never overwrites. */
private fun takeOut(vault: Vault, password: String, items: List<VaultItem>): Pair<List<File>, String?> {
    val fallback = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Strata")
    var usedFallback = false
    val out = mutableListOf<File>()
    for (item in items) {
        val home = File(item.from).takeIf { it.isDirectory && it.canWrite() } ?: fallback.also { it.mkdirs(); usedFallback = true }
        val target = freeName(home, item.name)
        val part = File(home, ".${target.name}.part")
        try {
            part.outputStream().buffered().use { vault.open(password, item, it) }
            if (!part.renameTo(target)) throw java.io.IOException("Couldn't name it ${target.name}")
            part.setLastModified(item.modified)
            target.setLastModified(item.modified)
            vault.remove(password, listOf(item))
            out += target
        } catch (_: Exception) {
            part.delete()
        }
    }
    return out to (if (usedFallback) "Download/Strata" else null)
}

private fun freeName(folder: File, name: String): File {
    val first = File(folder, name)
    if (!first.exists()) return first
    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    var n = 2
    while (true) {
        val f = File(folder, "${name.substring(0, dot)} ($n)${name.substring(dot)}")
        if (!f.exists()) return f
        n++
    }
}

@Composable
private fun CreateVault(onBackup: () -> Unit, onCreate: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.accent, modifier = Modifier.size(48.dp))
        Text("Lock files away", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Files you move into the vault are locked with a password (AES-256): their contents and their names. " +
                "Other apps, the gallery and anyone with your phone see only scrambled data.",
            color = colors.textSecondary,
        )
        Text(
            "If you forget this password, nobody can open the vault, not even Strata. A fingerprint can open it once set up, but the password stays the key.",
            color = colors.error,
        )
        var first by remember { mutableStateOf("") }
        var second by remember { mutableStateOf("") }
        Secret("Password", first) { first = it }
        Secret("Same password again", second) { second = it }
        Button(onClick = { onCreate(first) }, enabled = first.length >= 4 && first == second) { Text("Make the vault") }
        TextButton(onClick = onBackup) { Text("Bring back a backup instead") }
        if (first.isNotEmpty() && first.length < 4) Text("Use at least 4 characters.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}

@Composable
private fun Unlock(fingerprint: (() -> Unit)?, pending: Int, onPassword: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    var typed by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.LockOpen, contentDescription = null, tint = colors.accent, modifier = Modifier.size(48.dp))
        Text("The vault is locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (pending > 0) Text("Open it to move ${if (pending == 1) "the file" else "the $pending items"} in.", color = colors.textSecondary)
        if (fingerprint != null) {
            FilledTonalButton(onClick = fingerprint) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open with fingerprint")
            }
        }
        Secret("Password", typed) { typed = it }
        Button(onClick = { onPassword(typed) }, enabled = typed.isNotEmpty()) { Text("Open") }
    }
}

@Composable
private fun BackupPassword(newVault: Boolean, onCancel: () -> Unit, onDone: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    MovingDialog(
        onDismissRequest = onCancel,
        title = { Text("Bring back a backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (newVault) "Type the password the vault had when the backup was made. It becomes this vault's password too." else "Type the password the vault had when the backup was made. The files join the ones here, locked with this vault's password.")
                Secret("Password of the backup", typed) { typed = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(typed) }, enabled = typed.isNotEmpty()) { Text("Bring back") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun PasswordPair(title: String, note: String, onCancel: () -> Unit, onDone: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    MovingDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(note)
                Secret("New password", first) { first = it }
                Secret("Same again", second) { second = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(first) }, enabled = first.length >= 4 && first == second) { Text("Change") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun Secret(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
