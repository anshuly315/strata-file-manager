package app.strata.shell

import app.strata.feel.ChoiceChip
import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.strata.skin.CodeSize
import app.strata.skin.LocalSkin
import app.strata.tools.ToolScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One logcat message, split into its parts. */
private class LogLine(val raw: String, val time: String, val level: Char, val tag: String, val message: String)

private val THREADTIME = Regex("""^\d\d-\d\d (\d\d:\d\d:\d\d)\.\d+\s+\d+\s+\d+ ([VDIWEFA]) (.*?)\s*: ?(.*)$""")

private fun parse(raw: String): LogLine {
    val m = THREADTIME.find(raw) ?: return LogLine(raw, "", ' ', "", raw)
    return LogLine(raw, m.groupValues[1], m.groupValues[2][0], m.groupValues[3], m.groupValues[4])
}

private const val KEEP = 6000
private val LEVELS = "VDIWEF"

private fun levelColour(level: Char, dark: Boolean): Color = when (level) {
    'V' -> if (dark) Color(0xFF9AA4B2) else Color(0xFF6B7280)
    'D' -> if (dark) Color(0xFF7FB6FF) else Color(0xFF1D5FD1)
    'I' -> if (dark) Color(0xFF7FD99A) else Color(0xFF15803D)
    'W' -> if (dark) Color(0xFFFFC56B) else Color(0xFFB45309)
    'E' -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
    'F', 'A' -> if (dark) Color(0xFFE5A1FF) else Color(0xFF8E24AA)
    else -> Color.Unspecified
}

/**
 * The phone's log as it is written: coloured by level, filtered by level and words, paused to read,
 * saved to Downloads. Android only shows an app its own messages, so the whole phone's log needs
 * elevated access (root or shell).
 */
@Composable
fun LogcatScreen(onBack: () -> Unit) {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val lines = remember { mutableStateListOf<LogLine>() }
    var paused by remember { mutableStateOf(false) }
    var least by remember { mutableStateOf('V') }
    var words by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<Running?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    // Lines that come while paused wait here and join the list on Resume.
    val held = remember { ArrayList<LogLine>() }
    // Counts deliveries, so the filtered list updates even once the kept lines are at their limit.
    var arrived by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val job = try {
            Shell.start("logcat -v threadtime -T 400", "/")
        } catch (e: Exception) {
            failed = e.message; return@LaunchedEffect
        }
        running = job
        withContext(Dispatchers.IO) {
            job.output.bufferedReader().use { reader ->
                val batch = ArrayList<LogLine>()
                var last = System.nanoTime()
                while (isActive) {
                    val raw = reader.readLine() ?: break
                    batch.add(parse(raw))
                    // Lines are shown in batches, but a batch never waits once nothing more is coming:
                    // on a quiet log the newest line would otherwise sit unseen until the next one.
                    if (!reader.ready() || System.nanoTime() - last > 120_000_000) {
                        val out = ArrayList(batch); batch.clear(); last = System.nanoTime()
                        withContext(Dispatchers.Main) {
                            if (paused) held.addAll(out) else lines.addAll(out)
                            if (lines.size > KEEP) lines.removeRange(0, lines.size - KEEP)
                            arrived++
                        }
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { running?.stop() } }

    val shown = remember(arrived, lines.size, least, words) {
        val min = LEVELS.indexOf(least).coerceAtLeast(0)
        val needle = words.trim()
        lines.filter { l ->
            (l.level == ' ' || LEVELS.indexOf(l.level).coerceAtLeast(0) >= min) &&
                (needle.isEmpty() || l.tag.contains(needle, true) || l.message.contains(needle, true))
        }
    }
    LaunchedEffect(shown.size, paused) { if (!paused && shown.isNotEmpty()) list.scrollToItem(shown.lastIndex) }

    ToolScaffold(
        title = "Logcat",
        subtitle = if (Shell.elevated) "The whole phone · as ${Shell.who}" else "Strata's own messages only · elevated access shows the whole phone",
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = {
                paused = !paused
                if (!paused) { lines.addAll(held); held.clear(); arrived++ }
            }) {
                if (paused) Icon(Icons.Filled.PlayArrow, contentDescription = "Resume") else Icon(Icons.Filled.Pause, contentDescription = "Pause")
            }
            IconButton(onClick = {
                lines.clear(); held.clear()
                scope.launch { runCatching { Shell.start("logcat -c", "/").exitCode() } }
            }) { Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear the log") }
            IconButton(onClick = {
                val text = shown.joinToString("\n") { it.raw }
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                            val file = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "logcat-$stamp.txt")
                            file.writeText(text)
                            file.name
                        }
                    }
                    snackbar.showSnackbar(saved.fold({ "Saved ${shown.size} lines as Download/$it" }, { "Couldn't save: ${it.message}" }))
                }
            }, enabled = shown.isNotEmpty()) { Icon(Icons.Filled.Save, contentDescription = "Save what is shown to Downloads") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = words,
                onValueChange = { words = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Tag or words") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((level, name) in listOf('V' to "All", 'D' to "Debug", 'I' to "Info", 'W' to "Warnings", 'E' to "Errors")) {
                    ChoiceChip(selected = least == level, onClick = { least = level }, label = { Text(name) })
                }
                Text(
                    if (paused) "Paused · ${held.size} waiting" else "${shown.size} lines",
                    color = colors.textSecondary,
                    fontSize = CodeSize.SMALL,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            HorizontalDivider(color = colors.line)
            val message = failed
            if (message != null) {
                Text(message, color = colors.error, modifier = Modifier.padding(16.dp))
            } else {
                SelectionContainer(Modifier.weight(1f)) {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                        items(shown) { l ->
                            val tint = remember(l.level, colors) { colors.words(levelColour(l.level, colors.isDark)) }
                            Text(
                                buildAnnotatedString {
                                    if (l.time.isNotEmpty()) withStyle(SpanStyle(color = colors.textSecondary)) { append("${l.time} ") }
                                    if (l.level != ' ') withStyle(SpanStyle(color = tint, fontWeight = FontWeight.Bold)) { append("${l.level} ") }
                                    if (l.tag.isNotEmpty()) withStyle(SpanStyle(color = tint, fontWeight = FontWeight.SemiBold)) { append("${l.tag}: ") }
                                    withStyle(SpanStyle(color = if (l.level == 'E' || l.level == 'F') tint else colors.text)) { append(l.message) }
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = CodeSize.LOG,
                                lineHeight = CodeSize.LOG_LINE,
                                modifier = Modifier.padding(vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
