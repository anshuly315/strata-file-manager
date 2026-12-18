package app.strata.home

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.vfs.AppSource
import app.strata.vfs.AppSources
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The person's own changes to Home's "From apps" card: folders they added and found ones they took off. */
object HomeSources {
    /** Folders the person added, in the order they added them. */
    var added by mutableStateOf(emptyList<AppSource>())
        private set

    /** Labels of found sources the person took off Home. */
    var removed by mutableStateOf(emptySet<String>())
        private set
    private var loaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        added = p.getString("sources.added", "").orEmpty().split('\n').mapNotNull { line ->
            val at = line.indexOf('\t')
            if (at <= 0) null else AppSource(line.substring(0, at), AppSources.packageIn(line.substring(at + 1)), line.substring(at + 1))
        }
        removed = p.getString("sources.removed", "").orEmpty().split('\n').filter { it.isNotEmpty() }.toSet()
    }

    private fun save(context: Context) {
        prefs(context).edit()
            .putString("sources.added", added.joinToString("\n") { "${it.label}\t${it.path}" })
            .putString("sources.removed", removed.joinToString("\n"))
            .apply()
    }

    fun add(context: Context, label: String, path: String) {
        val clean = label.replace('\t', ' ').replace('\n', ' ').trim().ifEmpty { Paths.name(path) }
        added = added.filter { it.path != path } + AppSource(clean, AppSources.packageIn(path), path)
        save(context)
    }

    /** Takes [source] off Home: an added folder is forgotten, a found one is kept out until brought back. */
    fun remove(context: Context, source: AppSource) {
        if (added.any { it.path == source.path }) added = added.filter { it.path != source.path } else removed = removed + source.label
        save(context)
    }

    fun bringBack(context: Context, label: String) {
        removed = removed - label
        save(context)
    }

    /** What the card shows: the found sources not taken off, then the added folders. */
    fun shown(found: List<AppSource>): List<AppSource> {
        val own = added.map { it.path }.toSet()
        return found.filter { it.label !in removed && it.path !in own } + added
    }
}

/**
 * Pick a folder to put on Home's "From apps" card: walk down from the phone's storage, name it, add it.
 * Sources taken off earlier can be brought back from here too.
 */
@Composable
fun AddSourceDialog(storage: String, found: List<AppSource>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var at by remember { mutableStateOf(storage) }
    var name by remember { mutableStateOf("") }
    // Until a name is typed, the folder's own name is offered.
    var typed by remember { mutableStateOf(false) }
    val folders by produceState(emptyList<String>(), at) {
        value = withContext(Dispatchers.IO) {
            File(at).listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty().map { it.name }.sortedBy { it.lowercase() }
        }
    }
    val offered = if (at == storage) "" else Paths.name(at)
    val away = found.filter { it.label in HomeSources.removed }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a folder") },
        text = {
            Column {
                if (away.isNotEmpty()) {
                    Text("Bring back", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                            items(away, key = { it.label }) { source ->
                                AssistChip(onClick = { HomeSources.bringBack(context, source.label) }, label = { Text(source.label) })
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = at != storage, onClick = { at = Paths.parent(at) ?: storage }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up one folder")
                    }
                    Text(
                        if (at == storage) "Internal storage" else at.removePrefix("$storage/"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.StartEllipsis,
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                    if (folders.isEmpty()) {
                        item { Text("No folders inside this one.", color = colors.textSecondary, modifier = Modifier.padding(12.dp)) }
                    }
                    items(folders, key = { it }) { folder ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { at = Paths.join(at, folder) }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.folder, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                OutlinedTextField(
                    value = if (typed) name else offered,
                    onValueChange = { name = it; typed = true },
                    label = { Text("Name on Home") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(
                enabled = at != storage,
                onClick = {
                    HomeSources.add(context, if (typed) name else offered, at)
                    onDismiss()
                },
            ) { Text("Add this folder") }
        },
    )
}
