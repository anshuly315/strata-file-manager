package app.strata.browser

import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin

/** The finer choices for a search: kinds, where to look, how names match, sizes and ages. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchOptionsDialog(start: SearchOptions, onDismiss: () -> Unit, onApply: (SearchOptions) -> Unit) {
    val colors = LocalSkin.current.colors
    var o by remember { mutableStateOf(start) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search options") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Kinds", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = o.kinds.isEmpty() && !o.foldersOnly, onClick = { o = o.copy(kinds = emptySet(), foldersOnly = false) }, label = { Text("Everything") })
                    for ((label, _) in SEARCH_KINDS) {
                        FilterChip(
                            selected = label in o.kinds,
                            onClick = { o = o.copy(kinds = if (label in o.kinds) o.kinds - label else o.kinds + label, foldersOnly = false) },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(selected = o.foldersOnly, onClick = { o = o.copy(foldersOnly = !o.foldersOnly, kinds = emptySet()) }, label = { Text("Folders") })
                }

                Text("Where", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(selected = !o.everywhere, onClick = { o = o.copy(everywhere = false) }, label = { Text("This folder") })
                    ChoiceChip(selected = o.everywhere, onClick = { o = o.copy(everywhere = true) }, label = { Text("All storage") })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(selected = o.hidden == null, onClick = { o = o.copy(hidden = null) }, label = { Text("Hidden files as set") })
                    ChoiceChip(selected = o.hidden == true, onClick = { o = o.copy(hidden = true) }, label = { Text("Include") })
                    ChoiceChip(selected = o.hidden == false, onClick = { o = o.copy(hidden = false) }, label = { Text("Leave out") })
                }
                Tick("Skip folders with a .nosearch file", o.skipNoSearch) { o = o.copy(skipNoSearch = it) }
                Tick("Look inside archives (zip, 7z, rar, tar)", o.insideArchives) { o = o.copy(insideArchives = it) }

                Text("Names", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Tick("Regular expression", o.regex) { o = o.copy(regex = it) }
                Tick("Match capitals", o.matchCase) { o = o.copy(matchCase = it) }

                Text("Size in MB", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Whole("At least", o.minMb, Modifier.weight(1f)) { o = o.copy(minMb = it) }
                    Whole("At most", o.maxMb, Modifier.weight(1f)) { o = o.copy(maxMb = it) }
                }
                Text("Changed, in days ago", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Whole("Within", o.newerDays?.toLong(), Modifier.weight(1f)) { o = o.copy(newerDays = it?.toInt()) }
                    Whole("Over", o.olderDays?.toLong(), Modifier.weight(1f)) { o = o.copy(olderDays = it?.toInt()) }
                }
                Text("Leave a box empty for no limit. These replace the size and age chips.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = { onApply(o) }) { Text("Search") } },
        dismissButton = {
            Row {
                if (o != SearchOptions()) TextButton(onClick = { o = SearchOptions() }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun Tick(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().turns(checked, role = Role.Checkbox, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Text(label)
    }
}

@Composable
private fun Whole(label: String, value: Long?, modifier: Modifier, onChange: (Long?) -> Unit) {
    OutlinedTextField(
        value = value?.toString().orEmpty(),
        onValueChange = { t -> onChange(t.filter { it.isDigit() }.take(7).toLongOrNull()) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
