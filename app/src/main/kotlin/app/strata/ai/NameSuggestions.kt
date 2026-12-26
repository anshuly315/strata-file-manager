package app.strata.ai

import app.strata.feel.ChoiceChip
import app.strata.feel.FeelSwitch
import app.strata.feel.turns
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/*
 * Names offered while renaming, as Samsung's My Files does for long names: they show up on their
 * own under the name field and a tap puts one in it.
 *
 * Without any AI, quick fixes for untidy names: separators turned into spaces, copy markers and long
 * runs of digits taken out, camera names turned into dates. With the online AI on (see [NamingAi]),
 * names that say what is in the file are added, from its name and the start of its text.
 */

private val COPY_MARK = Regex("""(\s*\(\d{1,3}\)|\s*-\s*copy(\s*\(\d+\))?|^copy of\s+)""", RegexOption.IGNORE_CASE)
private val LONG_ID = Regex("""(?<![A-Za-z])[0-9a-fA-F]{12,}(?![A-Za-z])|(?<!\d)\d{9,}(?!\d)""")
private val CAMERA = Regex("""^(IMG|VID|PXL|DSC|Screenshot|Screenrecorder|WhatsApp Image|IMG-|VID-)[_ -]?(\d{4})(\d{2})(\d{2})[_ -]?(\d{2})?(\d{2})?(\d{2})?.*""", RegexOption.IGNORE_CASE)

/** The part of [name] before its extension, and the extension with its dot ("" for none). */
private fun split(name: String): Pair<String, String> {
    val dot = name.lastIndexOf('.')
    return if (dot > 0 && name.length - dot in 2..8) name.substring(0, dot) to name.substring(dot) else name to ""
}

/** Whether the name is long or untidy enough that suggestions should show up by themselves. */
fun wantsSuggestions(name: String): Boolean {
    val stem = split(name).first
    return stem.length > 32 || COPY_MARK.containsMatchIn(stem) || LONG_ID.containsMatchIn(stem) ||
        CAMERA.matches(stem) || stem.count { it == '_' } >= 2 || stem.count { it == '.' } >= 2
}

/** Tidier versions of [name], with its extension kept. Quick and without AI. */
fun quickNames(name: String): List<String> {
    val (stem, ext) = split(name)
    val out = mutableListOf<String>()
    CAMERA.matchEntire(stem)?.let { m ->
        val kind = when {
            m.groupValues[1].startsWith("VID", true) || m.groupValues[1].startsWith("Screenrec", true) -> "Video"
            m.groupValues[1].startsWith("Screenshot", true) -> "Screenshot"
            else -> "Photo"
        }
        val (y, mo, d, h, mi) = listOf(2, 3, 4, 5, 6).map { m.groupValues[it] }
        out += "$kind $y-$mo-$d" + if (h.isNotEmpty() && mi.isNotEmpty()) " $h.$mi" else ""
    }
    val clean = stem
        .replace(COPY_MARK, "")
        .replace(LONG_ID, "")
        .replace(Regex("""[_.]+"""), " ")
        .replace(Regex("""(?<=[a-z])(?=[A-Z][a-z])"""), " ")
        .replace(Regex("""\s*-\s*-+\s*"""), " - ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '_')
    if (clean.isNotEmpty() && clean != stem) out += clean
    // A shorter one: the first few words.
    val words = clean.split(' ').filter { it.isNotBlank() }
    if (words.size > 6) out += words.take(5).joinToString(" ")
    return out.map { it + ext }.filter { it != name && it.length <= 255 }.distinct().take(3)
}

/** The first lines of text in the file, for the AI to name it by, or "" when there is none to read. */
private fun startOfText(file: File, limit: Int = 1500): String = runCatching {
    val ext = file.extension.lowercase()
    when {
        ext in setOf("txt", "md", "csv", "json", "xml", "html", "htm", "log", "srt", "yaml", "yml", "ini", "tex", "rtf") ->
            file.bufferedReader().use { r -> CharArray(limit).let { buf -> String(buf, 0, r.read(buf).coerceAtLeast(0)) } }
        ext == "pdf" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                app.strata.tools.Pdfs.open(file, fd).use { pdf ->
                    buildString {
                        for (i in 0 until minOf(pdf.pageCount, 2)) {
                            if (length >= limit) break
                            pdf.openPage(i).use { page -> page.textContents.forEach { append(it.text).append('\n') } }
                        }
                    }.take(limit)
                }
            }
        else -> ""
    }
}.getOrDefault("").replace(Regex("""\s+"""), " ").trim()

private const val SYSTEM = "You name files on a phone. Suggest 3 clear file names for the file described: 2 to 8 words, " +
    "saying what the file is, in the language of its name and text. Keep what tells it apart, such as people's names, " +
    "dates, versions, part or chapter numbers. Use plain words and spaces, no underscores. Give only the names, one per " +
    "line, without the extension, quotes, numbering or anything else."

