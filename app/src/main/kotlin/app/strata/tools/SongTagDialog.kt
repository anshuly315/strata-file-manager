package app.strata.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import app.strata.vfs.SongTagFiles
import app.strata.vfs.SongTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Tells the phone's music and gallery apps that [paths] changed. */
fun rescan(context: Context, paths: List<String>) = MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null, null)

private class TagField(val label: String, val get: (SongTags) -> String, val set: (SongTags, String) -> SongTags, val number: Boolean = false, val lines: Int = 1)

private val FIELDS = listOf(
    TagField("Title", { it.title }, { t, v -> t.copy(title = v) }),
    TagField("Artist", { it.artist }, { t, v -> t.copy(artist = v) }),
    TagField("Album", { it.album }, { t, v -> t.copy(album = v) }),
    TagField("Album artist", { it.albumArtist }, { t, v -> t.copy(albumArtist = v) }),
    TagField("Track, such as 3 or 3/12", { it.track }, { t, v -> t.copy(track = v) }),
    TagField("Year", { it.year }, { t, v -> t.copy(year = v) }, number = true),
    TagField("Genre", { it.genre }, { t, v -> t.copy(genre = v) }),
    TagField("Comment", { it.comment }, { t, v -> t.copy(comment = v) }, lines = 3),
    TagField("Lyrics", { it.lyrics }, { t, v -> t.copy(lyrics = v) }, lines = 6),
)

/** A picture as a cover: JPEG or PNG as it is when small, otherwise made at most 1000 pixels a side. */
private fun coverFrom(bytes: ByteArray): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    if (bytes.size < 600_000 && bounds.outMimeType in setOf("image/jpeg", "image/png")) return bytes
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1000) sample *= 2
    var picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val scale = 1000f / maxOf(picture.width, picture.height)
    if (scale < 1f) picture = Bitmap.createScaledBitmap(picture, (picture.width * scale).toInt().coerceAtLeast(1), (picture.height * scale).toInt().coerceAtLeast(1), true)
    return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}

/**
 * Changes what songs say about themselves. With several songs, a field they disagree on starts empty and is only
 * changed when something is typed in it, so an album name can be put on a whole folder at once.
 */
@Composable
fun SongTagDialog(paths: List<String>, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var songs by remember { mutableStateOf<Map<String, SongTags>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val typed = remember { mutableStateMapOf<Int, String>() }
    // Null: the cover stays as it is. An empty array: it is taken out.
    var cover by remember { mutableStateOf<ByteArray?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(paths) {
        try {
            songs = withContext(Dispatchers.IO) { paths.associateWith { SongTagFiles.read(File(it)) } }
        } catch (e: Exception) {
            problem = e.message ?: "These tags can't be read"
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val made = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { coverFrom(it.readBytes()) } }.getOrNull() }
            if (made == null) problem = "That picture can't be read" else { cover = made; problem = null }
        }
    }

    val all = songs?.values
    fun shared(field: TagField): String? = all?.map(field.get)?.distinct()?.singleOrNull()

    MovingDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (paths.size == 1) "Edit tags" else "Edit the tags of ${paths.size} songs") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (paths.size == 1) Text(Paths.name(paths[0]), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                else Text("Only the fields you type in are changed. The others stay as each song has them.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                if (all == null) {
                    if (problem == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    val covers = all.map { it.cover }
                    val now = cover ?: covers.first().takeIf { first -> covers.all { it.contentEquals(first) } }
                    val shown = remember(now) { now?.takeIf { it.isNotEmpty() }?.let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = if (it.size > 400_000) 4 else 1 }) }?.asImageBitmap() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                            if (shown != null) Image(shown, contentDescription = "Cover picture", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Icon(Icons.Filled.MusicNote, contentDescription = "No cover picture", tint = colors.kindAudio)
                        }
                        Column(Modifier.padding(start = 8.dp)) {
                            TextButton(onClick = { pick.launch("image/*") }) { Text(if (shown == null) "Add a cover" else "Change cover") }
                            if (shown != null || covers.any { it != null } && cover == null) TextButton(onClick = { cover = ByteArray(0) }) { Text("Remove cover") }
                        }
                    }
                    FIELDS.forEachIndexed { i, field ->
                        // Titles and track numbers are each song's own.
                        if (paths.size > 1 && (i == 0 || i == 4 || i == 8)) return@forEachIndexed
                        val same = shared(field)
                        OutlinedTextField(
                            value = typed[i] ?: same.orEmpty(),
                            onValueChange = { typed[i] = if (field.number) it.filter(Char::isDigit).take(4) else it },
                            label = { Text(if (same == null && typed[i] == null) field.label.substringBefore(",") + " (different in each)" else field.label) },
                            placeholder = if (same == null) ({ Text("Different in each") }) else null,
                            singleLine = field.lines == 1,
                            maxLines = field.lines,
                            keyboardOptions = if (field.number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                problem?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && all != null && (cover != null || typed.any { (i, v) -> v != shared(FIELDS[i]) }),
                onClick = {
                    saving = true
                    problem = null
                    scope.launch {
                        var done = 0
                        var wrong: String? = null
                        withContext(Dispatchers.IO) {
                            for ((path, was) in songs.orEmpty()) {
                                var tags = was
                                for ((i, value) in typed) if (value != shared(FIELDS[i])) tags = FIELDS[i].set(tags, value)
                                cover?.let { c -> tags = tags.copy(cover = c.takeIf { it.isNotEmpty() }) }
                                if (tags == was) { done++; continue }
                                try {
                                    SongTagFiles.write(File(path), tags)
                                    done++
                                } catch (e: Exception) {
                                    wrong = "${Paths.name(path)}: ${e.message ?: "couldn't be changed"}"
                                }
                            }
                        }
                        rescan(context, paths)
                        saving = false
                        if (wrong == null) onDone(if (done == 1) "Tags saved" else "Tags saved in $done songs")
                        else problem = (if (done > 0) "$done saved. " else "") + wrong
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } },
    )
}
