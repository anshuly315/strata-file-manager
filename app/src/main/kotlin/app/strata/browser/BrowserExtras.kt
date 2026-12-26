package app.strata.browser

import app.strata.feel.picks
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.FileEntry
import app.strata.vfs.FileTypes
import app.strata.vfs.OrganiseBy
import app.strata.vfs.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

/** How list rows are drawn beyond list or compact: names only, or names that run on to more lines. */
enum class RowStyle { NORMAL, MINIMAL, WRAPPED }
val LocalRowStyle = androidx.compose.runtime.compositionLocalOf { RowStyle.NORMAL }

/** Saves the search on screen as a smart folder; null where that can't be done. */
val LocalSaveSearch = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/** Paths pinned to the top of their folders, for the mark on their rows. */
val LocalPinned = androidx.compose.runtime.compositionLocalOf { emptySet<String>() }

/** Names and patterns that every list leaves out, one to a line. */
@Composable
fun HidePatternsDialog(current: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var text by remember { mutableStateOf(current.joinToString("\n")) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hide by name") },
        text = {
            Column {
                Text(
                    "One name or pattern to a line. A plain name must match the whole name; * stands for any run of letters and ? for one. They come back with \"Hidden files\".",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Thumbs.db\n*.tmp\n~$*") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.lines()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Sorts the folder's loose files into subfolders. [selected] is how many files are selected, or 0 for the whole folder. */
@Composable
fun OrganiseDialog(selected: Int, onDismiss: () -> Unit, onPick: (OrganiseBy) -> Unit) {
    var by by remember { mutableStateOf(OrganiseBy.TYPE) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Organise into folders") },
        text = {
            Column {
                Text(
                    if (selected > 0) "Moves the selected files into folders made here." else "Moves the loose files of this folder into folders made here. Folders already here stay as they are.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                for (choice in OrganiseBy.entries) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).picks(by == choice) { by = choice }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = by == choice, onClick = null, modifier = Modifier.padding(12.dp))
                        Column {
                            Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                            Text(choice.about, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(by) }) { Text("Organise") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Picks a day, then a time, for "Change date". Starts from [initial]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeDateDialog(initial: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val start = remember { Calendar.getInstance().apply { timeInMillis = if (initial > 0) initial else System.currentTimeMillis() } }
    // The date picker counts days in UTC, so the local day is handed over as that day in UTC.
    val utcDay = remember {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }
    val day = rememberDatePickerState(initialSelectedDateMillis = utcDay)
    val time = rememberTimePickerState(initialHour = start.get(Calendar.HOUR_OF_DAY), initialMinute = start.get(Calendar.MINUTE))
    var onTime by remember { mutableStateOf(false) }
    if (!onTime) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(enabled = day.selectedDateMillis != null, onClick = { onTime = true }) { Text("Next") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { onPick(System.currentTimeMillis()) }) { Text("Now") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            },
        ) { DatePicker(state = day, title = { Text("Change date", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) }) }
    } else {
        MovingDialog(
            onDismissRequest = onDismiss,
            title = { Text("Time") },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = time) } },
            confirmButton = {
                TextButton(onClick = {
                    val picked = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = day.selectedDateMillis ?: utcDay }
                    val local = Calendar.getInstance().apply {
                        clear()
                        set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH), time.hour, time.minute, 0)
                    }
                    onPick(local.timeInMillis)
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { onTime = false }) { Text("Back") } },
        )
    }
}

/** What Quick look found to show for a file. */
private sealed interface Glance {
    data object Loading : Glance
    class Picture(val image: ImageBitmap) : Glance
    class Words(val text: String, val more: Boolean) : Glance
    class Inside(val names: List<String>, val total: Int) : Glance
    data object Nothing : Glance
}

private const val GLANCE_TEXT = 6000

private suspend fun glanceAt(context: android.content.Context, entry: FileEntry): Glance = withContext(Dispatchers.IO) {
    val fs = Operations.fs
    try {
        val ending = entry.extension.lowercase()
        when {
            entry.isDirectory -> {
                val list = fs.list(entry.path).sortedWith(compareBy<FileEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
                Glance.Inside(list.take(12).map { if (it.isDirectory) it.name + "/" else it.name }, list.size)
            }
            ending in FileTypes.images && ending != "svg" -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                fs.openInput(entry.path).use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1400) sample *= 2
                val bitmap = fs.openInput(entry.path).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                bitmap?.let { Glance.Picture(it.asImageBitmap()) } ?: Glance.Nothing
            }
            Thumbnails.supports(entry) -> {
                val key = Thumbnails.key(entry, 1024)
                (Thumbnails.cached(key) ?: Thumbnails.load(context, entry, 1024, key))?.let { Glance.Picture(it.asImageBitmap()) } ?: Glance.Nothing
            }
            ending in TextFiles.editable || ending in setOf("html", "htm", "ts") || (ending.isEmpty() && entry.size < 64 * 1024) -> {
                val bytes = fs.openInput(entry.path).use { input ->
                    val buffer = ByteArray(GLANCE_TEXT * 2)
                    var got = 0
                    while (got < buffer.size) {
                        val n = input.read(buffer, got, buffer.size - got)
                        if (n < 0) break
                        got += n
                    }
                    buffer.copyOf(got)
                }
                // Bytes that are plainly not text are not shown as text.
                if (bytes.take(2000).count { it.toInt() == 0 } > 2) {
                    Glance.Nothing
                } else {
                    val text = TextFiles.decode(bytes).text
                    Glance.Words(text.take(GLANCE_TEXT), entry.size > bytes.size || text.length > GLANCE_TEXT)
                }
            }
            else -> Glance.Nothing
        }
    } catch (_: Throwable) {
        Glance.Nothing
    }
}

/**
 * A look at one item without opening it: the picture, the start of the text, or what a folder
 * holds, with its size and date below. Open goes on to the full viewer.
 */
@Composable
fun QuickLookDialog(entry: FileEntry, onDismiss: () -> Unit, onOpen: () -> Unit, onDetails: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val glance by produceState<Glance>(Glance.Loading, entry.path) { value = glanceAt(context, entry) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp).clip(RoundedCornerShape(16.dp)).background(colors.card),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val g = glance) {
                        is Glance.Picture -> Image(g.image, contentDescription = "Preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp))
                        is Glance.Words -> Text(
                            g.text.ifBlank { "This file is empty." } + if (g.more) "\n…" else "",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = colors.text,
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                        )
                        is Glance.Inside -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (g.total == 0) Text("This folder is empty.", color = colors.textSecondary)
                            for (name in g.names) Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.text)
                            if (g.total > g.names.size) Text("and ${g.total - g.names.size} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        Glance.Loading -> Text("Looking…", color = colors.textSecondary, modifier = Modifier.height(120.dp).padding(top = 48.dp))
                        Glance.Nothing -> Icon(entry.kind().icon(), contentDescription = null, tint = entry.kind().color(colors), modifier = Modifier.padding(32.dp).size(72.dp))
                    }
                }
                Text(
                    listOfNotNull(
                        entry.typeLabel(),
                        if (entry.isDirectory) null else app.strata.settings.Sizes.short(context, entry.size),
                        if (entry.lastModified > 0) DateUtils.formatDateTime(context, entry.lastModified, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH) else null,
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onOpen) { Text("Open") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDetails) { Text("Details") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
