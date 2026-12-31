package app.strata.tools

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.strata.feel.turns
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.strata.motion.BackSwipe
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private class DbTable(val name: String, val kind: String, val rows: Long, val sql: String)

private class DbPage(
    val header: List<String>,
    val rows: List<List<String>>,
    val more: Boolean,
    /** SQLite's own number for each row, by which a row can be changed; null for views and tables without one. */
    val rowIds: List<Long>? = null,
    /** What each cell holds: one of Cursor.FIELD_TYPE_*. */
    val types: List<IntArray> = emptyList(),
)

private const val DB_PAGE = 500
private const val RESULT_ROWS = 2000
private const val ROW_ID = "__strata_rowid"

private fun cell(c: Cursor, i: Int): String = when (c.getType(i)) {
    Cursor.FIELD_TYPE_NULL -> "NULL"
    Cursor.FIELD_TYPE_BLOB -> c.getBlob(i).let { "BLOB, ${it.size} bytes" }
    else -> c.getString(i).orEmpty()
}

private fun quoted(name: String) = "\"${name.replace("\"", "\"\"")}\""

private const val NOT_READABLE = "This isn't a database Strata can read. It may be damaged, locked with a password, or something else under a database's name."

/** Reads what [sql] gives into a page, up to [limit] rows. */
private fun read(db: SQLiteDatabase, sql: String, limit: Int): DbPage = db.rawQuery(sql, null).use { c ->
    val idColumn = c.columnNames.indexOf(ROW_ID)
    val columns = c.columnNames.indices.filter { it != idColumn }
    val rows = ArrayList<List<String>>()
    val ids = ArrayList<Long>()
    val types = ArrayList<IntArray>()
    while (rows.size < limit && c.moveToNext()) {
        rows += columns.map { cell(c, it) }
        types += IntArray(columns.size) { c.getType(columns[it]) }
        if (idColumn >= 0) ids += c.getLong(idColumn)
    }
    DbPage(columns.map { c.columnNames[it] }, rows, more = c.moveToNext(), rowIds = ids.takeIf { idColumn >= 0 }, types = types)
}

private fun rowCount(n: Long) = if (n == 1L) "1 row" else "$n rows"

/** True if [sql] only reads. */
private fun onlyReads(sql: String): Boolean =
    sql.trimStart().substringBefore(' ').substringBefore('\n').substringBefore('(').lowercase() in setOf("select", "pragma", "explain", "with", "values")

/** What the user typed for a cell, as the kind of value the cell held before where that still fits. */
private fun typed(text: String, was: Int): Any = when {
    was == Cursor.FIELD_TYPE_STRING -> text
    text.toLongOrNull() != null -> text.toLong()
    text.toDoubleOrNull() != null && text.any(Char::isDigit) -> text.toDouble()
    else -> text
}

/**
 * Looks inside an SQLite database: tables and views with their row counts, rows 500 at a time, the statement
 * that made each, and queries of your own. It opens for reading only. "Allow changes" unlocks changing a
 * cell, deleting a row and running statements that write; each change goes into the file at once.
 */
