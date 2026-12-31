package app.strata.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.Csv
import app.strata.vfs.Paths
import app.strata.vfs.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Rows and columns that scroll both ways, the heading row staying put. Each column is as wide as its
 * longest value among the first rows, within limits. A tap on a cell shows all of it.
 */
@Composable
fun DataTable(
    header: List<String>,
    rows: List<List<String>>,
    modifier: Modifier = Modifier,
    footer: String? = null,
    firstNumber: Long = 1,
    /** Takes over taps on cells, by row and column; without it a tap shows the whole value. */
    onCell: ((Int, Int) -> Unit)? = null,
) {
    val colors = LocalSkin.current.colors
    val columns = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    // Columns are as wide as their words, so they grow with the phone's text size too.
    val textSize = LocalDensity.current.fontScale
    val widths = remember(header, rows, textSize) {
        List(columns) { c ->
            val longest = maxOf(header.getOrNull(c)?.length ?: 0, rows.take(60).maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0)
            (longest * 8 * textSize + 24).coerceIn(56f, 260 * textSize.coerceIn(1f, 1.3f)).dp
        }
    }
    val sideways = rememberScrollState()
    var whole by remember { mutableStateOf<Pair<String, String>?>(null) }
    val numbers = (72 * textSize.coerceIn(1f, 1.6f)).dp
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(colors.card).horizontalScroll(sideways), verticalAlignment = Alignment.CenterVertically) {
            Text("#", Modifier.width(numbers).padding(8.dp).semantics { contentDescription = "Row number" }, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            for (c in 0 until columns) {
                Text(
                    header.getOrNull(c).orEmpty(), Modifier.width(widths[c]).padding(8.dp),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rows.size) { r ->
                val row = rows[r]
                Row(Modifier.fillMaxWidth().background(if (r % 2 == 1) colors.card.copy(alpha = 0.45f) else androidx.compose.ui.graphics.Color.Transparent).horizontalScroll(sideways), verticalAlignment = Alignment.CenterVertically) {
                    Text("${firstNumber + r}", Modifier.width(numbers).padding(8.dp), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    for (c in 0 until columns) {
                        val value = row.getOrNull(c).orEmpty()
                        val heading = header.getOrNull(c).orEmpty()
                        // The whole cell takes the tap, a finger high; TalkBack says which column it is in.
                        Box(
                            Modifier.width(widths[c]).heightIn(min = 48.dp)
                                .clickable(enabled = onCell != null || value.isNotEmpty(), onClickLabel = if (onCell != null) "Change" else "Show it whole") { if (onCell != null) onCell(r, c) else whole = heading to value }
                                .semantics(mergeDescendants = true) { contentDescription = "$heading: ${value.ifEmpty { "empty" }}" }.padding(8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clearAndSetSemantics {})
                        }
                    }
                }
            }
            if (footer != null) item { Text(footer, Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
        }
    }
    whole?.let { (name, value) ->
        MovingDialog(
            onDismissRequest = { whole = null },
            title = { Text(name.ifEmpty { "Value" }) },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(value.take(20_000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) } },
            confirmButton = { TextButton(onClick = { whole = null }) { Text("Close") } },
        )
    }
}

private const val CSV_BYTES = 8 * 1024 * 1024
private const val CSV_ROWS = 20_000

/** A comma-, semicolon- or tab-separated file as a table. The first row is taken as the headings. */
@Composable
fun CsvScreen(path: String, onBack: () -> Unit, onEditAsText: () -> Unit) {
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val table by produceState<List<List<String>>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                val text = Operations.fs.openInput(path).use { TextFiles.decode(TextFiles.readAll(it, CSV_BYTES)).text }
                Csv.parse(text, maxRows = CSV_ROWS + 1)
            } catch (e: Throwable) {
                problem = if (e is app.strata.vfs.TextTooLargeException) "This table is larger than 8 MB. Open it as pages of text instead." else (e.message ?: "This file can't be read")
                null
            }
        }
    }
    val rows = table
    ViewerScaffold(
        title = Paths.name(path),
        subtitle = rows?.let { "${(it.size - 1).coerceAtLeast(0)} rows  ·  ${it.firstOrNull()?.size ?: 0} columns" },
        onBack = onBack,
        actions = { IconButton(onClick = onEditAsText) { Icon(Icons.Filled.Edit, contentDescription = "Edit as text") } },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            rows == null -> ToolMessage("Opening…")
            rows.isEmpty() -> ToolMessage("This file is empty.")
            else -> DataTable(
                header = rows.first(), rows = rows.drop(1).take(CSV_ROWS),
                footer = if (rows.size > CSV_ROWS) "Only the first $CSV_ROWS rows are shown." else null,
            )
        }
    }
}
