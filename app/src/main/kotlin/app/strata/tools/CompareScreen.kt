package app.strata.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.strata.ops.Operations
import app.strata.skin.CodeSize
import app.strata.skin.LocalSkin
import android.text.format.Formatter
import app.strata.vfs.ArchiveCompare
import app.strata.vfs.ArchiveComparison
import app.strata.vfs.Archives
import app.strata.vfs.EntryDifference
import java.io.File
import app.strata.vfs.DiffLine
import app.strata.vfs.DiffResult
import app.strata.vfs.Paths
import app.strata.vfs.TextDiff
import app.strata.vfs.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COMPARE_BYTES = 4 * 1024 * 1024

private sealed interface Compared {
    /** Two texts, line by line. */
    class Text(val diff: DiffResult) : Compared
    /** Not text, or too big to lay side by side: only whether they are the same, and where they first differ. */
    class Bytes(val same: Boolean, val sizeA: Long, val sizeB: Long, val firstDifference: Long) : Compared
    /** Two archives, by the files inside them. */
    class Packed(val result: ArchiveComparison) : Compared
    class Problem(val why: String) : Compared
}

private fun looksLikeText(bytes: ByteArray): Boolean = bytes.take(8000).none { it == 0.toByte() }

private suspend fun compare(a: String, b: String): Compared = withContext(Dispatchers.IO) {
    val fs = Operations.fs
    try {
        val ea = fs.stat(a) ?: return@withContext Compared.Problem("${Paths.name(a)} is no longer there")
        val eb = fs.stat(b) ?: return@withContext Compared.Problem("${Paths.name(b)} is no longer there")
        if (Archives.canOpen(ea.name) && Archives.canOpen(eb.name) && !fs.needsCopyToOpen(a) && !fs.needsCopyToOpen(b)) {
            val first = ArchiveCompare.files(Archives.list(File(a)))
            val second = ArchiveCompare.files(Archives.list(File(b)))
            return@withContext Compared.Packed(ArchiveCompare.compare(first, second))
        }
        if (ea.size <= COMPARE_BYTES && eb.size <= COMPARE_BYTES) {
            val ba = fs.openInput(a).use { it.readBytes() }
            val bb = fs.openInput(b).use { it.readBytes() }
            if (looksLikeText(ba) && looksLikeText(bb)) {
                return@withContext Compared.Text(TextDiff.compare(TextFiles.decode(ba).text.lines(), TextFiles.decode(bb).text.lines()))
            }
        }
        // Byte by byte, both read in step, stopping at the first difference.
        var at = 0L
        var first = -1L
        fs.openInput(a).buffered(256 * 1024).use { ia ->
            fs.openInput(b).buffered(256 * 1024).use { ib ->
                while (true) {
                    val x = ia.read()
                    val y = ib.read()
                    if (x != y) { first = at; break }
                    if (x < 0) break
                    at++
                }
            }
        }
        Compared.Bytes(same = first < 0, sizeA = ea.size, sizeB = eb.size, firstDifference = first)
    } catch (e: app.strata.vfs.PasswordNeededException) {
        Compared.Problem("One of these archives hides its file names behind a password, so they can't be compared.")
    } catch (e: Throwable) {
        Compared.Problem(e.message ?: "These files can't be compared")
    }
}

/**
 * Two files side by side in meaning: for text, the lines taken out of the first (red) and put into the
 * second (green); for anything else, whether they are the same and where they first part ways.
 */
