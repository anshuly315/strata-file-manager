package app.strata.skin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * How single folders look, beyond their colour: a symbol (shown as the icon pack's matching folder,
 * or as a Material symbol) and a cover photo that replaces the icon. Kept per folder path.
 */
object FolderLooks {
    private const val PREFS = "folderlooks"

    /** Symbols a folder can be given, with the Material symbol used where the skin has no pack. */
    val symbols: List<Triple<String, IconRole, ImageVector>> = listOf(
        Triple("Plain", IconRole.FOLDER, Icons.Filled.Folder),
        Triple("Download", IconRole.FOLDER_DOWNLOAD, Icons.Filled.Download),
        Triple("Documents", IconRole.FOLDER_DOCUMENTS, Icons.Filled.Description),
        Triple("Pictures", IconRole.FOLDER_PICTURES, Icons.Filled.Image),
        Triple("Camera", IconRole.FOLDER_CAMERA, Icons.Filled.PhotoCamera),
        Triple("Music", IconRole.FOLDER_MUSIC, Icons.Filled.MusicNote),
        Triple("Videos", IconRole.FOLDER_VIDEOS, Icons.Filled.Movie),
        Triple("Android", IconRole.FOLDER_ANDROID, Icons.Filled.Android),
        Triple("Code", IconRole.FOLDER_CODE, Icons.Filled.Code),
        Triple("Shared", IconRole.FOLDER_PUBLIC, Icons.Filled.FolderShared),
        Triple("Recent", IconRole.FOLDER_RECENT, Icons.Filled.History),
        Triple("Star", IconRole.FOLDER_FAVORITES, Icons.Filled.Star),
        Triple("Lock", IconRole.FOLDER_LOCKED, Icons.Filled.Lock),
        Triple("Network", IconRole.FOLDER_REMOTE, Icons.Filled.Public),
        Triple("Cloud", IconRole.FOLDER_CLOUD, Icons.Filled.Cloud),
        Triple("Home", IconRole.HOME, Icons.Filled.Home),
    )

    /** Bumped on every change, so icons on screen read the looks again. */
    var version by mutableIntStateOf(0)
        private set

    /** Tells icons on screen to read the looks again, after a change kept somewhere else. */
    fun touch() { covers.evictAll(); version++ }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun coversDir(context: Context) = File(context.filesDir, "covers").apply { mkdirs() }
    private fun coverFile(context: Context, path: String) = File(coversDir(context), "${path.hashCode().toUInt()}.webp")

    /** The symbol chosen for the folder at [path], or null for the usual one. */
    fun role(context: Context, path: String): IconRole? =
        prefs(context).getString("role:$path", null)?.let { name -> IconRole.entries.firstOrNull { it.name == name } }

    fun vector(role: IconRole): ImageVector? = symbols.firstOrNull { it.second == role }?.third

    fun setRole(context: Context, paths: List<String>, role: IconRole?) {
        prefs(context).edit().apply {
            for (p in paths) if (role == null || role == IconRole.FOLDER) remove("role:$p") else putString("role:$p", role.name)
        }.apply()
        version++
    }

    private val covers = android.util.LruCache<String, Any>(48)
    private val none = Any()

    /** The cover photo of the folder at [path], if it has one. */
    fun cover(context: Context, path: String): ImageBitmap? {
        val hit = covers.get(path) ?: run {
            val file = coverFile(context, path)
            val bitmap = if (file.isFile) runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull() else null
            (bitmap ?: none).also { covers.put(path, it) }
        }
        return hit as? ImageBitmap
    }

    /** Copies the photo at [uri], made small, as the cover of every folder in [paths]. */
    fun setCover(context: Context, paths: List<String>, uri: Uri) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 256) sample *= 2
        val picture = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("That picture could not be read")
        val side = minOf(picture.width, picture.height)
        val square = Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, minOf(side, 256), minOf(side, 256), true)
        for (p in paths) {
            coverFile(context, p).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            covers.remove(p)
        }
        version++
    }

    fun clearCover(context: Context, paths: List<String>) {
        for (p in paths) { coverFile(context, p).delete(); covers.remove(p) }
        version++
    }
}

/** The symbol and cover choices for the folders in [paths], shown under their colour choice. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderLookPicker(paths: List<String>, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = FolderLooks.version
    val current = remember(version, paths) { paths.map { FolderLooks.role(context, it) ?: IconRole.FOLDER }.distinct().singleOrNull() }
    val hasCover = remember(version, paths) { paths.any { FolderLooks.cover(context, it) != null } }
    val set = LocalSkin.current.skin.layout.iconSet
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) { runCatching { FolderLooks.setCover(context, paths, uri) } }
            onDone()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Symbol", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, role, vector) in FolderLooks.symbols) {
                FilterChip(
                    selected = current == role,
                    onClick = { FolderLooks.setRole(context, paths, role); onDone() },
                    label = { Text(label) },
                    leadingIcon = {
                        val picture = rememberPackIcon(set, role)
                        if (picture != null) Image(picture, null, Modifier.size(20.dp)) else Icon(vector, null, Modifier.size(18.dp))
                    },
                )
            }
        }
        Text("Show what is inside", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        val preview = remember(version, paths) { paths.map { app.strata.browser.PreviewChoice.of(context, it) }.distinct().singleOrNull() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, value) in listOf("As usual" to null, "Show" to true, "Hide" to false)) {
                FilterChip(
                    selected = preview == value,
                    onClick = { app.strata.browser.PreviewChoice.set(context, paths, value); onDone() },
                    label = { Text(label) },
                )
            }
        }
        Text("Cover photo", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch("image/*") }) { Text(if (hasCover) "Change photo" else "Choose photo") }
            if (hasCover) TextButton(onClick = { FolderLooks.clearCover(context, paths); onDone() }) { Text("Remove photo") }
        }
    }
}
