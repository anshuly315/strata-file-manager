package app.strata.browser

import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog

/** The colours a file or folder can be tagged with. A file keeps its tags as bits of one number, bit n for colour n. */
val TAG_COLOURS: List<Pair<String, Color>> = listOf(
    "Red" to Color(0xFFE53935),
    "Orange" to Color(0xFFFB8C00),
    "Yellow" to Color(0xFFFDD835),
    "Green" to Color(0xFF43A047),
    "Blue" to Color(0xFF1E88E5),
    "Purple" to Color(0xFF8E24AA),
    "Grey" to Color(0xFF8D8D8D),
)

/** Tagged paths and their tag bits, for the rows to show. */
val LocalTags = compositionLocalOf { emptyMap<String, Int>() }

/** The title of the list that shows everything with tag [colour]. */
fun tagTitle(colour: Int): String = "${TAG_COLOURS[colour].first} tag"

/** Small coloured dots for a row's tags, or nothing when it has none. */
@Composable
fun TagDots(path: String, size: Dp = 8.dp) {
    val kept = app.strata.net.OfflineFiles.kept.containsKey(path)
    val bits = LocalTags.current[path]
    val pinned = path in LocalPinned.current
    if (bits == null && !kept && !pinned) return
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(start = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (pinned) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.PushPin,
                contentDescription = "Pinned to the top",
                tint = app.strata.skin.LocalSkin.current.colors.accent,
                modifier = Modifier.size(size * 1.75f),
            )
        }
        // Kept on this phone: opens without a connection.
        if (kept) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.DownloadForOffline,
                contentDescription = "Kept on this phone",
                tint = app.strata.skin.LocalSkin.current.colors.accent,
                modifier = Modifier.size(size * 2),
            )
        }
        if (bits != null) TAG_COLOURS.forEachIndexed { i, (_, colour) ->
            if (bits and (1 shl i) != 0) Box(Modifier.size(size).background(colour, CircleShape))
        }
    }
}

/**
 * Tags for the selection. A colour is ticked when everything selected has it; a tap gives it to all of them,
 * or takes it from all of them when it was ticked.
 */
@Composable
fun TagDialog(count: Int, ticked: (Int) -> Boolean, onToggle: (colour: Int, on: Boolean) -> Unit, onDismiss: () -> Unit) {
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Tags" else "Tags for $count items") },
        text = {
            Column {
                TAG_COLOURS.forEachIndexed { i, (name, colour) ->
                    val on = ticked(i)
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggle(i, !on) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(20.dp).background(colour, CircleShape).border(1.dp, Color.Black.copy(alpha = 0.15f), CircleShape))
                        Spacer(Modifier.width(16.dp))
                        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Checkbox(checked = on, onCheckedChange = { onToggle(i, it) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
