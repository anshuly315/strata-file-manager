package app.strata.browser

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.skin.Corner
import app.strata.skin.LocalSkin
import app.strata.skin.joinedRow
import app.strata.vfs.FileEntry
import app.strata.vfs.SortKey
import java.util.Calendar

/*
 * The views taken from MiXplorer's set: Details (a table with columns, as in its Columned view and in
 * Windows Explorer) and Gallery (pictures edge to edge). And groups: headings that split a sorted list
 * by day, type, size or first letter, as MiXplorer's Group and Explorer's "Group by" do.
 */

/** Where each group starts in [shown], with its heading. Empty when the list isn't grouped. */
internal fun groupHeads(shown: List<FileEntry>, sortKey: SortKey, foldersFirst: Boolean, context: Context): Map<Int, String> {
    // A shuffled list has no order to make groups from.
    if (shown.isEmpty() || sortKey == SortKey.SHUFFLE) return emptyMap()
    val now = Calendar.getInstance()
    val heads = LinkedHashMap<Int, String>()
    var last: String? = null
    shown.forEachIndexed { i, entry ->
        val label = if (foldersFirst && entry.isDirectory) "Folders" else groupOf(entry, sortKey, now, context)
        if (label != last) {
            heads[i] = label
            last = label
        }
    }
    return heads
}

private fun groupOf(entry: FileEntry, sortKey: SortKey, now: Calendar, context: Context): String = when (sortKey) {
    SortKey.NAME -> entry.name.firstOrNull { it.isLetterOrDigit() }?.let { if (it.isLetter()) it.uppercaseChar().toString() else "0–9" } ?: "Other"
    SortKey.TYPE -> if (entry.isDirectory) "Folders" else entry.extension.takeIf { it.isNotEmpty() }?.uppercase() ?: "No type"
    SortKey.SIZE -> when {
        entry.isDirectory -> "Folders"
        entry.size >= 1L shl 30 -> "Huge (over 1 GB)"
        entry.size >= 100L shl 20 -> "Large (100 MB to 1 GB)"
        entry.size >= 1L shl 20 -> "Medium (1 to 100 MB)"
        entry.size >= 16L shl 10 -> "Small (16 KB to 1 MB)"
        else -> "Tiny (under 16 KB)"
    }
    else -> dayGroup(entry.lastModified, now, context)
}

private fun dayGroup(time: Long, now: Calendar, context: Context): String {
    if (time <= 0) return "No date"
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val startOfToday = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val day = 86_400_000L
    return when {
        time >= startOfToday.timeInMillis + day -> "Later"
        time >= startOfToday.timeInMillis -> "Today"
        time >= startOfToday.timeInMillis - day -> "Yesterday"
        time >= startOfToday.timeInMillis - 6 * day -> "Earlier this week"
        then.get(Calendar.YEAR) == now.get(Calendar.YEAR) && then.get(Calendar.MONTH) == now.get(Calendar.MONTH) -> "Earlier this month"
        then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ->
            DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_NO_YEAR)
        else -> then.get(Calendar.YEAR).toString()
    }
}

/** A group's heading in a list or grid. */
@Composable
internal fun GroupHeading(label: String, count: Int, columns: (@Composable () -> Unit)? = null) {
    val colors = LocalSkin.current.colors
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(colors.background)) {
    Row(
        Modifier.fillMaxWidth().background(colors.background).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.accent, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.width(8.dp))
        Text("$count", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
    }
    columns?.invoke()
    }
}

