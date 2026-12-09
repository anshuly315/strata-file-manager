package app.strata.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.vfs.BatchRename
import app.strata.vfs.FileEntry
import app.strata.vfs.LetterCase
import app.strata.vfs.RenamePlan
import app.strata.vfs.RenameRule

private const val PREVIEW_ROWS = 5

/**
 * Renames several items at once: a name pattern with a counter, find and replace, and letter case,
 * with the new names shown before anything is changed.
 */
@Composable
fun BatchRenameDialog(entries: List<FileEntry>, siblings: Collection<String>, onDismiss: () -> Unit, onRename: (RenamePlan) -> Unit) {
    val colors = LocalSkin.current.colors
    var rule by remember { mutableStateOf(RenameRule()) }
    var start by remember { mutableStateOf("1") }
    var digits by remember { mutableStateOf("1") }
    val plan = remember(entries, rule, siblings) { BatchRename.plan(entries, rule, siblings) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename ${entries.size} items") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rule.template,
                    onValueChange = { rule = rule.copy(template = it) },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Each chip adds a placeholder to the end of the pattern.
                    for ((token, label) in listOf("{name}" to "Old name", "{n}" to "Number", "{date}" to "Date changed", "{ext}" to "Extension")) {
                        AssistChip(onClick = { rule = rule.copy(template = rule.template + token) }, label = { Text(label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { text ->
                            start = text.filter { it.isDigit() }.take(6)
                            rule = rule.copy(start = start.toIntOrNull() ?: 1)
                        },
                        label = { Text("Numbers start at") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = digits,
                        onValueChange = { text ->
                            digits = text.filter { it.isDigit() }.take(1)
                            rule = rule.copy(digits = digits.toIntOrNull()?.coerceIn(1, 9) ?: 1)
                        },
                        label = { Text("Digits") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rule.find,
                        onValueChange = { rule = rule.copy(find = it) },
                        label = { Text("Find") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = rule.replace,
                        onValueChange = { rule = rule.copy(replace = it) },
                        label = { Text("Replace with") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clickable { rule = rule.copy(regex = !rule.regex) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = rule.regex, onCheckedChange = { rule = rule.copy(regex = it) })
                    Text("Find is a regular expression")
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in LetterCase.entries) {
                        FilterChip(selected = rule.case == option, onClick = { rule = rule.copy(case = option) }, label = { Text(option.label) })
                    }
                }
                Text("Preview", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                for (step in plan.steps.take(PREVIEW_ROWS)) {
                    Column {
                        Text(step.entry.name, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            step.newName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = if (step.changes) colors.text else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (plan.steps.size > PREVIEW_ROWS) {
                    Text("and ${plan.steps.size - PREVIEW_ROWS} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                plan.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRename(plan) }, enabled = plan.problem == null && plan.changed > 0) {
                Text(if (plan.changed > 0) "Rename ${plan.changed}" else "Rename")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
