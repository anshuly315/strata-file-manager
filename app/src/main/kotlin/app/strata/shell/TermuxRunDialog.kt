package app.strata.shell

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.vfs.FileEntry
import kotlinx.coroutines.launch

/**
 * Runs a script in Termux: the command is remembered for that file ({file} stands for it), and runs
 * either in a Termux terminal or hidden, with what it printed shown here.
 */
@Composable
fun TermuxRunDialog(file: FileEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf(Termux.commandFor(context, file.path)) }
    var here by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Termux.Result?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }

    fun go() {
        Termux.remember(context, file.path, command)
        problem = null
        if (!here) {
            runCatching { Termux.runInTerminal(context, command, file.path) }.onFailure { help = true }.onSuccess { onDismiss() }
            return
        }
        running = true
        result = null
        scope.launch {
            try {
                result = Termux.runHere(context, command, file.path)
            } catch (e: Exception) {
                help = true
            }
            running = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) go() else help = true }

    if (help) {
        TermuxHelpDialog { help = false }
        return
    }
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("Run ${file.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Command") },
                    supportingText = { Text("{file} is this file. Remembered for next time.") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = here, onClick = { here = true }, label = { Text("Show here") })
                    FilterChip(selected = !here, onClick = { here = false }, label = { Text("Open Termux") })
                }
                if (running) Text("Running in Termux…", style = MaterialTheme.typography.bodySmall)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                result?.let { r ->
                    Text(
                        r.problem?.let(::plainProblem) ?: if (r.exitCode == 0) "Finished" else "Ended with code ${r.exitCode}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (r.exitCode == 0 && r.problem == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    val shown = buildString {
                        append(r.output.trimEnd())
                        if (r.errors.isNotBlank()) { if (isNotEmpty()) append("\n"); append(r.errors.trimEnd()) }
                    }.ifEmpty { "(It printed nothing.)" }
                    SelectionContainer {
                        Text(
                            shown, fontFamily = FontFamily.Monospace, fontSize = 12.sp, softWrap = false,
                            modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !running && command.isNotBlank(), onClick = {
                if (Termux.permitted(context)) go() else permission.launch(Termux.PERMISSION)
            }) { Text(if (result == null) "Run" else "Run again") }
        },
        dismissButton = { TextButton(enabled = !running, onClick = onDismiss) { Text("Close") } },
    )
}

/** Termux's error, without its code fences and headings, and the usual fix when it can't reach storage. */
private fun plainProblem(raw: String): String {
    val text = raw.lines().map { it.trim() }
        .filter { it.isNotEmpty() && it != "```" && !it.startsWith("Error Code") }
        .joinToString(" ") { it.removePrefix("Error Message (FileUtils Error):").trim() }
        .trim()
    return if ("Permission Denied" in text && "/storage/" in text) {
        "Termux can't reach your files yet. Open Termux and run termux-setup-storage once, then try again."
    } else {
        text
    }
}
