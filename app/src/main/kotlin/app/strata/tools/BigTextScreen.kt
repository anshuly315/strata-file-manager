package app.strata.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.CodeSize
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import app.strata.vfs.TextPager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lines are fetched this many at a time as they scroll into view. */
private const val BLOCK = 200

/**
 * Reads a text file of any size, such as a long log: only the lines on screen are held. Find, go to a line,
 * jump to the end, and wrap long lines or scroll them sideways. For reading; the editor is for changing.
 */
@Composable
fun BigTextScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var progress by remember(path) { mutableFloatStateOf(0f) }
    val pager by produceState<TextPager?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                TextPager.open(localFile(context, path).file, progress = { progress = it }, cancelled = { !isActive })
            } catch (e: Throwable) {
                if (isActive) problem = e.message ?: "This file can't be read"
                null
            }
        }
    }
    DisposableEffect(pager) { val opened = pager; onDispose { opened?.close() } }

    // A few blocks of lines around what is showing; the rest is read again when scrolled back to.
    val blocks = remember(pager) { object : LinkedHashMap<Int, List<String>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<String>>?) = size > 12
    } }
    var loaded by remember(pager) { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    var wrap by remember { mutableStateOf(true) }
    var dialog by remember { mutableStateOf(false) }
    var found by remember { mutableIntStateOf(-1) }
    var note by remember { mutableStateOf<String?>(null) }
    val sideways = rememberScrollState()
    val p = pager

    ViewerScaffold(
        title = Paths.name(path),
        news = note != null,
        subtitle = note ?: p?.let { "Line $current of ${it.lineCount}" },
        onBack = onBack,
        actions = {
            if (p != null) {
                IconButton(onClick = { dialog = true }) { Icon(Icons.Filled.Search, contentDescription = "Find or go to a line") }
                IconButton(onClick = { wrap = !wrap }) { Icon(Icons.AutoMirrored.Filled.WrapText, contentDescription = if (wrap) "Don't wrap lines" else "Wrap lines") }
                IconButton(onClick = { scope.launch { list.scrollToItem((p.lineCount - 1).coerceAtLeast(0)) } }) {
                    Icon(Icons.Filled.VerticalAlignBottom, contentDescription = "Go to the end")
                }
            }
        },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            p == null -> ToolMessage("Counting lines… ${(progress * 100).toInt()}%")
            p.lineCount == 0 -> ToolMessage("This file is empty.")
            else -> LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                items(p.lineCount, key = { it }) { index ->
                    val block = index / BLOCK
                    @Suppress("UNUSED_EXPRESSION") loaded
                    val line by produceState(blocks[block]?.getOrNull(index % BLOCK), p, index) {
                        if (value == null) {
                            val lines = blocks[block] ?: withContext(Dispatchers.IO) { p.lines(block * BLOCK, BLOCK) }.also { blocks[block] = it; loaded++ }
                            value = lines.getOrNull(index % BLOCK) ?: ""
                        }
                    }
                    Row(Modifier.fillMaxWidth().then(if (wrap) Modifier else Modifier.horizontalScroll(sideways))) {
                        Text(
                            "${index + 1}", fontFamily = FontFamily.Monospace, fontSize = CodeSize.NUMBER,
                            color = if (index == found) colors.accent else colors.textSecondary,
                            modifier = Modifier.width(60.dp).padding(start = 6.dp, top = 2.dp),
                        )
                        Text(line ?: "", fontFamily = FontFamily.Monospace, fontSize = CodeSize.TEXT, softWrap = wrap, modifier = Modifier.padding(end = 8.dp))
                    }
                }
            }
        }
    }

    if (dialog && p != null) {
        var text by remember { mutableStateOf("") }
        var searching by remember { mutableStateOf(false) }
        val lineNumber = text.toIntOrNull()?.takeIf { it in 1..p.lineCount }
        MovingDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Find, or go to a line") },
            text = {
                androidx.compose.foundation.layout.Column {
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Words to find, or a line number") }, keyboardOptions = KeyboardOptions.Default)
                    if (searching) Text("Looking…", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotEmpty() && !searching, onClick = {
                    searching = true
                    scope.launch {
                        // From the line after the last hit, or after the top of the screen.
                        val from = if (found >= list.firstVisibleItemIndex) found + 1 else list.firstVisibleItemIndex
                        val hit = withContext(Dispatchers.IO) { p.find(text, from) }
                        searching = false
                        dialog = false
                        if (hit >= 0) { found = hit; note = null; list.scrollToItem(hit) } else note = "\"$text\" isn't found after line ${from + 1}"
                    }
                }) { Text("Find next") }
            },
            dismissButton = {
                Row {
                    TextButton(enabled = lineNumber != null, onClick = { dialog = false; note = null; scope.launch { list.scrollToItem(lineNumber!! - 1) } }) { Text("Go to line") }
                    TextButton(onClick = { dialog = false }) { Text("Cancel") }
                }
            },
        )
    }
}
