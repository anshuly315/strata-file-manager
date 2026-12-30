package app.strata.ops

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.motion.LocalMotion
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import app.strata.vfs.Change
import app.strata.vfs.ChangeKind
import app.strata.vfs.Paths

/** Shows that a job is done, with Undo beside it when it can be taken back. */
suspend fun sayDone(context: Context, snackbar: SnackbarHostState, message: String) {
    val change = ChangeLog.about(message)
    val result = snackbar.showSnackbar(message, actionLabel = if (change != null) "Undo" else null, duration = if (change != null) SnackbarDuration.Long else SnackbarDuration.Short)
    if (change != null && result == SnackbarResult.ActionPerformed) ChangeLog.undo(context, change)
}

private fun titleOf(c: Change): String {
    val n = c.steps.size + c.lost
    val what = if (n == 1) Paths.name(c.steps.first().let { if (c.kind == ChangeKind.BINNED) it.from else it.to }) else ChangeLog.items(n)
    return when (c.kind) {
        ChangeKind.MOVED -> "Moved $what"
        ChangeKind.RENAMED -> if (n == 1) "Renamed ${Paths.name(c.steps.first().from)}" else "Renamed $what"
        ChangeKind.COPIED -> "Copied $what"
        ChangeKind.CREATED -> "Made $what"
        ChangeKind.BINNED -> "Deleted $what"
    }
}

private fun placeOf(c: Change): String {
    val first = c.steps.first()
    fun folder(path: String) = Paths.name(Paths.parent(path) ?: "/").let { if (it == "0" || it.isEmpty()) "Internal storage" else it }
    return when (c.kind) {
        ChangeKind.MOVED -> "From ${folder(first.from)} to ${folder(first.to)}"
        ChangeKind.RENAMED -> if (c.steps.size == 1) "Now ${Paths.name(first.to)}" else "In ${folder(first.to)}"
        ChangeKind.COPIED -> "To ${folder(first.to)}"
        ChangeKind.CREATED -> "In ${folder(first.to)}"
        ChangeKind.BINNED -> "From ${folder(first.from)}"
    }
}

/** The last changes to files, newest first, each with a button that takes it back. */
@Composable
fun ChangesList(header: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val changes by ChangeLog.changes.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Long?>(null) }
    if (changes.isEmpty()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.fillMaxWidth()) { header() }
            app.strata.ui.EmptyState(
                Icons.Outlined.History, "No changes yet",
                "Files you copy, move, rename, make or delete show here, and can be put back.",
            )
            Box(Modifier)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "header") { header() }
        items(changes, key = { it.id }) { c ->
            Surface(
                color = Color.Transparent, contentColor = colors.text,
                modifier = Modifier.fillMaxWidth().then(if (LocalMotion.current.enabled) Modifier.animateItem() else Modifier).skinCard(),
            ) {
                Column(Modifier.clickable { open = if (open == c.id) null else c.id }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(titleOf(c), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            Text(
                                "${placeOf(c)}  ·  ${DateUtils.getRelativeTimeSpanString(c.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}",
                                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (c.undone) Text("Put back", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 12.dp))
                        else TextButton(onClick = { ChangeLog.undo(context, c) }) { Text("Undo") }
                    }
                    if (open == c.id) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val what = when (c.kind) {
                            ChangeKind.MOVED -> "Undo moves them back to where they were."
                            ChangeKind.RENAMED -> "Undo gives back the old names."
                            ChangeKind.COPIED, ChangeKind.CREATED -> "Undo moves what was made to the recycle bin."
                            ChangeKind.BINNED -> "Undo takes them out of the recycle bin again."
                        }
                        Text(what, style = MaterialTheme.typography.bodySmall)
                        if (c.lost > 0) Text(
                            "${ChangeLog.items(c.lost)} can't be put back, because ${if (c.kind == ChangeKind.BINNED) "the recycle bin couldn't take ${if (c.lost == 1) "it" else "them"}" else "${if (c.lost == 1) "it" else "they"} replaced or joined something already there"}.",
                            style = MaterialTheme.typography.bodySmall, color = colors.error,
                        )
                        for (s in c.steps.take(8)) Text(
                            if (c.kind == ChangeKind.RENAMED) "${Paths.name(s.from)} → ${Paths.name(s.to)}" else if (c.kind == ChangeKind.BINNED || s.from.isNotEmpty()) s.from else s.to,
                            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                        )
                        if (c.steps.size > 8) Text("and ${c.steps.size - 8} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}
