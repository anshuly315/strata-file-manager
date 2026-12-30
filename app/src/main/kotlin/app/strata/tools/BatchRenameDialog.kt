package app.strata.tools

import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.LocalMotion
import app.strata.motion.MovingDialog
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.skin.LocalSkin
import app.strata.vfs.BatchRename
import app.strata.vfs.FileEntry
import app.strata.vfs.LetterCase
import app.strata.vfs.RenameOrder
import app.strata.vfs.RenamePlan
import app.strata.vfs.RenameRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val PREVIEW_ROWS = 6

/** Reads and changes the step being set as if it were a rule on its own. */
private class CurrentStep(private val get: () -> RenameRule, private val set: (RenameRule) -> Unit) {
    operator fun getValue(owner: Any?, property: kotlin.reflect.KProperty<*>): RenameRule = get()
    operator fun setValue(owner: Any?, property: kotlin.reflect.KProperty<*>, value: RenameRule) = set(value)
}

/** Placeholders offered as chips: what goes in, and what the chip says. */
private val TOKENS = listOf(
    "{name}" to "Old name", "{n}" to "Number", "{ext}" to "Extension", "{parent}" to "Folder",
    "{date}" to "Date changed", "{time}" to "Time", "{taken}" to "Date taken", "{size}" to "Size",
    "{artist}" to "Artist", "{album}" to "Album", "{title}" to "Title", "{track}" to "Track", "{year}" to "Year",
    "{width}x{height}" to "Width×height", "{camera}" to "Camera",
    "{app}" to "App name", "{version}" to "Version", "{package}" to "Package",
)

/**
 * Renames several items at once, with MiXplorer's set of tools: a name pattern with placeholders
 * (photo dates and music tags too), a counter with its start, step, digits and order, cutting and
 * inserting characters, find and replace, letter case, the extension, and saved presets. The new
 * names are shown before anything changes, and the rename can be undone afterwards.
 */