@Composable
fun SqliteScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var note by remember(path) { mutableStateOf<String?>(null) }
    var writable by rememberSaveable(path) { mutableStateOf(false) }
    var whyNot by remember(path) { mutableStateOf<String?>(null) }
    // Bumped after each change, so counts and rows are read again.
    var version by remember { mutableIntStateOf(0) }
    val db by produceState<SQLiteDatabase?>(null, path, writable) {
        value = withContext(Dispatchers.IO) {
            try {
                val local = localFile(context, path)
                whyNot = when {
                    local.fetched -> "This is a copy fetched for viewing, so changes would not reach the real file."
                    !local.file.canWrite() -> "This file can't be written to."
                    else -> null
                }
                // Without this flag Android adds a table of its own to a database it may write to.
                val mode = (if (writable && whyNot == null) SQLiteDatabase.OPEN_READWRITE else SQLiteDatabase.OPEN_READONLY) or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                SQLiteDatabase.openDatabase(local.file.path, null, mode).also { d ->
                    // Android keeps an empty "-journal" file beside a database it has written to. That suits an app's
                    // own data, not a file in someone's folder, so the journal is removed after each change. A
                    // database in WAL mode keeps the mode it chose.
                    if (!d.isReadOnly) try {
                        val current = d.rawQuery("PRAGMA journal_mode", null).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
                        if (!current.equals("wal", ignoreCase = true)) d.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
                    } catch (e: Exception) {
                        android.util.Log.w("Strata", "database journal mode not changed", e)
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.w("Strata", "database not opened", e)
                problem = if (e is app.strata.vfs.FileSystemException) "This database can't be opened: ${e.message}" else NOT_READABLE
                null
            }
        }
    }
    DisposableEffect(db) { val opened = db; onDispose { runCatching { opened?.close() } } }
    val canChange = writable && whyNot == null

    val tables by produceState<List<DbTable>?>(null, db, version) {
        val d = db ?: return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val found = ArrayList<DbTable>()
                d.rawQuery("SELECT name, type, sql FROM sqlite_master WHERE type IN ('table','view') ORDER BY type, name", null).use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0)
                        val count = runCatching { d.rawQuery("SELECT COUNT(*) FROM ${quoted(name)}", null).use { n -> if (n.moveToFirst()) n.getLong(0) else 0L } }.getOrDefault(-1L)
                        found += DbTable(name, c.getString(1), count, c.getString(2).orEmpty())
                    }
                }
                found
            } catch (e: Throwable) {
                // Android opens almost anything as a database and only finds out on the first question.
                android.util.Log.w("Strata", "database not read", e)
                problem = NOT_READABLE
                null
            }
        }
    }
    var openName by rememberSaveable(path) { mutableStateOf<String?>(null) }
    val open = tables?.firstOrNull { it.name == openName }
    var first by remember(openName) { mutableStateOf(0L) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // What a query of the user's own gave, shown in place of the tables until Back.
    var result by remember(path) { mutableStateOf<DbPage?>(null) }
    var lastQuery by rememberSaveable(path) { mutableStateOf("") }

    val page by produceState<DbPage?>(null, db, openName, first, version) {
        val d = db
        val t = open
        value = null
        if (d == null || t == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val tail = "FROM ${quoted(t.name)} LIMIT ${DB_PAGE + 1} OFFSET $first"
            fun cut(p: DbPage) = DbPage(p.header, p.rows.take(DB_PAGE), p.rows.size > DB_PAGE, p.rowIds?.take(DB_PAGE), p.types.take(DB_PAGE))
            try {
                // Views, and tables made WITHOUT ROWID, have no row number; they are read without one and can't be changed here.
                val withId = if (t.kind == "table") runCatching { read(d, "SELECT rowid AS $ROW_ID, * $tail", DB_PAGE + 1) }.getOrNull() else null
                cut(withId ?: read(d, "SELECT * $tail", DB_PAGE + 1))
            } catch (e: Throwable) {
                DbPage(listOf("Problem"), listOf(listOf(e.message.orEmpty())), more = false)
            }
        }
    }
    val leave: () -> Unit = {
        when {
            result != null -> result = null
            openName != null -> openName = null
            else -> onBack()
        }
    }
    BackSwipe(enabled = result != null || openName != null) { leave() }

    /** Runs a change off the main thread, then reads everything again and says how it went. */
    fun change(done: String, work: (SQLiteDatabase) -> Unit) {
        val d = db ?: return
        scope.launch {
            note = try {
                withContext(Dispatchers.IO) { work(d) }
                done
            } catch (e: Throwable) {
                "Not changed: ${e.message?.lineSequence()?.firstOrNull() ?: "the database refused"}"
            }
            version++
        }
    }

    val t = open
    val r = result
    ViewerScaffold(
        title = when { r != null -> "Result"; t != null -> t.name; else -> Paths.name(path) },
        news = note != null,
        subtitle = note ?: when {
            r != null -> if (r.rows.size == 1) "1 row" else "${r.rows.size}${if (r.more) "+" else ""} rows"
            t != null -> (if (t.rows >= 0) rowCount(t.rows) else t.kind) + (page?.let { p -> if (p.rows.isNotEmpty()) "  ·  showing ${first + 1} to ${first + p.rows.size}" else "" } ?: "")
            else -> tables?.let { (if (it.size == 1) (if (it[0].kind == "view") "1 view" else "1 table") else "${it.size} tables and views") + "  ·  " + if (canChange) "changes allowed" else "read only" }
        },
        onBack = leave,
        actions = {
            // Nothing to ask or change in a file that turned out not to be a database.
            if (db != null && problem == null) {
                if (t != null && r == null) IconButton(onClick = { dialog = "made" }) { Icon(Icons.Filled.Code, contentDescription = "How it was made") }
                IconButton(onClick = { dialog = "query" }) { Icon(Icons.Filled.PlayArrow, contentDescription = "Run a query") }
                IconButton(onClick = { if (canChange) { writable = false; note = "Reading only again" } else dialog = "allow" }) {
                    Icon(if (canChange) Icons.Filled.LockOpen else Icons.Filled.Lock, contentDescription = if (canChange) "Stop allowing changes" else "Allow changes")
                }
            }
        },
        bottomBar = {
            val p = page
            if (t != null && r == null && p != null && (first > 0 || p.more)) {
                Row(Modifier.fillMaxWidth().background(colors.card).navigationBarsPadding().padding(horizontal = 8.dp)) {
                    TextButton(enabled = first > 0, onClick = { first = (first - DB_PAGE).coerceAtLeast(0) }) { Text("Earlier rows") }
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled = p.more, onClick = { first += DB_PAGE }) { Text("Later rows") }
                }
            }
        },
    ) {
        val list = tables
        val p = page
        when {
            problem != null -> ToolMessage(problem!!)
            r != null -> if (r.rows.isEmpty()) ToolMessage("The query gave no rows.") else DataTable(r.header, r.rows, footer = if (r.more) "Only the first $RESULT_ROWS rows are shown." else null)
            list == null -> ToolMessage("Opening…")
            t == null && list.isEmpty() -> ToolMessage("This database has no tables.")
            t == null -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.name }) { table ->
                    Column(Modifier.fillMaxWidth().clickable { note = null; openName = table.name }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(table.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            (if (table.kind == "view") "View" else "Table") + if (table.rows >= 0) "  ·  ${rowCount(table.rows)}" else "",
                            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        )
                    }
                }
            }
            p == null -> ToolMessage("Reading…")
            p.rows.isEmpty() -> ToolMessage("No rows.")
            else -> DataTable(
                p.header, p.rows, firstNumber = first + 1,
                // With changes allowed a tap opens the cell for changing; otherwise it shows the whole value.
                onCell = if (canChange && p.rowIds != null) ({ row, column -> picked = row to column; dialog = "cell" }) else null,
            )
        }
    }

    when (dialog) {
        "made" -> if (t != null) MovingDialog(
            onDismissRequest = { dialog = null },
            title = { Text("How ${t.name} was made") },
            text = { SelectionContainer { Text(t.sql.ifEmpty { "Nothing recorded." }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Close") } },
        )
        "allow" -> {
            var keepCopy by remember { mutableStateOf(true) }
            val why = whyNot
            MovingDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Allow changes to this database?") },
                text = {
                    Column {
                        if (why != null) Text(why) else {
                            Text("Each change goes into the file as you make it and can't be undone from here. If an app is using this database, changing it can upset that app.")
                            Row(Modifier.fillMaxWidth().turns(keepCopy, role = Role.Checkbox) { keepCopy = it }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = keepCopy, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                                Text("Keep a copy of the file first")
                            }
                        }
                    }
                },
                confirmButton = {
                    if (why == null) TextButton(onClick = {
                        dialog = null
                        scope.launch {
                            if (keepCopy) {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val source = File(path)
                                        var copy = File(source.parentFile, "${source.name}.bak")
                                        var n = 2
                                        while (copy.exists()) copy = File(source.parentFile, "${source.name}.bak$n").also { n++ }
                                        source.copyTo(copy)
                                        copy.name
                                    }.getOrNull()
                                }
                                if (saved == null) { note = "The copy couldn't be made, so changes stay off"; return@launch }
                                note = "Copy kept as $saved"
                            }
                            writable = true
                        }
                    }) { Text("Allow changes") }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(if (why == null) "Cancel" else "Close") } },
            )
        }
        "cell" -> {
            val p = page
            val at = picked
            val rowId = at?.let { p?.rowIds?.getOrNull(it.first) }
            if (p == null || at == null || t == null || rowId == null) { dialog = null } else {
                val column = p.header[at.second]
                val was = p.types[at.first][at.second]
                val blob = was == Cursor.FIELD_TYPE_BLOB
                var text by remember(at) { mutableStateOf(if (was == Cursor.FIELD_TYPE_NULL || blob) "" else p.rows[at.first][at.second]) }
                MovingDialog(
                    onDismissRequest = { dialog = null },
                    title = { Text("$column, row ${first + at.first + 1}") },
                    text = {
                        Column {
                            if (blob) Text("This cell holds raw bytes (${p.rows[at.first][at.second].removePrefix("BLOB, ")}), which can't be typed here.")
                            else OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text(if (was == Cursor.FIELD_TYPE_NULL) "Empty (NULL) now" else "Value") }, maxLines = 8)
                            Row(Modifier.padding(top = 8.dp)) {
                                TextButton(onClick = {
                                    dialog = null
                                    change("Cell emptied") { it.execSQL("UPDATE ${quoted(t.name)} SET ${quoted(column)} = NULL WHERE rowid = ?", arrayOf<Any>(rowId)) }
                                }) { Text("Make empty") }
                                TextButton(onClick = { dialog = "delete" }) { Text("Delete row", color = colors.error) }
                            }
                        }
                    },
                    confirmButton = {
                        if (!blob) TextButton(onClick = {
                            dialog = null
                            change("Cell changed") { it.execSQL("UPDATE ${quoted(t.name)} SET ${quoted(column)} = ? WHERE rowid = ?", arrayOf(typed(text, was), rowId)) }
                        }) { Text("Save") }
                    },
                    dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
                )
            }
        }
        "delete" -> {
            val at = picked
            val rowId = at?.let { page?.rowIds?.getOrNull(it.first) }
            if (t == null || at == null || rowId == null) { dialog = null } else MovingDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Delete row ${first + at.first + 1}?") },
                text = { Text("The row is removed from ${t.name} in the file. This can't be undone from here.") },
                confirmButton = {
                    TextButton(onClick = {
                        dialog = null
                        change("Row deleted") { it.execSQL("DELETE FROM ${quoted(t.name)} WHERE rowid = ?", arrayOf<Any>(rowId)) }
                    }) { Text("Delete", color = colors.error) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            )
        }
        "query" -> {
            // The cursor stands behind what is already written, where the typing goes on.
            var typing by remember { mutableStateOf(lastQuery.ifEmpty { t?.let { "SELECT * FROM ${quoted(it.name)} WHERE " } ?: "SELECT " }.let { TextFieldValue(it, TextRange(it.length)) }) }
            val sql = typing.text
            var wrong by remember { mutableStateOf<String?>(null) }
            var running by remember { mutableStateOf(false) }
            val reads = onlyReads(sql)
            MovingDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Run a query") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = typing, onValueChange = { if (it.text != sql) wrong = null; typing = it }, label = { Text("SQL") }, minLines = 3, maxLines = 8,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth(),
                        )
                        val hint = wrong ?: when {
                            reads -> null
                            canChange -> "This statement changes the database. It runs as soon as you press Run."
                            else -> "This statement would change the database. Allow changes first (the lock at the top)."
                        }
                        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = if (wrong != null || !reads) colors.error else colors.textSecondary, modifier = Modifier.padding(top = 8.dp))
                    }
                },
                confirmButton = {
                    TextButton(enabled = !running && sql.isNotBlank() && (reads || canChange), onClick = {
                        val d = db ?: return@TextButton
                        running = true
                        lastQuery = sql
                        scope.launch {
                            try {
                                if (reads) {
                                    result = withContext(Dispatchers.IO) { read(d, sql.trim().trimEnd(';'), RESULT_ROWS) }
                                    note = null
                                } else {
                                    withContext(Dispatchers.IO) { d.execSQL(sql.trim().trimEnd(';')) }
                                    note = "Done"
                                    version++
                                }
                                dialog = null
                            } catch (e: Throwable) {
                                wrong = e.message?.lineSequence()?.firstOrNull() ?: "The database refused this"
                            }
                            running = false
                        }
                    }) { Text(if (running) "Running…" else "Run") }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            )
        }
    }
}
