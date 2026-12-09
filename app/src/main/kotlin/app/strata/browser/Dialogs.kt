package app.strata.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import app.strata.motion.shake
import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileEntry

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
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var problem by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; problem = null },
                singleLine = true,
                label = { Text(label) },
                isError = problem != null,
                supportingText = problem?.let { message -> { Text(message) } },
                modifier = Modifier.shake(shakes),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val found = validate(text)
                    if (found == null) {
                        onConfirm(text)
                    } else {
                        problem = found
                        shakes++
                    }
                },
                enabled = text.isNotBlank() && (allowInitial || text != initial),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DeleteDialog(count: Int, useTrash: Boolean, onDismiss: () -> Unit, onConfirm: (permanently: Boolean) -> Unit) {
    val items = if (count == 1) "1 item" else "$count items"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (useTrash) "Move $items to the recycle bin?" else "Delete $items?") },
        text = {
            Column {
                Text(
                    if (useTrash) {
                        "They stay in the recycle bin for ${BrowserViewModel.TRASH_DAYS} days, then are removed."
                    } else {
                        "This removes them permanently."
                    },
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    if (useTrash) {
                        TextButton(onClick = { onConfirm(true) }) {
                            Text("Delete permanently", color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = { onConfirm(false) }) { Text("Move to bin") }
                    } else {
                        TextButton(onClick = { onConfirm(true) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
fun ConflictDialog(existing: FileEntry, onAnswer: (ConflictChoice, Boolean) -> Unit) {
    var forAll by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onAnswer(ConflictChoice.SKIP, false) },
        title = { Text("${existing.name} already exists") },
        text = {
            Column {
                Text("Choose what to do with the ${if (existing.isDirectory) "folder" else "file"} that is already here.")
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { forAll = !forAll },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = forAll, onCheckedChange = { forAll = it })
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
