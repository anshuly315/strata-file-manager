package app.strata.tools

import app.strata.feel.unspoken
import app.strata.feel.picks
import app.strata.motion.LeaveSwipe
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import app.strata.motion.MovingDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths
import app.strata.vfs.TextDocument
import app.strata.vfs.TextFiles
import app.strata.vfs.writeWhole
import androidx.compose.foundation.clickable
import androidx.compose.material3.RadioButton
import app.strata.vfs.UnencodableTextException
import app.strata.vfs.TextTooLargeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Above this the text field gets too slow to type in. */
private const val MAX_BYTES = 512 * 1024

/**
 * A plain editor for text, code and config files: monospace, line numbers, find, go to line,
 * undo and redo. It writes the file back in the encoding and line ends it was read with, and
 * works on files that only the privileged helper can reach.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: () -> Unit,
    /** Another way to look at this kind of file, such as a tree for JSON: the menu's label and what it does. */
    onShowAs: Pair<String, () -> Unit>? = null,
    /** Called instead of showing the file when it is Android's binary XML (as inside an APK), which a viewer decodes. */
    onBinaryXml: (() -> Unit)? = null,
) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val fs = Operations.fs
    val name = remember(path) { Paths.name(path) }

    val field = remember(path) { TextFieldState() }
    var document by remember(path) { mutableStateOf<TextDocument?>(null) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var looksBinary by remember(path) { mutableStateOf(false) }
    // What is on disk, to tell whether there is anything to save.
    var saved by remember(path) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var wrap by rememberSaveable { mutableStateOf(false) }
    var codeColours by rememberSaveable { mutableStateOf(true) }
    val codeKind = remember(path) { CodeKind.of(path) }
    var fontSize by rememberSaveable { mutableIntStateOf(14) }
    var menu by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<Int>()) }
    var matchIndex by remember { mutableIntStateOf(0) }
    // Find and replace: the second field, and where to carry on after a replacement.
    var replacing by remember { mutableStateOf(false) }
    var replacement by remember { mutableStateOf("") }
    var finds by remember { mutableIntStateOf(0) }
    var resumeAt by remember { mutableIntStateOf(-1) }
    var goToLine by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    // A new encoding or line end chosen in the menu: something to save even if the text is unchanged.
    var formatChanged by remember(path) { mutableStateOf(false) }
    var askFormat by remember { mutableStateOf(false) }
    // Saving stopped on a character the file's encoding can't hold.
    var cantStore by remember { mutableStateOf<UnencodableTextException?>(null) }

    fun show(doc: TextDocument) {
        document = doc
        formatChanged = false
        saved = doc.text
        field.setTextAndPlaceCursorAtEnd(doc.text)
        field.edit { selection = TextRange(0) }
        field.undoState.clearHistory()
    }

    LaunchedEffect(path) {
        try {
            val bytes = withContext(Dispatchers.IO) { fs.openInput(path).use { TextFiles.readAll(it, MAX_BYTES) } }
            if (onBinaryXml != null && app.strata.apk.Axml.isBinary(bytes)) {
                onBinaryXml()
                return@LaunchedEffect
            }
            val doc = withContext(Dispatchers.IO) { TextFiles.decode(bytes) }
            if (doc.binary) {
                looksBinary = true
                document = doc
            } else {
                show(doc)
            }
        } catch (e: TextTooLargeException) {
            problem = "$name is larger than ${app.strata.settings.Sizes.short(context, MAX_BYTES.toLong())}, which is more than this editor can handle smoothly."
        } catch (e: Exception) {
            problem = "Couldn't open $name: ${e.message ?: "unknown reason"}"
        }
    }

    val dirty by remember(path) { derivedStateOf { document != null && !looksBinary && (formatChanged || !field.text.contentEquals(saved)) } }
    val lineCount by remember(path) { derivedStateOf { field.text.count { it == '\n' } + 1 } }

    // Find: look again shortly after the query or the text changes.
    LaunchedEffect(query, finding, finds) {
        if (!finding || query.isEmpty()) {
            matches = emptyList()
            return@LaunchedEffect
        }
        val resume = resumeAt
        resumeAt = -1
        // After a replacement the next match is wanted at once; while typing, wait for a pause.
        if (resume < 0) delay(200)
        val text = field.text.toString()
        val found = withContext(Dispatchers.Default) { TextFiles.find(text, query) }
        matches = found
        matchIndex = 0
        if (resume >= 0 && found.isNotEmpty()) {
            // Carry on with the first match after the one just replaced.
            matchIndex = found.indexOfFirst { it >= resume }.coerceAtLeast(0)
            val start = found[matchIndex].coerceAtMost(text.length)
            field.edit { selection = TextRange(start, (start + query.length).coerceAtMost(text.length)) }
        }
    }

    fun jump(to: Int) {
        if (matches.isEmpty()) return
        matchIndex = ((to % matches.size) + matches.size) % matches.size
        val start = matches[matchIndex].coerceAtMost(field.text.length)
        val end = (start + query.length).coerceAtMost(field.text.length)
        field.edit { selection = TextRange(start, end) }
    }

    /** Replaces the match the find bar points at, then moves to the next one. */
    fun replaceOne() {
        val start = matches.getOrNull(matchIndex) ?: return
        val end = start + query.length
        // The text may have been edited since the matches were found.
        if (end > field.text.length || !field.text.subSequence(start, end).toString().equals(query, ignoreCase = true)) {
            finds++
            return
        }
        field.edit { replace(start, end, replacement) }
        resumeAt = start + replacement.length
        finds++
    }

    fun replaceAll() {
        if (query.isEmpty()) return
        val text = field.text.toString()
        val count = TextFiles.find(text, query, max = Int.MAX_VALUE).size
        if (count == 0) return
        val changed = text.replace(query, replacement, ignoreCase = true)
        // One edit, so one Undo brings everything back.
        field.edit { replace(0, length, changed) }
        finds++
        scope.launch { snackbar.showSnackbar(if (count == 1) "Replaced 1 match" else "Replaced $count matches") }
    }

    fun save(then: () -> Unit = {}) {
        val doc = document ?: return
        if (saving) return
        val text = field.text.toString()
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = TextFiles.encode(text, doc)
                    // On the phone's own storage the new text takes the old one's place only once it is all written.
                    // Behind the helper or on a server it is written in place, so owner and rights stay as they were.
                    if (app.strata.ops.Operations.fs.needsCopyToOpen(path)) fs.openOutput(path).use { it.write(bytes) } else fs.writeWhole(path, bytes)
                }
                saved = text
                formatChanged = false
                then()
                snackbar.showSnackbar("Saved $name")
            } catch (e: UnencodableTextException) {
                cantStore = e
            } catch (e: Exception) {
                snackbar.showSnackbar("Couldn't save $name: ${e.message ?: "unknown reason"}")
            } finally {
                saving = false
            }
        }
    }

    val close: () -> Unit = {
        if (dirty) {
            confirmClose = true
        } else {
            onBack()
        }
    }
    // Back asks first about unsaved words, and closes the search; only when it really leaves does the screen follow the finger.
    BackHandler(finding || dirty) { if (finding) finding = false else close() }
    LeaveSwipe(enabled = !finding && !dirty) { close() }

    val ready = document != null && !looksBinary && problem == null
    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = close) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = {
                        Column {
                            Text(barTitle(if (dirty) "$name *" else name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            document?.let { doc ->
                                Text(
                                    "${if (lineCount == 1) "1 line" else "$lineCount lines"}  ·  ${doc.encodingLabel}  ·  ${doc.lineEndLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.barMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    actions = {
                        if (ready) {
                            // Undo, redo and save come in once there is something for them to do; until then the
                            // file's name has the room, rather than three greyed buttons.
                            if (field.undoState.canUndo || field.undoState.canRedo) {
                                IconButton(onClick = { field.undoState.undo() }, enabled = field.undoState.canUndo) {
                                    PackIcon(IconRole.UNDO, Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                                }
                                IconButton(onClick = { field.undoState.redo() }, enabled = field.undoState.canRedo) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                                }
                            }
                            if (dirty || saving) {
                                IconButton(onClick = { save() }, enabled = dirty && !saving) { PackIcon(IconRole.SAVE, Icons.Filled.Save, contentDescription = "Save") }
                            }
                            IconButton(onClick = { menu = true }) { PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Find") },
                                    leadingIcon = { PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = null) },
                                    onClick = { menu = false; finding = true; replacing = false },
                                )
                                DropdownMenuItem(text = { Text("Replace") }, onClick = { menu = false; finding = true; replacing = true })
                                DropdownMenuItem(text = { Text("Go to line") }, onClick = { menu = false; goToLine = true })
                                DropdownMenuItem(text = { Text("Encoding") }, onClick = { menu = false; askFormat = true })
                                DropdownMenuItem(text = { Text(if (wrap) "No wrap" else "Wrap lines") }, onClick = { menu = false; wrap = !wrap })
                                if (codeKind != CodeKind.NONE) {
                                    DropdownMenuItem(
                                        text = { Text(if (codeColours) "No colours" else "Colour code") },
                                        onClick = { menu = false; codeColours = !codeColours },
                                    )
                                }
                                if (onShowAs != null) {
                                    // Unsaved changes are not in the file the other view reads, so they are saved or kept here first.
                                    DropdownMenuItem(text = { Text(onShowAs.first) }, enabled = !dirty, onClick = { menu = false; onShowAs.second() })
                                }
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("Larger text") }, enabled = fontSize < 28, onClick = { fontSize += 2 })
                                DropdownMenuItem(text = { Text("Smaller text") }, enabled = fontSize > 8, onClick = { fontSize -= 2 })
                                HorizontalDivider()
                                // The file as it was last saved; unsaved changes are not in it.
                                DropdownMenuItem(text = { Text("Print") }, enabled = !dirty, onClick = {
                                    menu = false
                                    scope.launch {
                                        val said = runCatching { localCopy(context, path) }.fold({ Printing.print(context, it, name.substringBeforeLast('.') + ".txt") }, { it.message ?: "Couldn't print" })
                                        if (said != null) android.widget.Toast.makeText(context, said, android.widget.Toast.LENGTH_LONG).show()
                                    }
                                })
                                DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenElsewhere() })
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                when {
                    problem != null -> Notice(problem.orEmpty(), "Open with another app", onOpenElsewhere)
                    document == null -> Notice("Opening $name…", null) {}
                    looksBinary -> Notice(
                        "$name doesn't look like a text file. Opening it as text will show nonsense, and saving it could break it.",
                        "Open as text anyway",
                    ) {
                        looksBinary = false
                        document?.let { show(it) }
                    }
                    else -> {
                        if (finding) {
                            FindBar(
                                query = query,
                                position = if (matches.isEmpty()) "No matches".takeIf { query.isNotEmpty() }.orEmpty() else "${matchIndex + 1} of ${matches.size}",
                                onQuery = { query = it },
                                onNext = { jump(matchIndex + 1) },
                                onPrevious = { jump(matchIndex - 1) },
                                onClose = { finding = false },
                                replacement = replacement.takeIf { replacing },
                                onReplacement = { replacement = it },
                                onReplace = { replaceOne() },
                                onReplaceAll = { replaceAll() },
                                canReplace = matches.isNotEmpty(),
                            )
                        }
                        val style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.45f).sp,
                            color = colors.text,
                        )
                        val vertical = rememberScrollState()
                        val darkPage = colors.background.luminance() < 0.5f
                        val colouring = remember(codeKind, codeColours, colors) {
                            if (codeColours && codeKind != CodeKind.NONE) CodeColouring(codeKind, (if (darkPage) CodePalette.dark else CodePalette.light).fitted(colors::words)) else null
                        }
                        Box(Modifier.weight(1f)) { if (wrap) {
                            BasicTextField(
                                state = field,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                                textStyle = style,
                                cursorBrush = SolidColor(colors.accent),
                                lineLimits = TextFieldLineLimits.MultiLine(),
                                scrollState = vertical,
                                outputTransformation = colouring,
                            )
                        } else {
                            Row(Modifier.fillMaxSize()) {
                                // Line numbers scroll with the text: both use the same scroll position.
                                val numbers = remember(lineCount) { (1..lineCount).joinToString("\n") }
                                Text(
                                    numbers,
                                    style = style.copy(color = colors.textSecondary, textAlign = TextAlign.End),
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .background(colors.card.copy(alpha = 0.6f))
                                        .verticalScroll(vertical, enabled = false)
                                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                                        .unspoken(),
                                )
                                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                                    val room = maxWidth
                                    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                                        BasicTextField(
                                            state = field,
                                            modifier = Modifier.fillMaxHeight().defaultMinSize(minWidth = room).padding(horizontal = 8.dp, vertical = 8.dp),
                                            textStyle = style,
                                            cursorBrush = SolidColor(colors.accent),
                                            lineLimits = TextFieldLineLimits.MultiLine(),
                                            scrollState = vertical,
                                            outputTransformation = colouring,
                                        )
                                    }
                                }
                            }
                        } }
                        if (androidx.compose.foundation.layout.WindowInsets.isImeVisible) KeyBar(field)
                    }
                }
            }
        }
    }

    if (goToLine) {
        var typed by remember { mutableStateOf("") }
        MovingDialog(
            onDismissRequest = { goToLine = false },
            title = { Text("Go to line") },
            text = {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { text -> typed = text.filter { it.isDigit() }.take(7) },
                    label = { Text("1 to $lineCount") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val line = typed.toIntOrNull()?.coerceIn(1, lineCount) ?: 1
                        val at = TextFiles.lineStart(field.text.toString(), line)
                        field.edit { selection = TextRange(at) }
                        goToLine = false
                    },
                    enabled = typed.isNotEmpty(),
                ) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { goToLine = false }) { Text("Cancel") } },
        )
    }

    cantStore?.let { e ->
        MovingDialog(
            onDismissRequest = { cantStore = null },
            title = { Text("Not saved") },
            text = { Text("${e.message}. Saving in this encoding would lose it. UTF-8 can store every character; most apps read it.") },
            confirmButton = {
                TextButton(onClick = {
                    cantStore = null
                    document = document?.copy(charset = Charsets.UTF_8, bom = false)
                    formatChanged = true
                    save()
                }) { Text("Save as UTF-8") }
            },
            dismissButton = { TextButton(onClick = { cantStore = null }) { Text("Keep editing") } },
        )
    }

    if (askFormat) document?.let { doc ->
        MovingDialog(
            onDismissRequest = { askFormat = false },
            title = { Text("Encoding") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Save in", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                    for ((label, charset, bom) in TextFiles.encodings) {
                        val chosen = doc.charset == charset && doc.bom == bom
                        Row(
                            Modifier.fillMaxWidth().picks(chosen) {
                                document = doc.copy(charset = charset, bom = bom)
                                formatChanged = true
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = chosen, onClick = null, modifier = Modifier.padding(12.dp))
                            Text(label)
                        }
                    }
                    Text("Line ends", style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 12.dp))
                    for ((label, end) in listOf("Unix and Android (LF)" to "\n", "Windows (CR LF)" to "\r\n")) {
                        Row(
                            Modifier.fillMaxWidth().picks(doc.lineEnd == end) { document = doc.copy(lineEnd = end); formatChanged = true },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = doc.lineEnd == end, onClick = null, modifier = Modifier.padding(12.dp))
                            Text(label)
                        }
                    }
                    Text("Letters look wrong?", style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        if (dirty) "Save or undo your changes first; the file is read again from its place." else "Read the file again as:",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                    if (!dirty) for ((label, name) in TextFiles.readings) {
                        Text(
                            label,
                            modifier = Modifier.fillMaxWidth().clickable {
                                askFormat = false
                                scope.launch {
                                    try {
                                        val again = withContext(Dispatchers.IO) {
                                            fs.openInput(path).use { TextFiles.decodeAs(TextFiles.readAll(it, MAX_BYTES), java.nio.charset.Charset.forName(name)) }
                                        }
                                        show(again)
                                        snackbar.showSnackbar("Read as $label")
                                    } catch (e: Exception) {
                                        snackbar.showSnackbar("Couldn't read it again: ${e.message ?: "unknown reason"}")
                                    }
                                }
                            }.padding(vertical = 10.dp, horizontal = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { askFormat = false }) { Text("Done") } },
        )
    }

    if (confirmClose) {
        MovingDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Save your changes to $name?") },
            text = { Text("If you don't save, your changes are lost.") },
            confirmButton = { TextButton(onClick = { confirmClose = false; save(then = onBack) }) { Text("Save") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmClose = false }) { Text("Keep editing") }
                    TextButton(onClick = { confirmClose = false; onBack() }) { Text("Don't save") }
                }
            },
        )
    }
}

