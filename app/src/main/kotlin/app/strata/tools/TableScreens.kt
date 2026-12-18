package app.strata.tools

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
fun DataTable(header: List<String>, rows: List<List<String>>, modifier: Modifier = Modifier, footer: String? = null, firstNumber: Long = 1) {
    val colors = LocalSkin.current.colors
    val columns = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    val widths = remember(header, rows) {
        List(columns) { c ->
            val longest = maxOf(header.getOrNull(c)?.length ?: 0, rows.take(60).maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0)
            (longest * 8 + 24).coerceIn(56, 260).dp
        }
    }
    val sideways = rememberScrollState()
    var whole by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(colors.card).horizontalScroll(sideways)) {
            Text("#", Modifier.width(72.dp).padding(8.dp), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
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
                Row(Modifier.fillMaxWidth().background(if (r % 2 == 1) colors.card.copy(alpha = 0.45f) else androidx.compose.ui.graphics.Color.Transparent).horizontalScroll(sideways)) {
                    Text("${firstNumber + r}", Modifier.width(72.dp).padding(8.dp), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    for (c in 0 until columns) {
                        val value = row.getOrNull(c).orEmpty()
                        Text(
                            value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(widths[c]).clickable(enabled = value.isNotEmpty()) { whole = header.getOrNull(c).orEmpty() to value }.padding(8.dp),
                        )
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

private class DbTable(val name: String, val kind: String, val rows: Long, val sql: String)
private class DbPage(val header: List<String>, val rows: List<List<String>>, val more: Boolean)

private const val DB_PAGE = 500

private fun cell(c: Cursor, i: Int): String = when (c.getType(i)) {
    Cursor.FIELD_TYPE_NULL -> "NULL"
    Cursor.FIELD_TYPE_BLOB -> c.getBlob(i).let { "BLOB, ${it.size} bytes" }
    else -> c.getString(i).orEmpty()
}

/**
 * Looks inside an SQLite database: its tables and views with their row counts, the rows of each, and the
 * statement that made it. Opened for reading only; nothing in the file is changed.
 */
@Composable
fun SqliteScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val db by produceState<SQLiteDatabase?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                SQLiteDatabase.openDatabase(localFile(context, path).file.path, null, SQLiteDatabase.OPEN_READONLY)
            } catch (e: Throwable) {
                problem = "This isn't a database Strata can read: ${e.message?.lineSequence()?.firstOrNull() ?: "unknown format"}"
                null
            }
        }
    }
    DisposableEffect(db) { val opened = db; onDispose { runCatching { opened?.close() } } }

    val tables by produceState<List<DbTable>?>(null, db) {
        val d = db ?: return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val found = ArrayList<DbTable>()
                d.rawQuery("SELECT name, type, sql FROM sqlite_master WHERE type IN ('table','view') ORDER BY type, name", null).use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0)
                        val count = runCatching { d.rawQuery("SELECT COUNT(*) FROM \"${name.replace("\"", "\"\"")}\"", null).use { n -> if (n.moveToFirst()) n.getLong(0) else 0L } }.getOrDefault(-1L)
                        found += DbTable(name, c.getString(1), count, c.getString(2).orEmpty())
                    }
                }
                found
            } catch (e: Throwable) {
                problem = "This database can't be read: ${e.message?.lineSequence()?.firstOrNull()}"
                null
            }
        }
    }
    var open by remember(path) { mutableStateOf<DbTable?>(null) }
    var first by remember(open) { mutableStateOf(0L) }
    var showSql by remember(open) { mutableStateOf(false) }
    val page by produceState<DbPage?>(null, db, open, first) {
        val d = db
        val t = open
        value = null
        if (d == null || t == null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                d.rawQuery("SELECT * FROM \"${t.name.replace("\"", "\"\"")}\" LIMIT ${DB_PAGE + 1} OFFSET $first", null).use { c ->
                    val header = c.columnNames.toList()
                    val rows = ArrayList<List<String>>()
                    while (c.moveToNext() && rows.size < DB_PAGE) rows += List(header.size) { i -> cell(c, i) }
                    DbPage(header, rows, more = !c.isAfterLast)
                }
            } catch (e: Throwable) {
                DbPage(listOf("Problem"), listOf(listOf(e.message.orEmpty())), more = false)
            }
        }
    }
    BackHandler(enabled = open != null) { open = null }
    val colors = LocalSkin.current.colors
    val t = open
    ViewerScaffold(
        title = t?.name ?: Paths.name(path),
        subtitle = when {
            t != null -> (if (t.rows >= 0) "${t.rows} rows" else t.kind) + (page?.let { p -> if (p.rows.isNotEmpty()) "  ·  showing ${first + 1} to ${first + p.rows.size}" else "" } ?: "")
            else -> tables?.let { "${it.size} tables and views  ·  read only" }
        },
        onBack = { if (open != null) open = null else onBack() },
        actions = { if (t != null) IconButton(onClick = { showSql = true }) { Icon(Icons.Filled.Code, contentDescription = "How it was made") } },
        bottomBar = {
            val p = page
            if (t != null && p != null && (first > 0 || p.more)) {
                Row(Modifier.fillMaxWidth().background(colors.card).navigationBarsPadding().padding(horizontal = 8.dp)) {
                    TextButton(enabled = first > 0, onClick = { first = (first - DB_PAGE).coerceAtLeast(0) }) { Text("Earlier rows") }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    TextButton(enabled = p.more, onClick = { first += DB_PAGE }) { Text("Later rows") }
                }
            }
        },
    ) {
        val list = tables
        val p = page
        when {
            problem != null -> ToolMessage(problem!!)
            list == null -> ToolMessage("Opening…")
            t == null && list.isEmpty() -> ToolMessage("This database has no tables.")
            t == null -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.name }) { table ->
                    Column(Modifier.fillMaxWidth().clickable { open = table }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(table.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            (if (table.kind == "view") "View" else "Table") + if (table.rows >= 0) "  ·  ${table.rows} rows" else "",
                            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        )
                    }
                }
            }
            p == null -> ToolMessage("Reading…")
            p.rows.isEmpty() -> ToolMessage("No rows.")
            else -> DataTable(p.header, p.rows, firstNumber = first + 1)
        }
    }
    if (showSql && t != null) {
        MovingDialog(
            onDismissRequest = { showSql = false },
            title = { Text("How ${t.name} was made") },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(t.sql.ifEmpty { "Nothing recorded." }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton(onClick = { showSql = false }) { Text("Close") } },
        )
    }
}