/** The column titles over the Details view. */
@Composable
internal fun DetailsHeader(wide: Boolean, sortKey: SortKey, descending: Boolean, scale: Float = 1f) {
    val colors = LocalSkin.current.colors
    @Composable
    fun title(text: String, key: SortKey, modifier: Modifier, end: Boolean = false) {
        val on = sortKey == key
        Text(
            text + if (on) (if (descending) " ↓" else " ↑") else "",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (on) FontWeight.SemiBold else null,
            color = if (on) colors.accent else colors.textSecondary,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
            maxLines = 1,
            modifier = modifier,
        )
    }
    Row(
        Modifier.fillMaxWidth().background(colors.background).padding(start = 12.dp + 24.dp * scale + 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        title("Name", SortKey.NAME, Modifier.weight(1f))
        if (wide) title("Type", SortKey.TYPE, Modifier.width(DETAIL_TYPE))
        title("Modified", SortKey.DATE, Modifier.width(if (wide) DETAIL_DATE_WIDE else DETAIL_DATE))
        title("Size", SortKey.SIZE, Modifier.width(DETAIL_SIZE), end = true)
    }
}

private val DETAIL_TYPE = 56.dp
private val DETAIL_DATE = 84.dp
private val DETAIL_DATE_WIDE = 148.dp
private val DETAIL_SIZE = 68.dp

/** One file as a table row: name, then type, date and size in columns that line up down the list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DetailRow(
    entry: FileEntry,
    selected: Boolean,
    wide: Boolean,
    join: RoundedCornerShape?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Bigger rows from pinching, as in List: 1, 1.22 or 1.5. */
    scale: Float = 1f,
) {
    val context = LocalContext.current
    val (nameColor, detailColor) = rowTextColors(selected)
    val shape = join ?: Corner.ROW.shape
    val date = remember(entry.lastModified, wide) {
        if (entry.lastModified <= 0) "" else DateUtils.formatDateTime(
            context, entry.lastModified,
            if (wide) DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
            else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_SHOW_YEAR,
        )
    }
    Row(
        modifier.fillMaxWidth()
            .then(if (join != null) Modifier.joinedRow(join) else Modifier.clip(shape))
            .selectedLook(selected, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .saysFile(
                entry, selected,
                listOfNotNull(
                    if (entry.isDirectory) "folder" else null, date.ifEmpty { null },
                    if (entry.isDirectory) null else app.strata.settings.Sizes.short(context, entry.size),
                ).joinToString(),
            )
            .height(42.dp * scale)
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.iconTap(entry, onLongClick)) { KindIcon(entry, selected, 24.dp * scale) }
        Spacer(Modifier.width(12.dp))
        FileNameText(
            app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
            modifier = Modifier.weight(1f),
            style = if (scale >= 1.4f) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            color = nameTint(entry, nameColor, selected),
            maxLines = 1,
        )
        TagDots(entry.path, 6.dp)
        Spacer(Modifier.width(6.dp))
        val small = MaterialTheme.typography.bodySmall
        if (wide) Text(if (entry.isDirectory) "Folder" else entry.typeLabel() ?: "", style = small, color = detailColor, maxLines = 1, modifier = Modifier.width(DETAIL_TYPE).padding(start = 6.dp))
        Text(date, style = small, color = detailColor, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.width(if (wide) DETAIL_DATE_WIDE else DETAIL_DATE).padding(start = 6.dp))
        Text(
            if (entry.isDirectory) "" else remember(entry.size) { app.strata.settings.Sizes.short(context, entry.size) },
            style = small, color = detailColor, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(DETAIL_SIZE),
        )
    }
}

/**
 * One square of the Gallery view: a photo or video fills it edge to edge, cropped to the square. Anything
 * without a picture shows its icon on a soft tile with its name beneath.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GalleryCell(entry: FileEntry, selected: Boolean, tile: Int, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    val picture = if (entry.isDirectory) null else rememberThumbnail(entry, tile.dp)
    Box(
        modifier.fillMaxWidth().aspectRatio(1f).clip(Corner.TINY.shape)
            .background(colors.text.copy(alpha = 0.06f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .saysFile(entry, selected),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(picture, contentDescription = entry.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (entry.kind() == FileKind.VIDEO) {
                Icon(
                    Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(20.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape),
                )
            }
        } else {
            KindIcon(entry, false, (tile * 0.46f).dp)
            Text(
                app.strata.settings.AppSettings.shownName(entry.name, entry.isDirectory),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(colors.accent.copy(alpha = 0.32f)))
            Icon(
                Icons.Filled.Check, contentDescription = null, tint = colors.onAccent,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(colors.accent, CircleShape).padding(3.dp),
            )
        }
    }
}
