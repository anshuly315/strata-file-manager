package app.strata.net

import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.settings.Feature
import app.strata.settings.Features
import app.strata.skin.LocalSkin
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Encrypted folders (Cryptomator, gocryptfs, EncFS) that are open now. Each shows as a folder under [Net.ROOT], like a
 * connection. One whose password isn't kept lives only here, in memory, and is locked again when Strata ends.
 */
object Unlocked {
    var open by mutableStateOf(emptyList<NetConfig>())
        private set
    /** The encrypted folder a password is asked for. */
    var asking by mutableStateOf<Pair<String, LockedKind>?>(null)
    /** The folder a new encrypted one is to be made in. */
    var making by mutableStateOf<String?>(null)

    fun has(path: String): Boolean = Net.mounts.configFor(path)?.kind == NetKind.LOCKED
    fun isKept(config: NetConfig) = Net.store.connections.any { it.id == config.id }
    fun opened(folder: String): NetConfig? = (open + Net.store.connections).firstOrNull { it.kind == NetKind.LOCKED && it.host == Paths.normalize(folder) }

    /** Tries [password] on [folder] and, when it fits, returns the unlocked folder's path. */
    suspend fun unlock(folder: String, kind: LockedKind, password: String, keep: Boolean): String {
        val taken = (open + Net.store.connections).map { it.name.lowercase() }.toSet()
        val plain = Paths.name(folder).ifEmpty { kind.label }
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) plain else "$plain ($it)" }.first { it.lowercase() !in taken }
        val config = NetConfig(UUID.randomUUID().toString(), name, NetKind.LOCKED, Paths.normalize(folder), password = password, label = kind.label, showOnHome = false)
        withContext(Dispatchers.IO) { LockedFolders.open(config, Operations.fs).test() }
        val saved = if (keep) Net.store.save(config) else config.also { open = open + it }
        return Net.folderOf(saved)
    }

    /** Locks it again: the password and keys are dropped, and copies made to open its files are deleted. */
    fun lock(context: Context, config: NetConfig) {
        open = open.filter { it.id != config.id }
        if (isKept(config)) Net.store.remove(config.id)
        Net.mounts.forget(config.id)
        sweep(context)
    }

    fun sweep(context: Context) {
        val cache = context.applicationContext.cacheDir
        Thread { for (dir in listOf("opened", app.strata.tools.PEEK_DIR)) File(cache, dir).deleteRecursively() }.start()
    }
}

/** Above the list: offers to unlock an encrypted folder, and to lock one that is open. */
@Composable
fun LockedStrip(path: String, entries: List<FileEntry>, loading: Boolean, onOpen: (String) -> Unit) {
    if (!Features.on(Feature.LOCKED)) return
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    // EncFS's mark is a hidden file, so it may not be in the list.
    var hidden by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) { if (!Net.isRemote(path)) hidden = withContext(Dispatchers.IO) { File(path, LockedKind.ENCFS.mark).isFile } }
    val inside = Net.mounts.configFor(path)?.takeIf { it.kind == NetKind.LOCKED }
    val kind = if (inside != null || loading) null else LockedKind.of(entries.map { it.name }) ?: LockedKind.ENCFS.takeIf { hidden }
    if (inside == null && kind == null) return
    val already = if (inside == null) Unlocked.opened(path) else null
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (inside != null) Icons.Outlined.LockOpen else Icons.Outlined.Lock, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Text(
            when {
                inside == null -> "Encrypted with ${kind!!.label}"
                LockedKind.labelled(inside.label)?.canChange == false -> "Unlocked, to look at and copy from"
                Unlocked.isKept(inside) -> "Unlocked. The password is kept on this phone"
                else -> "Unlocked until Strata closes"
            },
            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
        if (inside != null) TextButton(onClick = { onOpen(inside.host); Unlocked.lock(context, inside) }) { Text(if (Unlocked.isKept(inside)) "Forget password" else "Lock") }
        else TextButton(onClick = { if (already != null) onOpen(Net.folderOf(already)) else Unlocked.asking = path to kind!! }) { Text(if (already != null) "Open" else "Unlock") }
    }
}

/** The password and new-folder windows of [Unlocked]. */
@Composable
fun LockedDialogs(onOpen: (String) -> Unit) {
    Unlocked.asking?.let { (folder, kind) -> AskPassword(folder, kind, onOpen) }
    Unlocked.making?.let { parent -> MakeLocked(parent, onOpen) }
}

@Composable
private fun PasswordField(value: String, label: String, show: Boolean, enabled: Boolean, error: String? = null, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, label = { Text(label) }, singleLine = true, readOnly = !enabled, isError = error != null, supportingText = error?.let { { Text(it) } },
    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun Tick(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().turns(on, role = Role.Checkbox, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
    Checkbox(on, null, Modifier.padding(12.dp))
    Text(text)
}

@Composable
private fun AskPassword(folder: String, kind: LockedKind, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    MovingDialog(
        onDismissRequest = { Unlocked.asking = null }, title = { Text("Unlock ${Paths.name(folder)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!kind.canChange) Text("EncFS is no longer safe, and its makers gave it up. Strata opens this folder and copies files out of it, but puts nothing new in.", style = MaterialTheme.typography.bodySmall)
                PasswordField(password, "Password", show, !busy, problem) { password = it; problem = null }
                Tick("Show the password", show) { show = it }
                Tick("Keep the password on this phone", keep) { keep = it }
            }
        },
        confirmButton = {
            TextButton(enabled = password.isNotEmpty() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val path = Unlocked.unlock(folder, kind, password, keep)
                        Unlocked.asking = null
                        onOpen(path)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        problem = if (e is OutOfMemoryError) "The phone hasn't enough free memory for this folder's password settings" else e.message ?: "It couldn't be unlocked"
                    }
                    busy = false
                }
            }) { Text(if (busy) "Unlocking…" else "Unlock") }
        },
        dismissButton = { TextButton(onClick = { Unlocked.asking = null }) { Text("Cancel") } },
    )
}

@Composable
private fun MakeLocked(parent: String, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("Encrypted") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    MovingDialog(
        onDismissRequest = { if (!busy) Unlocked.making = null }, title = { Text("New encrypted folder") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Names and contents are both encrypted. It is an ordinary Cryptomator vault, so Cryptomator on a computer opens it too.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it; problem = null }, label = { Text("Name") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                PasswordField(password, "Password (8 or more)", show, !busy) { password = it; problem = null }
                PasswordField(again, "Password again", show, !busy, problem) { again = it; problem = null }
                Tick("Show the password", show) { show = it }
                Text("Nobody can bring back a forgotten password: the files would be lost.", style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.error)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && password.length >= 8 && !busy, onClick = {
                if (password != again) { problem = "The two passwords are not the same"; return@TextButton }
                busy = true
                scope.launch {
                    try {
                        val folder = withContext(Dispatchers.IO) {
                            Operations.fs.createDirectory(parent, name.trim()).path.also { LockedFolders.create(Operations.fs, it, password) }
                        }
                        val path = Unlocked.unlock(folder, LockedKind.CRYPTOMATOR, password, keep = false)
                        Unlocked.making = null
                        onOpen(path)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        problem = e.message ?: "It couldn't be made"
                    }
                    busy = false
                }
            }) { Text(if (busy) "Making…" else "Make") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { Unlocked.making = null }) { Text("Cancel") } },
    )
}