@Composable
fun BatchRenameDialog(entries: List<FileEntry>, siblings: Collection<String>, onDismiss: () -> Unit, onRename: (RenamePlan) -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    // An APK's name is read through the package manager.
    RenameFacts.context = context.applicationContext
    // One or more steps, each working on the names the one before it made; [at] is the one being set.
    var rules by remember { mutableStateOf(listOf(RenameRule())) }
    var at by remember { mutableStateOf(0) }
    var rule by CurrentStep(
        get = { rules[at.coerceIn(0, rules.lastIndex)] },
        set = { value -> rules = rules.toMutableList().also { it[at.coerceIn(0, it.lastIndex)] = value } },
    )
    var open by remember { mutableStateOf(setOf<String>()) }
    var presets by remember { mutableStateOf(RenamePresets.load(context)) }
    var naming by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    // Photo dates and music tags are read once, off the main thread, when the pattern first asks for them.
    val facts = remember { mutableStateMapOf<String, Map<String, String>>() }
    var reading by remember { mutableStateOf(false) }
    val needsFacts = rules.any(BatchRename::needsFacts)
    LaunchedEffect(needsFacts) {
        if (needsFacts && facts.isEmpty()) {
            reading = true
            val found = withContext(Dispatchers.IO) { entries.associate { it.path to RenameFacts.of(it) } }
            facts.putAll(found)
            reading = false
        }
    }
    // "Edit as text": every name on a line of its own, changed by hand. Null while the rules are in use.
    var lines by remember { mutableStateOf<String?>(null) }
    val typed = lines
    val plan = remember(entries, rules, siblings, facts.size, typed) {
        if (typed != null) BatchRename.fromLines(entries, typed, siblings)
        else BatchRename.plan(entries, rules, siblings, facts = BatchRename.Facts { facts[it.path].orEmpty() })
    }

    fun section(key: String) { open = if (key in open) open - key else open + key }

    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename ${entries.size} items") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (presets.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((name, saved) in presets) {
                            InputChip(
                                selected = rules == saved,
                                onClick = { rules = saved; at = 0 },
                                label = { Text(name) },
                                trailingIcon = {
                                    Text("×", modifier = Modifier.clickable { presets = RenamePresets.remove(context, name) }.padding(horizontal = 4.dp))
                                },
                            )
                        }
                    }
                }
                if (typed != null) {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { lines = it },
                        label = { Text("One name on each line") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        minLines = 4,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row {
                        TextButton(onClick = { lines = entries.joinToString("\n") { it.name } }) { Text("Start again") }
                        TextButton(onClick = { lines = null }) { Text("Use rules instead") }
                    }
                } else {
                TextButton(onClick = { lines = plan.steps.joinToString("\n") { it.newName } }) { Text("Edit the names as text") }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (rules.size > 1) for (i in rules.indices) {
                        InputChip(
                            selected = i == at,
                            onClick = { at = i },
                            label = { Text("Step ${i + 1}") },
                            trailingIcon = {
                                Text("×", modifier = Modifier.clickable {
                                    rules = rules.filterIndexed { n, _ -> n != i }
                                    at = (if (at > i) at - 1 else at).coerceIn(0, rules.lastIndex)
                                }.padding(horizontal = 4.dp))
                            },
                        )
                    }
                    if (rules.size < 8) AssistChip(onClick = { rules = rules + RenameRule(); at = rules.lastIndex }, label = { Text("Add a step") })
                }
                if (rules.size > 1) Text(
                    if (at == 0) "Works on the names as they are now." else "Works on the names step $at made.",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
                OutlinedTextField(
                    value = rule.template,
                    onValueChange = { rule = rule.copy(template = it) },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Each chip adds a placeholder to the end of the pattern.
                    for ((token, label) in TOKENS) {
                        AssistChip(onClick = { rule = rule.copy(template = rule.template + token) }, label = { Text(label) })
                    }
                }
                if (reading) Text("Reading dates and tags…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)

                Fold("Numbering", "number" in open, { section("number") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Start", rule.start, Modifier.weight(1f), signed = true) { rule = rule.copy(start = it) }
                        NumberField("Step", rule.step, Modifier.weight(1f), signed = true) { rule = rule.copy(step = it) }
                        NumberField("Digits", rule.digits, Modifier.weight(1f)) { rule = rule.copy(digits = it.coerceIn(1, 9)) }
                    }
                    Text("Count in the order of", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (order in RenameOrder.entries) {
                            ChoiceChip(selected = rule.order == order, onClick = { rule = rule.copy(order = order) }, label = { Text(order.label) })
                        }
                    }
                }

                Fold("Find and replace", "find" in open || rule.find.isNotEmpty(), { section("find") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(rule.find, { rule = rule.copy(find = it) }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(rule.replace, { rule = rule.copy(replace = it) }, label = { Text("Replace with") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Tick("Regular expression", rule.regex) { rule = rule.copy(regex = it) }
                    Tick("Match capitals", rule.matchCase) { rule = rule.copy(matchCase = it) }
                }

                Fold("Cut and insert", "cut" in open, { section("cut") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Cut from start", rule.removeFirst, Modifier.weight(1f)) { rule = rule.copy(removeFirst = it) }
                        NumberField("Cut from end", rule.removeLast, Modifier.weight(1f)) { rule = rule.copy(removeLast = it) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            rule.insertText, { rule = rule.copy(insertText = it) },
                            label = { Text("Insert") }, singleLine = true, modifier = Modifier.weight(2f),
                        )
                        NumberField("At", rule.insertAt, Modifier.weight(1f), signed = true) { rule = rule.copy(insertAt = it) }
                    }
                    Text("At 0 is the start; −1 is the end, −2 before the last letter.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }

                Fold("Letters and extension", "case" in open, { section("case") }) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in LetterCase.entries) {
                            ChoiceChip(selected = rule.case == option, onClick = { rule = rule.copy(case = option) }, label = { Text(option.label) })
                        }
                    }
                    Tick("Tidy spaces", rule.tidySpaces) { rule = rule.copy(tidySpaces = it) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(selected = rule.newExtension == null, onClick = { rule = rule.copy(newExtension = null) }, label = { Text("Keep extension") })
                        ChoiceChip(selected = rule.newExtension == "", onClick = { rule = rule.copy(newExtension = "") }, label = { Text("Remove it") })
                        ChoiceChip(selected = !rule.newExtension.isNullOrEmpty(), onClick = { rule = rule.copy(newExtension = rule.newExtension?.ifEmpty { null } ?: "txt") }, label = { Text("Change it") })
                    }
                    if (!rule.newExtension.isNullOrEmpty()) {
                        OutlinedTextField(
                            rule.newExtension.orEmpty(), { rule = rule.copy(newExtension = it.trim().trimStart('.').ifEmpty { "x" }) },
                            label = { Text("New extension") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    }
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

                if (naming) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(presetName, { presetName = it.take(30) }, label = { Text("Preset name") }, singleLine = true, modifier = Modifier.weight(1f))
                        TextButton(enabled = presetName.isNotBlank(), onClick = {
                            presets = RenamePresets.save(context, presetName.trim(), rules)
                            naming = false
                            presetName = ""
                        }) { Text("Save") }
                    }
                } else if (typed == null && rules.any { it != RenameRule() } && presets.none { it.second == rules }) {
                    TextButton(onClick = { naming = true }) { Text("Save as a preset") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRename(plan) }, enabled = plan.problem == null && plan.changed > 0 && !reading) {
                Text(if (plan.changed > 0) "Rename ${plan.changed}" else "Rename")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Fold(title: String, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (open) "Fold" else "Unfold")
        }
        AnimatedVisibility(open, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
private fun Tick(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().turns(checked, role = Role.Checkbox, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Text(label)
    }
}

/** A whole-number field that keeps what is typed while it is being typed (a lone "-", an empty box). */
@Composable
private fun NumberField(label: String, value: Int, modifier: Modifier, signed: Boolean = false, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { if (text.toIntOrNull() != value) text = value.toString() }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            val clean = typed.filterIndexed { i, c -> c.isDigit() || (signed && c == '-' && i == 0) }.take(6)
            text = clean
            clean.toIntOrNull()?.let(onChange) ?: if (clean.isEmpty()) onChange(0) else Unit
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Text else KeyboardType.Number),
        modifier = modifier,
    )
}

/** Rename patterns kept by name, in the order they were saved. */
object RenamePresets {
    private fun prefs(context: Context) = context.getSharedPreferences("rename_presets", Context.MODE_PRIVATE)

    fun load(context: Context): List<Pair<String, List<RenameRule>>> {
        val text = prefs(context).getString("presets", null) ?: return emptyList()
        return runCatching {
            val root = JSONObject(text)
            root.keys().asSequence().map { name -> name to decodeAll(root.getJSONObject(name)) }.toList()
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, name: String, rules: List<RenameRule>): List<Pair<String, List<RenameRule>>> =
        write(context, load(context).filter { it.first != name } + (name to rules))

    fun remove(context: Context, name: String): List<Pair<String, List<RenameRule>>> =
        write(context, load(context).filter { it.first != name })

    private fun write(context: Context, list: List<Pair<String, List<RenameRule>>>): List<Pair<String, List<RenameRule>>> {
        val root = JSONObject()
        for ((name, rules) in list) root.put(name, encodeAll(rules))
        prefs(context).edit().putString("presets", root.toString()).apply()
        return list
    }

    /** The first step with the others under "then", so presets saved before there were steps still read. */
    private fun encodeAll(rules: List<RenameRule>): JSONObject =
        encode(rules.first()).also { o -> if (rules.size > 1) o.put("then", org.json.JSONArray(rules.drop(1).map(::encode))) }

    private fun decodeAll(o: JSONObject): List<RenameRule> {
        val then = o.optJSONArray("then")
        return listOf(decode(o)) + (0 until (then?.length() ?: 0)).map { decode(then!!.getJSONObject(it)) }
    }

    private fun encode(r: RenameRule) = JSONObject()
        .put("template", r.template).put("find", r.find).put("replace", r.replace).put("regex", r.regex)
        .put("matchCase", r.matchCase).put("case", r.case.name).put("start", r.start).put("step", r.step)
        .put("digits", r.digits).put("removeFirst", r.removeFirst).put("removeLast", r.removeLast)
        .put("insertText", r.insertText).put("insertAt", r.insertAt).put("newExtension", r.newExtension ?: JSONObject.NULL)
        .put("tidySpaces", r.tidySpaces).put("order", r.order.name)

    private fun decode(o: JSONObject) = RenameRule(
        template = o.optString("template", "{name}"),
        find = o.optString("find"),
        replace = o.optString("replace"),
        regex = o.optBoolean("regex"),
        matchCase = o.optBoolean("matchCase"),
        case = runCatching { LetterCase.valueOf(o.optString("case")) }.getOrDefault(LetterCase.KEEP),
        start = o.optInt("start", 1),
        step = o.optInt("step", 1),
        digits = o.optInt("digits", 1),
        removeFirst = o.optInt("removeFirst"),
        removeLast = o.optInt("removeLast"),
        insertText = o.optString("insertText"),
        insertAt = o.optInt("insertAt"),
        newExtension = if (o.isNull("newExtension")) null else o.optString("newExtension"),
        tidySpaces = o.optBoolean("tidySpaces"),
        order = runCatching { RenameOrder.valueOf(o.optString("order")) }.getOrDefault(RenameOrder.SHOWN),
    )
}
