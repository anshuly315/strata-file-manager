package app.strata.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.verticalScroll
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.vfs.FileEntry

/** Asks for the order of the PDFs to join and the new file's name. */
@Composable
fun JoinPdfsDialog(files: List<FileEntry>, onDismiss: () -> Unit, onJoin: (order: List<String>, name: String) -> Unit) {
    var order by remember { mutableStateOf(files) }
    var name by remember { mutableStateOf(files.first().name.substringBeforeLast('.') + " joined.pdf") }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join ${files.size} PDFs") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("New file") }, modifier = Modifier.fillMaxWidth())
                Text(
                    "Pages follow in this order: drag a file by its handle to move it. The files themselves stay as they are.",
                    style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
                androidx.compose.foundation.layout.Box(Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    app.strata.ui.ArrangeList(
                        items = order,
                        idOf = { it.path },
                        label = { it.name },
                        onMove = { from, to -> order = order.toMutableList().apply { add(to, removeAt(from)) } },
                        leading = { f -> Text("${order.indexOf(f) + 1}.", color = LocalSkin.current.colors.textSecondary) },
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && '/' !in name, onClick = { onJoin(order.map { it.path }, name.trim()) }) { Text("Join") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
