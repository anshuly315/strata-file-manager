package app.strata.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.CodeSize
import app.strata.skin.LocalSkin
import app.strata.vfs.HexDocument
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Any file as bytes: where each is, its value in hex and as a letter. Tap a byte to see what it means as
 * numbers and to change it. Changes stay beside the file until Save and can be undone until then. Bytes are
 * changed in place; the file keeps its length. Only the part on screen is read, so size doesn't matter.
 */
/** How many bytes stand in a row [width] wide beside their letters: sixteen, eight, four or two. All in dp. */
internal fun bytesPerRow(width: Float, byte: Float, letter: Float): Int =
    listOf(16, 8, 4).firstOrNull { it * (byte + letter) <= width } ?: 2

@Composable
fun HexScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var readOnlyWhy by remember(path) { mutableStateOf<String?>(null) }
    val doc by produceState<HexDocument?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                val local = localFile(context, path)
                // A fetched copy is for looking only: saving it would change the copy, not the real file.
                if (local.fetched) readOnlyWhy = "This is a copy fetched for viewing, so it can't be changed here."
                HexDocument(local.file, writable = !local.fetched).also {
                    if (!local.fetched && !it.canWrite) readOnlyWhy = "This file can't be written to, so it is shown for reading only."
                }
            } catch (e: Throwable) {
                problem = e.message ?: "This file can't be opened"
                null
            }
        }
    }
    DisposableEffect(doc) { val opened = doc; onDispose { opened?.close() } }

    // Bumped after every change, so rows read their bytes again.
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableLongStateOf(-1L) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val d = doc
    val modified = remember(version, d) { d?.isModified == true }

    BackHandler(enabled = modified) { dialog = "leave" }

    ViewerScaffold(
        title = Paths.name(path),
        subtitle = d?.let { "${it.size} bytes" + if (modified) "  ·  changed" else "" },
        onBack = { if (modified) dialog = "leave" else onBack() },
        actions = {
            if (d != null) {
                IconButton(onClick = { dialog = "find" }) { Icon(Icons.Filled.Search, contentDescription = "Find or go to") }
                if (d.canWrite) {
                    IconButton(enabled = remember(version) { d.canUndo }, onClick = { d.undo().let { if (it >= 0) selected = it }; version++ }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(enabled = remember(version) { d.canRedo }, onClick = { d.redo().let { if (it >= 0) selected = it }; version++ }) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(enabled = modified, onClick = {
                        scope.launch {
                            note = try { withContext(Dispatchers.IO) { d.save() }; "Saved" } catch (e: Exception) { "Couldn't save: ${e.message}" }
                            version++
                        }
                    }) { Icon(Icons.Filled.Save, contentDescription = "Save") }
                }
            }
        },
        bottomBar = {
            if (d != null && selected in 0 until d.size) {
                val at = selected
                val here = remember(at, version) { d.read(at, 8) }
                Surface(color = colors.card, contentColor = colors.text) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("At ${"%08X".format(at)} ($at)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            if (d.canWrite) TextButton(onClick = { dialog = "edit" }) { Text("Change") }
                        }
                        for ((label, value) in HexDocument.inspect(here)) {
                            Row {
                                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.width((64 * LocalDensity.current.fontScale).dp))
                                Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            } else if (readOnlyWhy != null || note != null) {
                Surface(color = colors.card, contentColor = colors.textSecondary) {
                    Text(note ?: readOnlyWhy!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp))
                }
            }
        },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            d == null -> ToolMessage("Opening…")
            d.size == 0L -> ToolMessage("This file is empty.")
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                // Measured with the letters as large as they are now, so nothing prints over its neighbour at the largest text.
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val around = LocalTextStyle.current
                val (offsetWidth, letterWidth, byteWidth) = remember(density, around) {
                    val fixed = around.copy(fontFamily = FontFamily.Monospace)
                    fun wide(text: String, size: TextUnit) = with(density) { measurer.measure(text, fixed.copy(fontSize = size)).size.width.toDp().value }
                    Triple(wide("00000000", CodeSize.SMALL) + 10f, wide("00000000", CodeSize.SMALL) / 8f, wide("00", CodeSize.BYTE) + 6f)
                }
                val perRow = bytesPerRow(maxWidth.value - 16f - offsetWidth - 6f, byteWidth, letterWidth)
                val rows = ((d.size + perRow - 1) / perRow).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                    items(rows, key = { it }) { row ->
                        val offset = row.toLong() * perRow
                        val bytes = remember(row, perRow, version) { d.read(offset, perRow) }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("%08X".format(offset), fontFamily = FontFamily.Monospace, fontSize = CodeSize.SMALL, color = colors.textSecondary, maxLines = 1, softWrap = false, modifier = Modifier.width(offsetWidth.dp))
                            // Every byte has the same share of the row, so a short last row stays in line with the others.
                            Row(Modifier.weight(1f)) {
                                for (i in 0 until perRow) {
                                    val at = offset + i
                                    val b = bytes.getOrNull(i)
                                    Text(
                                        if (b == null) "  " else "%02X".format(b.toInt() and 0xFF),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = CodeSize.BYTE,
                                        fontWeight = if (b != null && d.isChanged(at)) FontWeight.Bold else FontWeight.Normal,
                                        color = if (b != null && d.isChanged(at)) colors.error else colors.text,
                                        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .background(if (at == selected) colors.accent.copy(alpha = 0.3f) else androidx.compose.ui.graphics.Color.Transparent)
                                            .clickable(enabled = b != null) { selected = at; note = null }
                                            .padding(vertical = 10.dp),
                                    )
                                }
                            }
                            Text(
                                bytes.joinToString("") { val c = it.toInt() and 0xFF; if (c in 32..126) c.toChar().toString() else "·" },
                                fontFamily = FontFamily.Monospace, fontSize = CodeSize.SMALL, color = colors.textSecondary, maxLines = 1, softWrap = false,
                                modifier = Modifier.padding(start = 6.dp).width((letterWidth * perRow + 1f).dp),
                            )
                        }
                    }
                }
                // Keep the perRow the dialogs jump by in step with what is shown.
                HexDialogs(d, dialog, selected, perRow, onDone = { dialog = null },
                    onJump = { at -> selected = at; scope.launch { list.scrollToItem((at / perRow).toInt()) } },
                    onChanged = { version++ }, onNote = { note = it }, onLeave = onBack)
            }
        }
    }
}