@Composable
private fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (action != null) FilledTonalButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun FindBar(
    query: String,
    position: String,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    /** Null hides the replace row. */
    replacement: String? = null,
    onReplacement: (String) -> Unit = {},
    onReplace: () -> Unit = {},
    onReplaceAll: () -> Unit = {},
    canReplace: Boolean = false,
) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().background(colors.card).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text("Find in this file") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(position, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            IconButton(onClick = onPrevious) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match") }
            IconButton(onClick = onNext) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match") }
            IconButton(onClick = onClose) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Close find") }
        }
        if (replacement != null) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = onReplacement,
                    placeholder = { Text("Replace with") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onReplace() }),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReplace, enabled = canReplace) { Text("Replace") }
                TextButton(onClick = onReplaceAll, enabled = canReplace) { Text("All") }
            }
        }
    }
}

/** Signs that phone keyboards hide a page or two deep, and arrows for exact steps, in a row above the keyboard. */
@Composable
private fun KeyBar(field: TextFieldState) {
    val colors = LocalSkin.current.colors
    Row(Modifier.fillMaxWidth().background(colors.card).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for (key in listOf("Tab", "\u2190", "\u2192", "{", "}", "(", ")", "[", "]", "<", ">", "/", "\\", "=", "\"", "'", ";", ":", "|", "&", "#", "$", "_", "-", "*", "!")) {
            Box(
                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 48.dp).clickable {
                    field.edit {
                        when (key) {
                            "\u2190" -> selection = TextRange(if (selection.collapsed) step(asCharSequence(), selection.min, -1) else selection.min)
                            "\u2192" -> selection = TextRange(if (selection.collapsed) step(asCharSequence(), selection.max, 1) else selection.max)
                            else -> {
                                val at = selection.min
                                val text = if (key == "Tab") "\t" else key
                                replace(at, selection.max, text)
                                selection = TextRange(at + text.length)
                            }
                        }
                    }
                }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(key, fontFamily = if (key.length == 1) FontFamily.Monospace else null, color = colors.text) }
        }
    }
}

/** One sign on from [at], never landing in the middle of an emoji. */
private fun step(text: CharSequence, at: Int, by: Int): Int {
    val to = (at + by).coerceIn(0, text.length)
    return if (to in 1 until text.length && text[to].isLowSurrogate() && text[to - 1].isHighSurrogate()) to + by else to
}
