package app.strata.shell

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.skin.LocalSkin
import app.strata.tools.ToolScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One line of the terminal: what was typed, what came back, or how a command ended. */
private class Line(val text: String, val kind: Kind) {
    enum class Kind { COMMAND, OUTPUT, NOTE, ERROR }
}

/** Commands worth one tap, and what each shows. */
private val QUICK = listOf("ls -la", "pwd", "id", "df -h", "du -sh *", "getprop ro.build.version.release", "ps -A")

private const val MAX_LINES = 4000

/**
 * A simple terminal: type a command, see what it prints. It runs one command at a time with `sh`, as
 * root or shell when elevated access is on and with Strata's own rights otherwise. `cd` moves the
 * folder commands run in. Anything interactive is better in Termux, one tap away.
 */
@Composable
fun TerminalScreen(startDir: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    var dir by rememberSaveable { mutableStateOf(startDir) }
    var input by rememberSaveable { mutableStateOf("") }
    val lines = remember { mutableStateListOf<Line>() }
    var running by remember { mutableStateOf<Running?>(null) }
    val history = remember { mutableStateListOf<String>().apply { addAll(History.read(context)) } }
    val list = rememberLazyListState()
    var termuxHelp by remember { mutableStateOf(false) }
    val termuxPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Termux.openFolder(context, dir) else termuxHelp = true
    }

    DisposableEffect(Unit) { onDispose { running?.stop() } }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.lastIndex) }

    fun add(text: String, kind: Line.Kind) {
        lines.add(Line(text, kind))
        if (lines.size > MAX_LINES) lines.removeRange(0, lines.size - MAX_LINES)
    }

    fun run(command: String) {
        val typed = command.trim()
        if (typed.isEmpty() || running != null) return
        input = ""
        History.remember(context, history, typed)
        add("$ $typed", Line.Kind.COMMAND)
        if (typed == "clear") { lines.clear(); return }
        // cd is worked out by the shell itself, so it also reaches folders only root can see.
        val cd = typed == "cd" || typed.startsWith("cd ")
        val actual = if (cd) "${typed.ifEmpty { "cd" }.let { if (it == "cd") "cd /storage/emulated/0" else it }} && pwd" else typed
        scope.launch {
            val job = try {
                Shell.start(actual, dir)
            } catch (e: Exception) {
                add(e.message ?: "Couldn't run that", Line.Kind.ERROR)
                return@launch
            }
            running = job
            val printed = ArrayList<String>()
            withContext(Dispatchers.IO) {
                job.output.bufferedReader().useLines { seq ->
                    val batch = ArrayList<String>()
                    var last = System.nanoTime()
                    for (line in seq) {
                        if (cd) printed.add(line) else batch.add(line)
                        // Hand lines to the screen a few dozen times a second rather than one by one.
                        if (batch.isNotEmpty() && System.nanoTime() - last > 50_000_000) {
                            val out = ArrayList(batch); batch.clear(); last = System.nanoTime()
                            withContext(Dispatchers.Main) { out.forEach { add(it, Line.Kind.OUTPUT) } }
                        }
                    }
                    if (batch.isNotEmpty()) withContext(Dispatchers.Main) { batch.forEach { add(it, Line.Kind.OUTPUT) } }
                }
            }
            val code = job.exitCode()
            running = null
            if (cd && code == 0 && printed.isNotEmpty()) {
                dir = printed.last().trim()
            } else {
                printed.forEach { add(it, Line.Kind.OUTPUT) }
                if (code != 0) add(if (code == -1) "Stopped" else "Ended with code $code", Line.Kind.ERROR)
            }
        }
    }

    ToolScaffold(
        title = "Terminal",
        subtitle = "As ${Shell.who} · $dir",
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { ShellNav.logcat() }) { Icon(Icons.Filled.BugReport, contentDescription = "Logcat") }
            if (Termux.installed(context)) {
                IconButton(onClick = {
                    if (Termux.permitted(context)) Termux.openFolder(context, dir) else termuxPermission.launch(Termux.PERMISSION)
                }) { Icon(Icons.Filled.Terminal, contentDescription = "Open this folder in Termux") }
            }
            IconButton(onClick = {
                clipboard.setText(AnnotatedString(lines.joinToString("\n") { it.text }))
                scope.launch { snackbar.showSnackbar("Copied") }
            }, enabled = lines.isNotEmpty()) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy everything shown") }
            IconButton(onClick = { lines.clear() }, enabled = lines.isNotEmpty()) { Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear the screen") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            val screen = if (colors.isDark) Color(0xFF0D0F12) else Color(0xFF15181D)
            SelectionContainer(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).background(screen, RoundedCornerShape(14.dp))) {
                if (lines.isEmpty()) {
                    Text(
                        if (Shell.elevated) "Type a command below. It runs as ${Shell.who}, so take care: nothing asks before it changes things."
                        else "Type a command below. It runs with Strata's own rights; turn on elevated access for root or shell.",
                        color = Color(0xFF9AA4B2),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                } else {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                        itemsIndexed(lines) { _, line ->
                            Text(
                                line.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                color = when (line.kind) {
                                    Line.Kind.COMMAND -> Color(0xFF7FD4FF)
                                    Line.Kind.OUTPUT -> Color(0xFFE4E8EE)
                                    Line.Kind.NOTE -> Color(0xFF9AA4B2)
                                    Line.Kind.ERROR -> Color(0xFFFF8A80)
                                },
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (c in (history.take(6) + QUICK).distinct()) {
                    AssistChip(onClick = { input = c }, label = { Text(c, fontFamily = FontFamily.Monospace, maxLines = 1) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Command", fontFamily = FontFamily.Monospace) },
                    prefix = { Text("$ ", fontFamily = FontFamily.Monospace, color = colors.accent) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { run(input) }),
                )
                val now = running
                FilledIconButton(onClick = { if (now != null) now.stop() else run(input) }, modifier = Modifier.padding(start = 8.dp)) {
                    if (now != null) Icon(Icons.Filled.Stop, contentDescription = "Stop the command")
                    else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Run")
                }
            }
        }
    }
    if (termuxHelp) TermuxHelpDialog { termuxHelp = false }
}

/** How to let Strata send Termux commands, when Termux said no. */
@Composable
fun TermuxHelpDialog(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Let Strata use Termux") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Two steps, once:")
                Text("1. Allow \"Run commands in Termux environment\" for Strata in the phone's app settings (Strata › Permissions › Additional permissions).")
                Text("2. In Termux, run this line:")
                Text(Termux.ALLOW, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Text("For Termux to reach your files, also run termux-setup-storage there.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(Termux.ALLOW)); onDismiss() }) { Text("Copy the line") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** The last commands typed, newest first, kept between visits. */
private object History {
    private const val KEY = "history"
    private const val MAX = 30

    fun read(context: Context): List<String> =
        prefs(context).getString(KEY, "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun remember(context: Context, list: MutableList<String>, command: String) {
        list.remove(command)
        list.add(0, command)
        while (list.size > MAX) list.removeAt(list.lastIndex)
        prefs(context).edit().putString(KEY, list.joinToString("\n")).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("terminal", Context.MODE_PRIVATE)
}
