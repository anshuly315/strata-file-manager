package app.strata.browser

import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.Role
import app.strata.feel.picks
import app.strata.feel.turns
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import app.strata.motion.MovingDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.strata.motion.shake
import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileEntry
import app.strata.vfs.FileParts

/** What is wrong with a file or folder name, or null if it can be used. */
fun nameProblem(name: String): String? {
    val trimmed = name.trim()
    return when {
        '/' in trimmed -> "A name can't contain /"
        trimmed == "." || trimmed == ".." -> "That name is reserved"
        trimmed.length > 255 -> "That name is too long"
        else -> null
    }
}

@Composable
fun NameInputDialog(
    title: String,
    initial: String,
    confirm: String,
    label: String = "Name",
    /** Let the suggested text be confirmed as it is. */
    allowInitial: Boolean = false,
    /** Returns what is wrong with the text, or null if it is fine. A problem shakes the field. */
    validate: (String) -> String? = { null },
    /** The file being renamed, for suggested names under the field. */
    renaming: String? = null,
    /** Offer quick picks under the field for a new file: common types and folder dot-files, as MiXplorer does. */
    newFileKinds: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    // The name is picked up to its extension, so typing replaces "report" and keeps ".pdf".
    var field by remember {
        val dot = initial.lastIndexOf('.')
        val end = if (label == "Name" && dot > 0) dot else initial.length
        mutableStateOf(TextFieldValue(initial, TextRange(0, end)))
    }
    val text = field.text
    var problem by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    // The keyboard comes up with the dialog, ready to type.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit: () -> Unit = {
        val found = validate(text)
        if (found == null) {
            onConfirm(text)
        } else {
            problem = found
            shakes++
        }
    }
    val ready = text.isNotBlank() && (allowInitial || text != initial)
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
            OutlinedTextField(
                value = field,
                // A long name wraps onto more lines and grows the box, as in Samsung's My Files, so all of it
                // can be read and edited. A name has no line breaks, so Enter is taken as Done.
                onValueChange = { typed ->
                    if (typed.text.contains('\n')) {
                        if (ready) submit()
                    } else {
                        field = typed
                        problem = null
                    }
                },
                singleLine = false,
                maxLines = 6,
                label = { Text(label) },
                isError = problem != null,
                supportingText = problem?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ready) submit() }),
                modifier = Modifier.shake(shakes).focusRequester(focus),
            )
            // Names offered for a long or untidy name, as in Samsung's My Files. A tap puts one in the field
            // with the part before the extension picked, so it can still be changed.
            if (newFileKinds) {
                NewFileKinds(text) { name, base ->
                    field = TextFieldValue(name, TextRange(0, base))
                    problem = null
                }
            }
            if (renaming != null) {
                app.strata.ai.NameSuggestions(renaming) { picked ->
                    val dot = picked.lastIndexOf('.')
                    field = TextFieldValue(picked, TextRange(0, if (dot > 0) dot else picked.length))
                    problem = null
                }
            }
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = ready) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DeleteDialog(count: Int, useTrash: Boolean, onDismiss: () -> Unit, onConfirm: (permanently: Boolean) -> Unit) {
    val items = if (count == 1) "1 item" else "$count items"
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (useTrash) "Move $items to the recycle bin?" else "Delete $items?") },
        text = {
            Column {
                Text(
                    if (useTrash) {
                        app.strata.settings.AppSettings.binWords("They stay in the recycle bin") + "."
                    } else {
                        "This removes them permanently."
                    },
                )
                // The rare, final choice on a line of its own, so the usual two always fit beside each other.
                if (useTrash) {
                    // No start padding, so the words line up with the text above; the button keeps its 48dp height.
                    TextButton(onClick = { onConfirm(true) }, modifier = Modifier.padding(top = 6.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 0.dp, end = 12.dp)) {
                        Text("Delete for good instead", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            if (useTrash) TextButton(onClick = { onConfirm(false) }) { Text("Move to bin") }
            else TextButton(onClick = { onConfirm(true) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
fun ConflictDialog(existing: FileEntry, onAnswer: (ConflictChoice, Boolean) -> Unit, job: String = "") {
    var forAll by remember { mutableStateOf(false) }
    MovingDialog(
        onDismissRequest = { onAnswer(ConflictChoice.SKIP, false) },
        title = { Text("${existing.name} already exists") },
        text = {
            Column {
                // With several jobs running, say which one is asking.
                if (job.isNotEmpty()) Text("While ${job.replaceFirstChar { it.lowercase() }}", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                Text("Choose what to do with the ${if (existing.isDirectory) "folder" else "file"} that is already here.")
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().turns(forAll, role = Role.Checkbox) { forAll = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = forAll, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text("Do this for all conflicts")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { onAnswer(ConflictChoice.SKIP, forAll) }) { Text("Skip") }
                    TextButton(onClick = { onAnswer(ConflictChoice.KEEP_BOTH, forAll) }) { Text("Keep both") }
                    TextButton(onClick = { onAnswer(ConflictChoice.REPLACE, forAll) }) {
                        Text(if (existing.isDirectory) "Merge" else "Replace")
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/**
 * Asks for a password. With [locking] it asks twice, since a typo would lock the file for good,
 * and offers to delete the unlocked originals afterwards.
 */
@Composable
fun PasswordDialog(
    title: String,
    confirm: String,
    locking: Boolean,
    note: String,
    onDismiss: () -> Unit,
    /** Said under the field, for a password that was tried and didn't fit. */
    error: String? = null,
    onConfirm: (password: String, removeOriginals: Boolean) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    val hidden = if (show) VisualTransformation.None else PasswordVisualTransformation()
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.shake(shakes)) {
                Text(note, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; problem = null },
                    singleLine = true,
                    label = { Text("Password") },
                    visualTransformation = hidden,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = problem != null || error != null,
                    supportingText = (problem ?: error)?.let { message -> { Text(message) } },
                )
                if (locking) {
                    OutlinedTextField(
                        value = again,
                        onValueChange = { again = it; problem = null },
                        singleLine = true,
                        label = { Text("Password again") },
                        visualTransformation = hidden,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
                Row(Modifier.fillMaxWidth().turns(show, role = Role.Checkbox) { show = it }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = show, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text("Show the password")
                }
                if (locking) {
                    Row(Modifier.fillMaxWidth().turns(remove, role = Role.Checkbox) { remove = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = remove, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("Delete the unlocked originals afterwards (not to the recycle bin)")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty(),
                onClick = {
                    if (locking && password != again) {
                        problem = "The two passwords are not the same"
                        shakes++
                    } else {
                        onConfirm(password, remove)
                    }
                },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks how big the parts of a split file should be. Hands back the size in bytes. */
@Composable
fun SplitDialog(name: String, size: Long, onDismiss: () -> Unit, onConfirm: (partBytes: Long) -> Unit) {
    var megabytes by remember { mutableStateOf("100") }
    val mb = megabytes.toLongOrNull() ?: 0L
    val parts = if (mb > 0) FileParts.partCount(size, mb shl 20) else 0
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Split into parts") },
        text = {
            Column {
                Text("$name is cut into numbered parts (.001, .002, …) beside it. The file itself stays. \"Join parts\" on the first part puts them together again.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = megabytes,
                    onValueChange = { text -> megabytes = text.filter { it.isDigit() }.take(6) },
                    singleLine = true,
                    label = { Text("Size of each part, in MB") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        Text(
                            when {
                                mb <= 0 -> "Give a size"
                                parts > 999 -> "That would make $parts parts; 999 is the most"
                                parts == 1 -> "The file is smaller than that: 1 part"
                                else -> "$parts parts"
                            },
                        )
                    },
                    isError = mb <= 0 || parts > 999,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Sizes people split for: e-mail, chat apps, a CD, and drives that can't hold files of 4 GB.
                    for ((label, value) in listOf("25 MB" to "25", "100 MB" to "100", "700 MB" to "700", "4 GB" to "4095")) {
                        TextButton(onClick = { megabytes = value }) { Text(label) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = mb > 0 && parts in 2..999, onClick = { onConfirm(mb shl 20) }) { Text("Split") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The last question before files are overwritten and deleted for good. */
@Composable
fun ShredDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Shred this file?" else "Shred $count files?") },
        text = {
            Text(
                "Each file is overwritten with random data and then deleted. Nothing goes to the recycle bin and it can't be undone. " +
                    "On a phone's storage this makes the files much harder to recover, though no app can promise that every old copy is gone.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Shred", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The kinds of file another app can be asked to treat a file as. */
enum class OpenAs(val label: String, val mime: String) {
    TEXT("Text", "text/plain"),
    PICTURE("Picture", "image/*"),
    AUDIO("Audio", "audio/*"),
    VIDEO("Video", "video/*"),
    ANY("Any kind: show every app", "*/*"),
}

/**
 * For a file whose ending is missing or wrong: open it in one of Strata's own screens ([builtIn],
 * label and action), or offer it to other apps as a kind of file.
 */
@Composable
fun OpenAsDialog(name: String, builtIn: List<Pair<String, () -> Unit>>, onOther: (OpenAs) -> Unit, onDismiss: () -> Unit) {
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open $name as") },
        text = {
            Column {
                if (builtIn.isNotEmpty()) {
                    Text("In Strata", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    for ((label, action) in builtIn) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 12.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text("In another app, as", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                for (kind in OpenAs.entries) {
                    Text(kind.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable { onOther(kind) }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** How big each part of a split archive is: none, or sizes that suit e-mail, discs and FAT32 cards. */
val PART_SIZES: List<Pair<String, Long>> = listOf(
    "One file" to 0L, "25 MB" to (25L shl 20), "100 MB" to (100L shl 20), "700 MB" to (700L shl 20),
    "1 GB" to (1L shl 30), "4 GB" to ((4L shl 30) - (1L shl 20)),
)

/**
 * Asks for the name of a new archive, its format, a password for a zip and whether to split it into parts.
 * With [convertFrom] (an archive's name) it converts that archive instead, and can take the password the
 * archive is protected with.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CompressDialog(
    suggested: String,
    onDismiss: () -> Unit,
    convertFrom: String? = null,
    /** How many items are being packed. Above one, "One archive each" is offered. */
    several: Int = 1,
    /** Packs each item into an archive of its own, named after it. */
    onEach: ((format: app.strata.vfs.Archives.PackFormat, password: String?, partBytes: Long) -> Unit)? = null,
    onConfirm: (name: String, format: app.strata.vfs.Archives.PackFormat, password: String?, partBytes: Long, sourcePassword: String?) -> Unit,
) {
    var each by remember { mutableStateOf(false) }
    val start = remember(convertFrom) {
        // Converting suggests a format other than the one the archive already has.
        val from = convertFrom?.lowercase()
        if (from != null && from.endsWith(".zip")) app.strata.vfs.Archives.PackFormat.SEVEN_Z else app.strata.vfs.Archives.PackFormat.ZIP
    }
    var format by remember { mutableStateOf(start) }
    var name by remember { mutableStateOf(suggested) }
    var password by remember { mutableStateOf("") }
    var sourcePassword by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var partBytes by remember { mutableStateOf(0L) }
    var problem by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (convertFrom == null) "Compress" else "Convert $convertFrom") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                // zip opens everywhere; 7z and tar.xz are smaller; tar.zst is quick on every core; tar.gz suits Linux and servers.
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (kind in app.strata.vfs.Archives.PackFormat.entries) {
                        ChoiceChip(
                            selected = format == kind,
                            onClick = { format = kind },
                            label = { Text(kind.ending) },
                        )
                    }
                }
                if (several > 1 && onEach != null) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChoiceChip(selected = !each, onClick = { each = false }, label = { Text("One archive") })
                        ChoiceChip(selected = each, onClick = { each = true }, label = { Text("One for each ($several)") })
                    }
                }
                if (each) Text(
                    "Each archive is named after its item and saved beside it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ) else OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; problem = null },
                    singleLine = true,
                    label = { Text("Name") },
                    suffix = { Text(".${format.ending}") },
                    isError = problem != null,
                    supportingText = problem?.let { message -> { Text(message) } },
                    modifier = Modifier.shake(shakes),
                )
                if (format.takesPassword) OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text(if (convertFrom == null) "Password (leave empty for none)" else "Password for the new zip (optional)") },
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = if (password.isEmpty()) null else ({ Text("Protected with AES-256. File names stay readable.") }),
                )
                if (convertFrom != null) OutlinedTextField(
                    value = sourcePassword,
                    onValueChange = { sourcePassword = it },
                    singleLine = true,
                    label = { Text("Its password, if it has one") },
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                if ((format.takesPassword && password.isNotEmpty()) || sourcePassword.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().turns(show, role = Role.Checkbox) { show = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = show, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("Show the passwords")
                    }
                }
                Text("Split into parts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, bytes) in PART_SIZES) {
                        ChoiceChip(selected = partBytes == bytes, onClick = { partBytes = bytes }, label = { Text(label) })
                    }
                }
                if (partBytes > 0) Text(
                    "Saved as numbered parts (.001, .002, …). Strata and 7-Zip open the .001 part as the whole archive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = each || name.isNotBlank(),
                onClick = {
                    if (each && onEach != null) {
                        onEach(format, password.takeIf { it.isNotEmpty() && format.takesPassword }, partBytes)
                        return@TextButton
                    }
                    val found = nameProblem(name)
                    if (found == null) {
                        onConfirm(name, format, password.takeIf { it.isNotEmpty() && format.takesPassword }, partBytes, sourcePassword.ifEmpty { null })
                    } else {
                        problem = found
                        shakes++
                    }
                },
            ) { Text(if (convertFrom == null) "Compress" else "Convert") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks how big the smaller copies of the selected pictures should be. Hands back the longest side in pixels. */
@Composable
fun ResizeDialog(count: Int, onDismiss: () -> Unit, onConfirm: (maxSide: Int) -> Unit) {
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Make a smaller copy" else "Make $count smaller copies") },
        text = {
            Column {
                Text("The originals stay as they are. Choose the longest side of the copies:")
                Spacer(Modifier.height(8.dp))
                for ((side, use) in listOf(
                    640 to "for chats and e-mail",
                    1280 to "for a phone screen",
                    1920 to "Full HD",
                    2560 to "for a tablet or laptop",
                    3840 to "4K",
                )) {
                    Text(
                        "$side pixels, $use",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable { onConfirm(side) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks whether files let go on a folder should be moved there or copied. */
@Composable
fun DropDialog(count: Int, folder: String, onDismiss: () -> Unit, onConfirm: (move: Boolean) -> Unit) {
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Move or copy 1 item?" else "Move or copy $count items?") },
        text = { Text("Into $folder") },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onConfirm(false) }) { Text("Copy") }
                TextButton(onClick = { onConfirm(true) }) { Text("Move") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/**
 * Sync the open folder with the other pane's: pick how, see what would happen, then start. Counts are worked out
 * afresh each time the choice changes.
 */
@Composable
fun SyncDialog(
    here: String,
    there: String,
    plan: (app.strata.vfs.SyncMode, (app.strata.vfs.SyncPlan?, String?) -> Unit) -> Unit,
    onStart: (plan: app.strata.vfs.SyncPlan, mode: app.strata.vfs.SyncMode, everyHours: Int, wifiOnly: Boolean, chargingOnly: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // A pair already on a schedule opens with its own choices.
    val existing = remember { app.strata.ops.SyncSchedules.find(context, here, there) }
    var mode by remember { mutableStateOf(existing?.mode ?: app.strata.vfs.SyncMode.ONE_WAY) }
    var everyHours by remember { mutableIntStateOf(existing?.everyHours ?: 0) }
    var wifiOnly by remember { mutableStateOf(existing?.wifiOnly ?: false) }
    var chargingOnly by remember { mutableStateOf(existing?.chargingOnly ?: false) }
    var result by remember { mutableStateOf<app.strata.vfs.SyncPlan?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(mode) {
        working = true
        result = null
        problem = null
        plan(mode) { p, e ->
            result = p
            problem = e
            working = false
        }
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync folders") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("From ${app.strata.vfs.Paths.name(here).ifEmpty { here }} to ${app.strata.vfs.Paths.name(there).ifEmpty { there }}", style = MaterialTheme.typography.bodyMedium)
                for (m in app.strata.vfs.SyncMode.entries) {
                    Row(
                        Modifier.fillMaxWidth().picks(mode == m) { mode = m }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        androidx.compose.material3.RadioButton(selected = mode == m, onClick = null, modifier = Modifier.padding(12.dp))
                        Column(Modifier.padding(top = 10.dp)) {
                            Text(m.label, style = MaterialTheme.typography.bodyLarge)
                            Text(m.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                val p = result
                when {
                    working -> Text("Comparing…", style = MaterialTheme.typography.bodyMedium)
                    problem != null -> Text(problem!!, color = MaterialTheme.colorScheme.error)
                    p == null || p.isEmpty -> Text("Nothing to do: the folders already match.", style = MaterialTheme.typography.bodyMedium)
                    else -> {
                        Text(
                            buildString {
                                append("${p.copies} file${if (p.copies == 1) "" else "s"} to copy")
                                if (p.bytes > 0) append(" (${app.strata.settings.Sizes.short(context, p.bytes)})")
                                if (p.deletes > 0) append(", ${p.deletes} to delete")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (p.deletes > 0) {
                            Text("Deleting is for good: it doesn't go to the recycle bin.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (p.clashes.isNotEmpty()) {
                            Text("${p.clashes.size} left alone: a file on one side has the name of a folder on the other.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                // Repeating: the same sync runs again by itself, copying only what changed since.
                Text("Repeat", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, hours) in app.strata.ops.SYNC_REPEATS) {
                        ChoiceChip(selected = everyHours == hours, onClick = { everyHours = hours }, label = { Text(label) })
                    }
                }
                if (everyHours > 0) {
                    Row(Modifier.fillMaxWidth().turns(wifiOnly, role = Role.Checkbox) { wifiOnly = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wifiOnly, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("Only on Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(Modifier.fillMaxWidth().turns(chargingOnly, role = Role.Checkbox) { chargingOnly = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = chargingOnly, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("Only while charging", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (mode == app.strata.vfs.SyncMode.MIRROR) {
                        Text("Each run also deletes what is extra on the other side, without asking.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (existing != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Repeats now: ${app.strata.ops.SYNC_REPEATS.firstOrNull { it.second == existing.everyHours }?.first?.lowercase() ?: "every ${existing.everyHours} hours"}" +
                                (if (existing.lastRun > 0) ". Last: ${existing.lastResult}" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { app.strata.ops.SyncSchedules.remove(context, existing); onDismiss() }) { Text("Stop repeating") }
                    }
                }
            }
        },
        confirmButton = {
            val p = result
            // A schedule can be saved even when the folders match today.
            TextButton(
                enabled = !working && p != null && (!p.isEmpty || everyHours > 0),
                onClick = { p?.let { onStart(it, mode, everyHours, wifiOnly, chargingOnly) } },
            ) { Text(if (everyHours > 0) "Sync and repeat" else "Sync") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A kind of new file: an extension added to the name, or a dot-file with a fixed name and what it does. */
private class NewKind(val label: String, val ext: String? = null, val dotName: String? = null, val note: String? = null)

private val NEW_TYPES = listOf(
    NewKind("Text", ".txt"), NewKind("Markdown", ".md"), NewKind("HTML", ".html"), NewKind("JSON", ".json"),
    NewKind("CSV", ".csv"), NewKind("XML", ".xml"), NewKind("Script", ".sh"), NewKind("Kotlin", ".kt"),
)

private val NEW_DOT_FILES = listOf(
    NewKind(".nomedia", dotName = ".nomedia", note = "Gallery and music apps skip this folder's pictures, videos and songs."),
    NewKind(".nopreview", dotName = ".nopreview", note = "Strata and MiXplorer show plain icons here instead of previews."),
    NewKind(".nothumbnail", dotName = ".nothumbnail", note = "Files in this folder show their type's icon, not a picture of what is in them."),
    NewKind(".nosearch", dotName = ".nosearch", note = "Searches pass over this folder and everything in it."),
    NewKind(".gitignore", dotName = ".gitignore", note = "Lists files Git should leave out."),
    NewKind(".editorconfig", dotName = ".editorconfig", note = "Sets indents and line ends for code editors."),
)

/**
 * Quick picks for a new file. A type swaps the name's extension and leaves the name before it picked, so typing
 * replaces it; a dot-file sets the whole name and says what it does.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewFileKinds(name: String, onPick: (name: String, baseEnd: Int) -> Unit) {
    val soft = app.strata.skin.LocalSkin.current.colors.textSecondary
    @Composable
    fun chips(kinds: List<NewKind>) {
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            for (k in kinds) {
                val on = if (k.dotName != null) name.trim() == k.dotName else name.trim().endsWith(k.ext!!, ignoreCase = true) && !name.trim().startsWith(".")
                ChoiceChip(
                    selected = on,
                    onClick = {
                        if (k.dotName != null) {
                            onPick(k.dotName, k.dotName.length)
                        } else {
                            val current = name.trim()
                            val dot = current.lastIndexOf('.')
                            val base = when {
                                current.isEmpty() || current.startsWith(".") -> "New file"
                                dot > 0 -> current.substring(0, dot)
                                else -> current
                            }
                            onPick(base + k.ext, base.length)
                        }
                    },
                    label = { Text(k.label) },
                )
            }
        }
    }
    Column(Modifier.padding(top = 8.dp)) {
        Text("Type", style = MaterialTheme.typography.labelLarge, color = soft)
        chips(NEW_TYPES)
        Text("Folder files", style = MaterialTheme.typography.labelLarge, color = soft, modifier = Modifier.padding(top = 6.dp))
        chips(NEW_DOT_FILES)
        NEW_DOT_FILES.firstOrNull { it.dotName == name.trim() }?.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = soft, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
