package app.strata.tools

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import app.strata.vfs.Playlists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Playlists are ordinary .m3u8 files in Music/Playlists, so other players see them too. */
object PlaylistFiles {
    val folder: File get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Playlists")

    fun all(): List<File> = folder.listFiles { f -> f.isFile && f.extension.lowercase() in Playlists.types }.orEmpty().sortedBy { it.name.lowercase() }

    suspend fun read(path: String): List<String> = withContext(Dispatchers.IO) {
        val bytes = Operations.fs.openInput(path).use { it.readBytes() }
        Playlists.read(String(bytes), Paths.parent(path) ?: "/")
    }

    /** Written beside the old one first, so a playlist is never left half written. */
    suspend fun write(file: File, songs: List<String>) = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val next = File(file.parentFile, ".${file.name}.new")
        next.writeText(Playlists.write(songs, file.parent ?: "/"))
        if (!next.renameTo(file)) { file.delete(); if (!next.renameTo(file)) throw java.io.IOException("Couldn't save ${file.name}") }
    }

    /** Adds [songs] that aren't in the list yet; returns how many that were. */
    suspend fun add(file: File, songs: List<String>): Int {
        val have = if (file.exists()) read(file.path) else emptyList()
        val fresh = songs.distinct().filter { it !in have }
        if (fresh.isNotEmpty() || !file.exists()) write(file, have + fresh)
        return fresh.size
    }
}

/** Puts [songs] in a playlist: one of those there are, or a new one. */
@Composable
fun PlaylistDialog(songs: List<String>, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val lists by produceState<List<File>?>(null) { value = withContext(Dispatchers.IO) { PlaylistFiles.all() } }
    var name by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    fun put(file: File) {
        scope.launch {
            try {
                val n = PlaylistFiles.add(file, songs)
                val what = if (n == 1) "1 song" else "$n songs"
                onDone(if (n == 0) "Already in ${file.nameWithoutExtension}" else "Added $what to ${file.nameWithoutExtension}")
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't save the playlist"
            }
        }
    }

    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (songs.size == 1) "Add to a playlist" else "Add ${songs.size} songs to a playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (file in lists.orEmpty()) Row(
                    Modifier.fillMaxWidth().clickable { put(file) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = null, tint = colors.accent)
                    Text(file.nameWithoutExtension, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
                OutlinedTextField(
                    name, { name = it; problem = null }, label = { Text("New playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = problem != null, supportingText = problem?.let { { Text(it) } },
                )
                Text("Playlists are kept in Music/Playlists. Tap one there to play it.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val clean = name.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").trimStart('.').ifEmpty { "Playlist" }
                val file = File(PlaylistFiles.folder, "$clean.m3u8")
                if (file.exists()) problem = "There is a playlist with that name; tap it above" else put(file)
            }) { Text("Make it") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
