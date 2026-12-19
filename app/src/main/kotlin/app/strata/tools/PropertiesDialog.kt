package app.strata.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import app.strata.motion.MovingDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.strata.elevated.Elevated
import app.strata.elevated.RoutingFileSystem
import app.strata.skin.skinCard
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.FileEntry
import app.strata.vfs.FileFacts
import app.strata.vfs.Paths
import app.strata.vfs.Totals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/** Everything Strata knows about the selected files: where, how big, when, who may do what, and checksums. */
@Composable
fun PropertiesDialog(entries: List<FileEntry>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val one = entries.singleOrNull()
    val needsCount = one == null || one.isDirectory

    // Folder contents are counted while the dialog is open; the numbers grow as the count goes on.
    var totals by remember { mutableStateOf<Totals?>(null) }
    var counting by remember { mutableStateOf(needsCount) }
    LaunchedEffect(entries) {
        if (!needsCount) return@LaunchedEffect
        counting = true
        try {
            FileFacts.measure(Operations.fs, entries) { totals = it }
        } catch (_: Exception) {
        }
        counting = false
    }

    var sums by remember { mutableStateOf<Map<String, String>?>(null) }
    var summing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var problem by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    var editPermissions by remember { mutableStateOf(false) }
    // What the permissions were changed to while this dialog is open.
    var changedPermissions by remember { mutableStateOf<String?>(null) }

    MovingDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(one?.name?.ifEmpty { "/" } ?: "${entries.size} items", maxLines = 2) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (one != null) {
                    Fact("Kind", kindOf(one))
                    Fact("Where", where(Paths.parent(one.path) ?: "/"))
                } else {
                    val parents = entries.mapNotNull { Paths.parent(it.path) }.distinct()
                    if (parents.size == 1) Fact("Where", where(parents[0]))
                }
                if (one != null && !one.isDirectory) {
                    Fact("Size", size(context, one.size))
                } else {
                    val t = totals
                    Fact(
                        "Size",
                        when {
                            t == null -> "Counting…"
                            else -> size(context, t.bytes) + if (counting) " so far…" else ""
                        },
                    )
                    if (t != null) {
                        // A single folder doesn't count itself among its contents.
                        val folders = if (one != null) t.folders - 1 else t.folders
                        Fact("Contains", "${plural(t.files, "file")}, ${plural(folders, "folder")}")
                    }
                }
                if (one != null) {
                    if (one.lastModified > 0) {
                        Fact(
                            "Changed",
                            DateUtils.formatDateTime(
                                context, one.lastModified,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_WEEKDAY,
                            ),
                        )
                    }
                    val shownPermissions = changedPermissions ?: one.permissions
                    // Changing who may do what needs the helper (root or Shizuku), and only it reports permissions at all.
                    val helper = Elevated.fileSystem.takeIf { RoutingFileSystem.needsHelper(one.path) && !RoutingFileSystem.isRemote(one.path) }
                    shownPermissions?.let { text ->
                        if (helper != null && !one.isSymlink) {
                            Fact("Permissions", "$text  (${octal(text)})", mono = true, note = "Tap to change", onClick = { editPermissions = true })
                        } else {
                            Fact("Permissions", "$text  (${octal(text)})", mono = true)
                        }
                    }
                    if (editPermissions && shownPermissions != null && helper != null) {
                        PermissionEditor(
                            start = shownPermissions,
                            onCancel = { editPermissions = false },
                            onApply = { mode ->
                                scope.launch {
                                    try {
                                        helper.chmod(one.path, mode)
                                        changedPermissions = permissionText(mode)
                                        editPermissions = false
                                        problem = null
                                    } catch (e: Exception) {
                                        problem = e.message ?: "Couldn't change the permissions"
                                    }
                                }
                            },
                        )
                    }
                    // The SELinux label, for people who look after the system (Power user).
                    if (app.strata.settings.AppSettings.power && !RoutingFileSystem.isRemote(one.path)) {
                        val label by androidx.compose.runtime.produceState("", one.path) { value = app.strata.shell.Shell.label(app.strata.vfs.Paths.real(one.path)) }
                        if (label.isNotEmpty()) Fact("SELinux label", label, mono = true)
                    }
                    val notes = listOfNotNull("Hidden".takeIf { one.isHidden }, "Link".takeIf { one.isSymlink })
                    if (notes.isNotEmpty()) Fact("Also", notes.joinToString(", "))
                }
                if (one != null && !one.isDirectory) {
                    val done = sums
                    when {
                        done != null -> for ((name, value) in done) {
                            Fact(
                                name, value, mono = true,
                                note = if (copied == name) "Copied" else "Tap to copy",
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText(name, value))
                                    copied = name
                                },
                            )
                        }
                        summing -> {
                            Text("Working out checksums…", style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.progress,
                                trackColor = colors.progressTrack,
                            )
                        }
                        else -> FilledTonalButton(
                            onClick = {
                                summing = true
                                problem = null
                                scope.launch {
                                    try {
                                        sums = withContext(Dispatchers.IO) {
                                            Operations.fs.openInput(one.path).use { input ->
                                                FileFacts.checksums(input, isCancelled = { !isActive }) { read ->
                                                    if (one.size > 0) progress = (read.toFloat() / one.size).coerceIn(0f, 1f)
                                                }
                                            }
                                        }
                                    } catch (e: Exception) {
                                        problem = e.message ?: "Couldn't read ${one.name}"
                                    }
                                    summing = false
                                }
                            },
                        ) { Text("Work out checksums") }
                    }
                }
                problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
            }
        },
    )
}

