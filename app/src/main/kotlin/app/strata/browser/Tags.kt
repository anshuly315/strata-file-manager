package app.strata.browser

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.content.Context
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

/** The owner's own names for the tag colours, such as "Work" for red. A colour without one goes by its colour. */
object TagNames {
    private const val MOST = 24
    private var own by mutableStateOf(emptyMap<Int, String>())

    private fun prefs(context: Context) = context.getSharedPreferences(app.strata.settings.AppSettings.PREFS, Context.MODE_PRIVATE)
    fun load(context: Context) { own = TAG_COLOURS.indices.mapNotNull { i -> prefs(context).getString("tagName.$i", null)?.let { i to it } }.toMap() }
    fun of(colour: Int): String = own[colour] ?: TAG_COLOURS[colour].first
    fun isOwn(colour: Int): Boolean = colour in own

    /** Names [colour]; an empty name gives it its colour back. False if another tag goes by that name. */
    fun set(context: Context, colour: Int, name: String): Boolean {
        val tidy = name.trim().replace(Regex("\\s+"), " ").take(MOST)
        if (tidy.isNotEmpty() && TAG_COLOURS.indices.any { it != colour && of(it).equals(tidy, ignoreCase = true) }) return false
        own = if (tidy.isEmpty() || tidy == TAG_COLOURS[colour].first) own - colour else own + (colour to tidy)
        prefs(context).edit().apply { own[colour]?.let { putString("tagName.$colour", it) } ?: remove("tagName.$colour") }.apply()
        return true
    }
}

/** Tagged paths and their tag bits, for the rows to show. */
val LocalTags = compositionLocalOf { emptyMap<String, Int>() }

/** The title of the list that shows everything with tag [colour]. */
fun tagTitle(colour: Int): String = "${TagNames.of(colour)} tag"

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
            if (bits and (1 shl i) != 0) Box(Modifier.size(size).background(colour, CircleShape).semantics { contentDescription = "Tag ${TagNames.of(i)}" })
        }
    }
}

/**
 * Tags for the selection. A colour is ticked when everything selected has it; a tap gives it to all of them,
 * or takes it from all of them when it was ticked.
 */
@Composable
fun TagDialog(count: Int, ticked: (Int) -> Boolean, onToggle: (colour: Int, on: Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var naming by remember { mutableStateOf<Int?>(null) }
    naming?.let { i ->
        var typed by remember(i) { mutableStateOf(if (TagNames.isOwn(i)) TagNames.of(i) else "") }
        var taken by remember(i) { mutableStateOf(false) }
        MovingDialog(
            onDismissRequest = { naming = null },
            title = { Text("Name the ${TAG_COLOURS[i].first.lowercase()} tag") },
            text = {
                OutlinedTextField(
                    typed, { typed = it; taken = false }, label = { Text("Name") }, placeholder = { Text(TAG_COLOURS[i].first) }, singleLine = true, isError = taken,
                    supportingText = { Text(if (taken) "Another tag has that name" else "Leave it empty to use the colour's name") }, modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = { TextButton(onClick = { if (TagNames.set(context, i, typed)) naming = null else taken = true }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancel") } },
        )
        return
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Tags" else "Tags for $count items") },
        text = {
            Column {
                TAG_COLOURS.forEachIndexed { i, (_, colour) ->
                    val on = ticked(i)
                    Row(
                        Modifier.fillMaxWidth().turns(on, role = Role.Checkbox) { onToggle(i, it) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(20.dp).background(colour, CircleShape).border(1.dp, Color.Black.copy(alpha = 0.15f), CircleShape))
                        Spacer(Modifier.width(16.dp))
                        Text(TagNames.of(i), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { naming = i }) { Icon(Icons.Outlined.Edit, contentDescription = "Name the ${TAG_COLOURS[i].first.lowercase()} tag", modifier = Modifier.size(20.dp)) }
                        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