@Composable
fun CompareScreen(first: String, second: String, onBack: () -> Unit) {
    val colors = LocalSkin.current.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val result by produceState<Compared?>(null, first, second) { value = compare(first, second) }
    var onlyChanges by remember { mutableStateOf(false) }
    val r = result
    ViewerScaffold(
        title = "${Paths.name(first)} and ${Paths.name(second)}",
        subtitle = when (r) {
            is Compared.Text -> if (r.diff.same) "The same" else "${r.diff.removed} lines taken out  ·  ${r.diff.added} put in"
            is Compared.Bytes -> if (r.same) "The same" else "Different"
            is Compared.Packed -> if (r.result.differences.isEmpty()) "The same files inside" else "${r.result.differences.size} differ  ·  ${r.result.sameCount} the same"
            else -> null
        },
        onBack = onBack,
    ) {
        when (r) {
            null -> ToolMessage("Comparing…")
            is Compared.Problem -> ToolMessage(r.why)
            is Compared.Bytes -> ToolMessage(
                if (r.same) "These two files are the same, byte for byte (${r.sizeA} bytes)."
                else "These two files differ.\n\n${Paths.name(first)}: ${r.sizeA} bytes\n${Paths.name(second)}: ${r.sizeB} bytes\n\n" +
                    "They are the same up to byte ${r.firstDifference} (${"%X".format(r.firstDifference)} in hex)." +
                    "\n\nThey aren't text, or are too large, to show line by line.",
            )
            is Compared.Packed -> if (r.result.differences.isEmpty()) {
                ToolMessage("These two archives hold the same ${r.result.sameCount} files, by name and size. What is inside each file was not compared.")
            } else LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text(
                        "Files are matched by name and size. What is inside each file is not compared.",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                items(r.result.differences.size) { i ->
                    val d = r.result.differences[i]
                    val (what, tint) = when (d.kind) {
                        EntryDifference.Kind.ONLY_FIRST -> "Only in ${Paths.name(first)}  ·  ${app.strata.settings.Sizes.short(context, d.sizeFirst)}" to colors.error.copy(alpha = 0.14f)
                        EntryDifference.Kind.ONLY_SECOND -> "Only in ${Paths.name(second)}  ·  ${app.strata.settings.Sizes.short(context, d.sizeSecond)}" to Color(0xFF2E9E5B).copy(alpha = 0.16f)
                        EntryDifference.Kind.DIFFERENT_SIZE -> "Different size: ${app.strata.settings.Sizes.short(context, d.sizeFirst)} and ${app.strata.settings.Sizes.short(context, d.sizeSecond)}" to Color.Transparent
                    }
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(tint).padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(d.path.removePrefix("/"), style = MaterialTheme.typography.bodyMedium)
                        Text(what, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
            is Compared.Text -> if (r.diff.same) ToolMessage("These two files hold the same text.") else {
                val shown = remember(r, onlyChanges) { if (onlyChanges) r.diff.lines.filter { it.kind != DiffLine.Kind.SAME } else r.diff.lines }
                val sideways = rememberScrollState()
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = onlyChanges, onClick = { onlyChanges = !onlyChanges }, label = { Text("Only what changed") })
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(shown.size) { i ->
                            val line = shown[i]
                            val (mark, tint) = when (line.kind) {
                                DiffLine.Kind.SAME -> " " to Color.Transparent
                                DiffLine.Kind.REMOVED -> "−" to colors.error.copy(alpha = 0.18f)
                                DiffLine.Kind.ADDED -> "+" to Color(0xFF2E9E5B).copy(alpha = 0.20f)
                            }
                            Row(Modifier.fillMaxWidth().background(tint).horizontalScroll(sideways)) {
                                Text(
                                    (if (line.left >= 0) "${line.left + 1}" else "").padStart(5), fontFamily = FontFamily.Monospace, fontSize = CodeSize.NUMBER,
                                    color = colors.textSecondary, modifier = Modifier.width(44.dp).padding(start = 4.dp),
                                )
                                Text(
                                    (if (line.right >= 0) "${line.right + 1}" else "").padStart(5), fontFamily = FontFamily.Monospace, fontSize = CodeSize.NUMBER,
                                    color = colors.textSecondary, modifier = Modifier.width(44.dp),
                                )
                                Text(mark, fontFamily = FontFamily.Monospace, fontSize = CodeSize.TEXT, modifier = Modifier.width(16.dp))
                                Text(line.text.take(2000), fontFamily = FontFamily.Monospace, fontSize = CodeSize.TEXT, softWrap = false, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
