package app.strata.ops

import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.Role
import app.strata.feel.picks
import app.strata.feel.turns
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.vfs.FolderTasks
import app.strata.vfs.SyncMode

/** The plain path of a folder picked in Android's own chooser, or null when it isn't on the phone's storage. */
internal fun pathOfPicked(uri: Uri): String? {
    if (uri.authority != "com.android.externalstorage.documents") return null
    val (volume, inside) = DocumentsContract.getTreeDocumentId(uri).split(':', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    val root = if (volume == "primary") android.os.Environment.getExternalStorageDirectory().absolutePath else "/storage/$volume"
    return if (inside.isEmpty()) root else "$root/$inside"
}

/** Sets up a job that runs by itself: copy what is new, move files away once they are old, or keep dated archives. */
@Composable
fun TaskDialog(from: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(TaskKind.SYNC) }
    var here by remember { mutableStateOf(from) }
    var there by remember { mutableStateOf("") }
    var every by remember { mutableIntStateOf(24) }
    var days by remember { mutableStateOf("30") }
    var keep by remember { mutableStateOf("5") }
    var wifi by remember { mutableStateOf(false) }
    var charging by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    @Composable
    fun folder(label: String, value: String, wrong: String?, set: (String) -> Unit) {
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) pathOfPicked(uri).let { if (it == null) problem = "Type the path for folders that aren't on this phone" else { set(it); problem = null } }
        }
        OutlinedTextField(
            value, { set(it); problem = null }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            isError = wrong != null, supportingText = wrong?.let { { Text(it) } },
            // A keyboard's word corrections would spoil a path.
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            trailingIcon = { IconButton(onClick = { runCatching { pick.launch(null) } }) { Icon(Icons.Outlined.FolderOpen, contentDescription = "Choose the folder") } },
        )
    }

    @Composable
    fun tick(label: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().turns(on, role = Role.Checkbox, onChange = set), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }

    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("New scheduled task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in TaskKind.entries) Row(Modifier.fillMaxWidth().picks(kind == k) { kind = k }, verticalAlignment = Alignment.Top) {
                    RadioButton(selected = kind == k, onClick = null, modifier = Modifier.padding(12.dp))
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(k.label, style = MaterialTheme.typography.bodyLarge)
                        Text(k.detail, style = MaterialTheme.typography.bodySmall)
                    }
                }
                folder("From folder", here, null) { here = it }
                folder("To folder", there, problem) { there = it }
                if (kind == TaskKind.MOVE) OutlinedTextField(
                    days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("Move files older than (days)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (kind == TaskKind.ARCHIVE) {
                    OutlinedTextField(keep, { keep = it.filter(Char::isDigit).take(3) }, label = { Text("Archives to keep (0 for all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if ((keep.toIntOrNull() ?: 0) > 0) Text("When there are more, the oldest archive this task made is deleted for good.", style = MaterialTheme.typography.bodySmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, hours) in SYNC_REPEATS) if (hours > 0) ChoiceChip(selected = every == hours, onClick = { every = hours }, label = { Text(label) })
                }
                tick("Only on Wi-Fi", wifi) { wifi = it }
                tick("Only while charging", charging) { charging = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = here.trim().trimEnd('/')
                val b = there.trim().trimEnd('/')
                problem = FolderTasks.problem(a, b)
                if (problem == null) {
                    SyncSchedules.put(context, a, b, SyncMode.ONE_WAY, every, wifi, charging, kind, days.toIntOrNull() ?: 0, keep.toIntOrNull() ?: 0)
                    onDone("Saved. It runs ${SYNC_REPEATS.first { it.second == every }.first.lowercase()}.")
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
