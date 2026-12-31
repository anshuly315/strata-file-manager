package app.strata.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.net.Net
import app.strata.net.SshShell
import app.strata.net.TermScreen
import app.strata.skin.Corner
import app.strata.skin.LocalSkin
import app.strata.tools.ToolScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val PAPER = Color(0xFF000000 or TermScreen.PAPER.toLong())
private val INK = Color(0xFF000000 or TermScreen.PAPER_TEXT.toLong())

/** Stands in the hidden text field, so that the keyboard's delete key always has something to delete. */
private val STAND_IN = "\u200B".repeat(300)

private fun TermScreen.Line.styled(cursor: Int?): AnnotatedString {
    val shown = if (cursor != null && text.length <= cursor) text.padEnd(cursor + 1) else text
    return AnnotatedString.Builder(shown).apply {
        for (s in spans) addStyle(
            SpanStyle(
                color = s.fore?.let { Color(0xFF000000 or it.toLong()) } ?: Color.Unspecified,
                background = s.back?.let { Color(0xFF000000 or it.toLong()) } ?: Color.Unspecified,
                fontWeight = if (s.bold) FontWeight.Bold else null,
                textDecoration = if (s.underline) TextDecoration.Underline else null,
            ),
            s.from, s.to,
        )
        if (cursor != null) addStyle(SpanStyle(color = PAPER, background = Color(0xFF7FD4FF)), cursor, cursor + 1)
    }.toAnnotatedString()
}