@Composable
private fun HexDialogs(
    d: HexDocument, dialog: String?, selected: Long, perRow: Int,
    onDone: () -> Unit, onJump: (Long) -> Unit, onChanged: () -> Unit, onNote: (String) -> Unit, onLeave: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (dialog) {
        "edit" -> {
            var text by remember { mutableStateOf("") }
            val bytes = HexDocument.parseHex(text)
            MovingDialog(
                onDismissRequest = onDone,
                title = { Text("Change bytes from ${"%X".format(selected)}") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it }, singleLine = true, label = { Text("New bytes in hex, such as 4F 6B") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                        )
                        Text(
                            "They take the place of the bytes there now. The file keeps its length.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(enabled = bytes != null && selected + bytes.size <= d.size, onClick = {
                        bytes!!.forEachIndexed { i, b -> d.write(selected + i, b) }
                        onChanged(); onDone()
                    }) { Text("Change") }
                },
                dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
            )
        }
        "find" -> {
            var text by remember { mutableStateOf("") }
            var asHex by remember { mutableStateOf(false) }
            var searching by remember { mutableStateOf(false) }
            val needle = if (asHex) HexDocument.parseHex(text) else text.takeIf { it.isNotEmpty() }?.toByteArray()
            val offset = text.trim().removePrefix("0x").toLongOrNull(16)?.takeIf { it in 0 until d.size }
            MovingDialog(
                onDismissRequest = onDone,
                title = { Text("Find, or go to a place") },
                text = {
                    Column {
                        OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text(if (asHex) "Bytes in hex" else "Text") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { asHex = !asHex }) { Text(if (asHex) "Looking for bytes" else "Looking for text") }
                        }
                        if (searching) Text("Looking…", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = needle != null && !searching, onClick = {
                        searching = true
                        scope.launch {
                            val hit = withContext(Dispatchers.IO) { d.find(needle!!, from = (selected + 1).coerceAtLeast(0)) }
                            searching = false
                            if (hit >= 0) { onJump(hit); onDone() } else onNote("Not found after this place").also { onDone() }
                        }
                    }) { Text("Find next") }
                },
                dismissButton = {
                    Row {
                        TextButton(enabled = offset != null, onClick = { onJump(offset!!); onDone() }) { Text("Go to offset") }
                        TextButton(onClick = onDone) { Text("Cancel") }
                    }
                },
            )
        }
        "leave" -> MovingDialog(
            onDismissRequest = onDone,
            title = { Text("Leave without saving?") },
            text = { Text("The changed bytes have not been written to the file.") },
            confirmButton = { TextButton(onClick = { onDone(); onLeave() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = onDone) { Text("Stay") } },
        )
    }
}