@Composable
private fun Fact(
    label: String,
    value: String,
    mono: Boolean = false,
    note: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalSkin.current.colors
    Column(if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick) else Modifier.fillMaxWidth()) {
        Text(
            if (note == null) label else "$label  ·  $note",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        val text = @Composable {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (mono) FontFamily.Monospace else null,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // A tap copies the checksums; everything else can be selected by hand.
        if (onClick != null) text() else SelectionContainer { text() }
    }
}

/** "rwxr-x---" as a number: 488 (0750). Letters other than '-' count as set. */
private fun modeOf(text: String): Int {
    var mode = 0
    for (i in 0 until 9) if (text.getOrNull(i).let { it != null && it != '-' }) mode = mode or (1 shl (8 - i))
    return mode
}

private fun permissionText(mode: Int): String = buildString {
    for (i in 0 until 9) append(if (mode and (1 shl (8 - i)) != 0) "rwx"[i % 3] else '-')
}

private fun octal(text: String): String = modeOf(text).toString(8).padStart(3, '0')

/** Nine switches: owner, group and everyone else, each for reading, writing and running. */
@Composable
private fun PermissionEditor(start: String, onCancel: () -> Unit, onApply: (Int) -> Unit) {
    val colors = LocalSkin.current.colors
    var mode by remember { mutableIntStateOf(modeOf(start)) }
    Column(Modifier.fillMaxWidth().skinCard().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("", Modifier.weight(1.4f))
            for (head in listOf("Read", "Write", "Run")) {
                Text(head, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
        }
        listOf("Owner", "Group", "Others").forEachIndexed { who, label ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium)
                for (what in 0 until 3) {
                    val bit = 1 shl (8 - (who * 3 + what))
                    Box(Modifier.weight(1f)) {
                        Checkbox(checked = mode and bit != 0, onCheckedChange = { on -> mode = if (on) mode or bit else mode and bit.inv() })
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${permissionText(mode)}  (${mode.toString(8).padStart(3, '0')})",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
            )
            TextButton(onClick = onCancel) { Text("Cancel") }
            TextButton(onClick = { onApply(mode) }, enabled = mode != modeOf(start)) { Text("Apply") }
        }
    }
}

private fun kindOf(entry: FileEntry): String = when {
    entry.isDirectory -> "Folder"
    entry.extension.isEmpty() -> "File"
    else -> "${entry.extension.uppercase()} file"
}

/** A network folder reads better as "Network > Home NAS > films" than as its inner path. */
private fun where(path: String): String =
    if (RoutingFileSystem.isRemote(path)) Paths.segments(path, app.strata.net.Net.ROOT).joinToString(" > ") { (label, target) ->
        if (target == app.strata.net.Net.ROOT) "Network" else label
    } else path

private fun size(context: Context, bytes: Long): String {
    val short = app.strata.settings.Sizes.long(context, bytes)
    return if (bytes < 1024) short else "$short (${NumberFormat.getIntegerInstance().format(bytes)} bytes)"
}

private fun plural(n: Int, word: String): String = if (n == 1) "1 $word" else "${NumberFormat.getIntegerInstance().format(n)} ${word}s"