/** Names from the online AI, with the extension kept. */
suspend fun aiNames(file: File): List<String> {
    val name = file.name
    val (_, ext) = split(name)
    val config = NamingAi.config.value
    val text = if (config.readContent) withContext(Dispatchers.IO) { startOfText(file) } else ""
    val user = buildString {
        append("Current name: ").append(name).append('\n')
        if (file.isDirectory) append("It is a folder.\n") else {
            append("Size: ").append(file.length()).append(" bytes\n")
        }
        append("Last changed: ").append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(file.lastModified()))).append('\n')
        if (text.isNotEmpty()) append("Text from the start of the file:\n").append(text)
    }
    return NamingAi.complete(SYSTEM, user).lines()
        .map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("""^\d+[.)]\s*"""), "").trim('"', '\'', '`', ' ') }
        .map { if (ext.isNotEmpty() && it.endsWith(ext, ignoreCase = true)) it.dropLast(ext.length) else it }
        .map { it.replace('/', '-').replace(Regex("""\s+"""), " ").trim().take(120) }
        .filter { it.isNotEmpty() }
        .map { it + ext }
        .filter { it != name }
        .distinct()
        .take(3)
}

/**
 * Suggested names under the name field. [path] is the file being renamed. Quick fixes show at
 * once; the AI's names follow by themselves for long or untidy names, or on a tap for any name.
 */
@Composable
fun NameSuggestions(path: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    NamingAi.init(context)
    val config by NamingAi.config.collectAsState()
    val file = remember(path) { File(path) }
    val name = file.name
    val untidy = remember(name) { wantsSuggestions(name) }
    val quick = remember(name) { quickNames(name) }
    var asked by remember(path) { mutableStateOf(false) }
    var loading by remember(path) { mutableStateOf(false) }
    var fromAi by remember(path) { mutableStateOf<List<String>>(emptyList()) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val aiReady = config.enabled && NamingAi.active()
    fun ask() {
        asked = true
        loading = true
        problem = null
        scope.launch {
            runCatching { aiNames(file) }
                .onSuccess { fromAi = it; if (it.isEmpty()) problem = "No names came back" }
                .onFailure { problem = it.message ?: "The AI couldn't be reached" }
            loading = false
        }
    }
    // Long and untidy names get the AI's names without asking, as in My Files.
    LaunchedEffect(path, aiReady) { if (aiReady && untidy && !asked) ask() }

    val names = (fromAi + quick).distinct()
    AnimatedVisibility(visible = names.isNotEmpty() || untidy || aiReady, enter = fadeIn() + expandVertically()) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("Suggested names", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (n in names) {
                    SuggestionChip(
                        onClick = { onPick(n) },
                        label = { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp)) },
                        icon = if (n in fromAi) { { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)) } } else null,
                    )
                }
                when {
                    loading -> CircularProgressIndicator(Modifier.size(20.dp).padding(2.dp), strokeWidth = 2.dp)
                    aiReady && !asked -> AssistChip(
                        onClick = { ask() },
                        label = { Text("Ask AI") },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(AssistChipDefaults.IconSize)) },
                    )
                    !aiReady -> AssistChip(
                        onClick = { setup = true },
                        label = { Text("AI names") },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(AssistChipDefaults.IconSize)) },
                    )
                }
            }
            problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (setup) AiNamingDialog(onDismiss = { setup = false })
}

/** Turns the online AI for names on or off and chooses the company, the key and the model. */
@Composable
fun AiNamingDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    NamingAi.init(context)
    val config by NamingAi.config.collectAsState()
    var key by remember(config.provider) { mutableStateOf("") }
    var model by remember(config.provider, config.model) { mutableStateOf(config.model) }
    var base by remember(config.provider, config.baseUrl) { mutableStateOf(config.baseUrl) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun save() {
        if (key.isNotBlank()) NamingAi.setKey(key)
        NamingAi.setModel(model)
        if (config.provider == AiProvider.Compatible) NamingAi.setBaseUrl(base)
        key = ""
    }
    MovingDialog(
        onDismissRequest = { save(); onDismiss() },
        title = { Text("AI names") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Suggests names that say what a file is, when you rename it. Uses an AI service of your choice with your own " +
                        "key. While it is on, the file's name, size and date" +
                        (if (config.readContent) ", and the first lines of its text," else "") +
                        " are sent to that service. The key stays encrypted on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(Modifier.turns(config.enabled) { NamingAi.setEnabled(it) }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Use AI for names", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    FeelSwitch(checked = config.enabled, onCheckedChange = null)
                }
                Text("Service", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in AiProvider.entries) {
                        ChoiceChip(selected = config.provider == p, onClick = { save(); NamingAi.setProvider(p) }, label = { Text(p.label) })
                    }
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(if (config.hasKey) "Key (saved; type to replace)" else "Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (config.provider.keyPage.isNotEmpty()) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(config.provider.keyPage))) }
                    }) { Text("Get a key from ${config.provider.label.substringBefore(" (")}") }
                }
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (config.provider == AiProvider.Compatible) {
                    OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Address, such as http://192.168.1.5:11434/v1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.turns(config.readContent) { NamingAi.setReadContent(it) }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Read the start of files", style = MaterialTheme.typography.bodyLarge)
                        Text("Better names for documents. Off sends only the name.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FeelSwitch(checked = config.readContent, onCheckedChange = null)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !testing, onClick = {
                        save()
                        testing = true
                        result = null
                        scope.launch {
                            result = runCatching { NamingAi.complete("Answer with one word.", "Say OK.") }
                                .fold({ "Works: the service answered" }, { it.message ?: "Didn't work" })
                            testing = false
                        }
                    }) { Text("Test") }
                    if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(); onDismiss() }) { Text("Done") } },
    )
}