/** A command line on the saved SSH server [id]: colours, full-screen programs such as nano and top, and the keys a phone lacks. */
@Composable
fun SshScreen(id: String, onBack: () -> Unit) {
    val colors = LocalSkin.current.colors
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val config = remember(id) { Net.store.data.value.connections.firstOrNull { it.id == id } }
    var size by rememberSaveable { mutableFloatStateOf(12f) }
    var attempt by remember { mutableIntStateOf(0) }
    val news = remember { Channel<Unit>(Channel.CONFLATED) }
    val shell = remember(id, attempt) {
        config?.let { c -> SshShell(c, 80, 24, onHostKey = { Net.store.setHostKey(c.id, it) }, onChange = { news.trySend(Unit) }) }
    }
    var view by remember { mutableStateOf(TermScreen.View(emptyList(), 0, 0, false)) }
    var ended by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var ctrl by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }

    DisposableEffect(shell) {
        shell?.start()
        onDispose { shell?.close() }
    }
    LaunchedEffect(shell) {
        val s = shell ?: return@LaunchedEffect
        for (x in news) {
            val follow = !list.canScrollForward
            view = withContext(Dispatchers.Default) { s.screen.snapshot() }
            ready = s.ready
            ended = s.ended
            if (follow && view.lines.isNotEmpty()) list.scrollToItem(view.lines.lastIndex)
            // A program that prints without pause is drawn some thirty times a second.
            delay(30)
        }
    }
    LaunchedEffect(ready) { if (ready) { runCatching { focus.requestFocus() }; keyboard?.show() } }

    /** Sends what was typed, with Ctrl or Alt from the bar below applied to it once. */
    fun type(text: String) {
        var out = text
        if (ctrl && text.length == 1) {
            val c = text[0].uppercaseChar()
            out = when (c) { in '@'..'_' -> (c.code and 0x1F).toChar().toString(); ' ' -> "\u0000"; '?' -> "\u007F"; else -> text }
        }
        if (alt) out = "\u001B$out"
        ctrl = false
        alt = false
        shell?.send(out)
    }
    fun arrow(c: Char) = shell?.let { it.send((if (it.screen.arrowsForProgram) "\u001BO" else "\u001B[") + c) }

    ToolScaffold(
        title = config?.name ?: "Command line",
        subtitle = when {
            config == null -> "This server is no longer saved"
            ended != null -> "Ended"
            ready -> shell?.screen?.title?.ifEmpty { null } ?: "${config.user}@${config.host}"
            else -> "Connecting to ${config.host}…"
        },
        onBack = onBack,
        actions = {
            IconButton(onClick = { size = (size - 1f).coerceAtLeast(7f) }) { Icon(Icons.Filled.TextDecrease, contentDescription = "Smaller letters") }
            IconButton(onClick = { size = (size + 1f).coerceAtMost(24f) }) { Icon(Icons.Filled.TextIncrease, contentDescription = "Larger letters") }
            IconButton(enabled = ready, onClick = {
                clipboard.getText()?.text?.let { t ->
                    val plain = t.replace("\r\n", "\r").replace('\n', '\r')
                    // Told that it is pasted, a shell waits for Enter instead of running each line.
                    shell?.send(if (shell.screen.bracketPaste) "\u001B[200~" + plain.replace("\u001B", "") + "\u001B[201~" else plain)
                }
            }) { Icon(Icons.Filled.ContentPaste, contentDescription = "Paste") }
            IconButton(enabled = view.lines.isNotEmpty(), onClick = { clipboard.setText(AnnotatedString(view.lines.joinToString("\n") { it.text.trimEnd() }.trimEnd())) }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy everything shown")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = size.sp, lineHeight = (size * 1.3f).sp, color = INK)
            val measurer = rememberTextMeasurer()
            val letter = remember(size) { measurer.measure("M".repeat(20), style).size.let { it.width / 20f to it.height } }
            var room by remember { mutableStateOf(IntSize.Zero) }
            LaunchedEffect(room, letter, shell) {
                if (room.width == 0) return@LaunchedEffect
                // The keyboard sliding in changes the size many times; only where it comes to rest matters.
                delay(120)
                shell?.resize((room.width / letter.first).toInt().coerceIn(20, 400), (room.height / letter.second).coerceIn(4, 200))
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp).clip(Corner.ROW.shape).background(PAPER).padding(6.dp)
                    .onSizeChanged { room = it }
                    .pointerInput(Unit) { detectTapGestures { runCatching { focus.requestFocus() }; keyboard?.show() } },
            ) {
                SelectionContainer {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                        items(view.lines.size) { i ->
                            val cursor = if (view.cursor && ready && i == view.row) view.col else null
                            val line = view.lines[i]
                            Text(remember(line, cursor) { line.styled(cursor) }, style = style, softWrap = false, maxLines = 1)
                        }
                    }
                }
                // What the keyboard believes it has written. Only what changed since its last word goes out; the field is
                // emptied in a pause, never between two quick letters, or the first would count twice.
                var field by remember { mutableStateOf(TextFieldValue(STAND_IN, TextRange(STAND_IN.length))) }
                LaunchedEffect(field.text) {
                    if (field.text == STAND_IN) return@LaunchedEffect
                    delay(1500)
                    field = TextFieldValue(STAND_IN, TextRange(STAND_IN.length))
                }
                if (ready) BasicTextField(
                    value = field,
                    onValueChange = { v ->
                        val old = field.text
                        // Always at the end, so nothing is ever put in the middle.
                        field = v.copy(selection = TextRange(v.text.length))
                        val same = old.commonPrefixWith(v.text).length
                        repeat(old.length - same) { type("\u007F") }
                        v.text.substring(same).replace("\u200B", "").replace('\n', '\r').let { if (it.isNotEmpty()) type(it) }
                    },
                    // A password field is the one kind keyboards don't correct, guess at or remember.
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    modifier = Modifier.size(1.dp).alpha(0f).focusRequester(focus).onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.Enter, Key.NumPadEnter -> type("\r")
                            Key.Backspace -> type("\u007F")
                            Key.Tab -> type("\t")
                            Key.Escape -> type("\u001B")
                            Key.DirectionUp -> arrow('A')
                            Key.DirectionDown -> arrow('B')
                            Key.DirectionRight -> arrow('C')
                            Key.DirectionLeft -> arrow('D')
                            Key.MoveHome -> arrow('H')
                            Key.MoveEnd -> arrow('F')
                            Key.PageUp -> shell?.send("\u001B[5~")
                            Key.PageDown -> shell?.send("\u001B[6~")
                            Key.Delete -> shell?.send("\u001B[3~")
                            else -> {
                                val held = e.isCtrlPressed || e.isAltPressed
                                val c = e.key.nativeKeyCode.let { k -> if (k in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z) 'a' + (k - android.view.KeyEvent.KEYCODE_A) else null }
                                if (!held || c == null) return@onPreviewKeyEvent false
                                if (e.isCtrlPressed) ctrl = true else alt = true
                                type(c.toString())
                            }
                        }
                        true
                    },
                )
            }
            val why = ended
            if (why != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(why, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.weight(1f).padding(top = 12.dp))
                    TextButton(onClick = { ended = null; ready = false; attempt++ }) { Text("Connect again") }
                }
            } else Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                @Composable
                fun key(label: String, on: Boolean? = null, spoken: String = label, press: () -> Unit) = Text(
                    label, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge,
                    color = if (on == true) colors.onAccent else colors.text, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(Corner.SMALL.shape).background(if (on == true) colors.accent else colors.card).clickable(role = Role.Button, onClick = press)
                        // Ctrl and Alt wait for the next key, which has to be heard as well as seen.
                        .semantics { contentDescription = spoken; if (on != null) stateDescription = if (on) "held" else "not held" }
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 12.dp).wrapContentHeight(),
                )
                key("Esc") { type("\u001B") }
                key("Tab") { type("\t") }
                key("Ctrl", ctrl) { ctrl = !ctrl }
                key("Alt", alt) { alt = !alt }
                key("↑", spoken = "Up") { arrow('A') }
                key("↓", spoken = "Down") { arrow('B') }
                key("←", spoken = "Left") { arrow('D') }
                key("→", spoken = "Right") { arrow('C') }
                key("^C", spoken = "Control C, stop") { shell?.send("\u0003") }
                key("^D", spoken = "Control D, end") { shell?.send("\u0004") }
                for (c in listOf("/", "-", "|", "~", "&", "*")) key(c) { type(c) }
                key("Home") { arrow('H') }
                key("End") { arrow('F') }
                key("PgUp") { shell?.send("\u001B[5~") }
                key("PgDn") { shell?.send("\u001B[6~") }
            }
        }
    }
}
