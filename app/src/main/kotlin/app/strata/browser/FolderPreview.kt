package app.strata.browser

import app.strata.skin.IconSet
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.elevated.RoutingFileSystem
import app.strata.vfs.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Folders that show what is in them, as Windows' File Explorer does: the newest photos, videos or
 * PDFs inside stick out of the top of the folder, tilted a little, with the folder's front in
 * front of them. A folder with nothing that has a picture stays a plain folder.
 *
 * Only for folders on the phone itself. A folder is looked into once, off the main thread, and
 * what was found is kept while the folder stays unchanged.
 */
object FolderPreviews {
    private val found = LruCache<String, List<FileEntry>>(256)
    private val gate = Semaphore(2)

    /** Looks at no more than this many names in a folder, so a huge camera folder costs little. */
    private const val LOOK_AT = 400

    fun supports(entry: FileEntry): Boolean =
        entry.isDirectory && !RoutingFileSystem.needsHelper(entry.path) && !RoutingFileSystem.isRemote(entry.path)

    private fun key(entry: FileEntry) = "${entry.path}|${entry.lastModified}"

    fun cached(entry: FileEntry): List<FileEntry>? = found.get(key(entry))

    /** Up to [count] of the newest files inside that can be shown as pictures. */
    suspend fun look(entry: FileEntry, count: Int = 2): List<FileEntry> {
        found.get(key(entry))?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                val picks = runCatching {
                    val names = File(entry.path).list() ?: emptyArray()
                    names.asSequence()
                        .take(LOOK_AT)
                        .filter { !it.startsWith(".") }
                        .map { File(entry.path, it) }
                        .filter { it.isFile }
                        .map { FileEntry(it.path, it.name, false, it.length(), it.lastModified()) }
                        .filter { Thumbnails.supports(it) }
                        .sortedByDescending { it.lastModified }
                        .take(count)
                        .toList()
                }.getOrDefault(emptyList())
                found.put(key(entry), picks)
                picks
            }
        }
    }
}

/** The pictures for [entry]'s preview, once they are ready; empty while loading or when there are none. */
@Composable
private fun rememberFolderPictures(entry: FileEntry, px: Int): List<ImageBitmap> {
    val context: Context = LocalContext.current
    var pictures by remember(entry.path, entry.lastModified) { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    LaunchedEffect(entry.path, entry.lastModified, px) {
        val inside = FolderPreviews.look(entry)
        pictures = inside.mapNotNull { file ->
            val bucket = Thumbnails.bucket(px)
            Thumbnails.load(context.applicationContext, file, bucket, Thumbnails.key(file, bucket))?.asImageBitmap()
        }
    }
    return pictures
}

/**
 * A folder drawn in [tint] with what is inside peeking out of it, or null when there is nothing to
 * show, so the caller draws its usual folder. [set] is the skin's icon set, whose folder shape it keeps.
 */
@Composable
internal fun FolderWithPreview(entry: FileEntry, tint: Color, box: Dp, set: IconSet, fade: Float): Boolean {
    if (!FolderPreviews.supports(entry) || box < 32.dp) return false
    val px = with(LocalDensity.current) { (box * 0.62f).roundToPx() }
    val pictures = rememberFolderPictures(entry, px)
    if (pictures.isEmpty()) return false
    FolderWithPictures(pictures, tint, box, set, fade)
    return true
}

/**
 * A folder with [pictures] (one or two, newest last) tucked into it. It is the very folder shape every
 * other folder in the list is drawn with, the same size and colour, so a folder with pictures differs from
 * its neighbours only by what is inside: nothing rises above the row, and there is no shine of its own.
 */
@Composable
internal fun FolderWithPictures(pictures: List<ImageBitmap>, tint: Color, box: Dp, set: IconSet, fade: Float = 1f) {
    val glyph = FileKind.FOLDER.icon(set)
    // Outlined sets draw their folders as lines, so the pocket in front is a line too.
    val lines = set == IconSet.OUTLINED || set == IconSet.WINDOWS || set == IconSet.ELEVEN_FLAT || set == IconSet.WINDOWS_11
    val twoTone = set == IconSet.TWO_TONE
    val corner = when (set) {
        IconSet.SHARP -> 0f
        else -> 2f / 24f
    }
    val print = RoundedCornerShape(3.dp) // look: a drawn photo print
    Box(Modifier.size(box)) {
        // The back: the same folder as its neighbours, a shade deeper so the pocket in front reads.
        Icon(glyph, contentDescription = null, tint = (if (lines) tint else lerp(tint, Color.Black, 0.16f)).copy(alpha = fade), modifier = Modifier.matchParentSize())
        // The pictures stand inside the folder's body (in the 24-unit glyph: x 2 to 22, y 6 to 20), tilted a little.
        val shown = pictures.take(2)
        val one = shown.size == 1
        shown.reversed().forEachIndexed { i, picture ->
            val newest = i == shown.lastIndex
            val w = box * (if (one) 0.58f else 0.46f)
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = fade,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(
                        x = if (one) 0.dp else if (newest) box * 0.09f else -box * 0.09f,
                        y = box * (if (one || newest) 0.29f else 0.27f),
                    )
                    .rotate(if (one) 0f else if (newest) 5f else -6f)
                    .size(w, w * 0.8f)
                    .shadow(1.dp, print)
                    .clip(print)
                    .border(1.dp, Color.White.copy(alpha = 0.9f * fade), print),
            )
        }
        // The front of the folder over the lower part of its body, with the glyph's own corners.
        Canvas(Modifier.matchParentSize()) {
            val u = size.width / 24f
            val left = 2f * u
            val top = 12.5f * u
            val width = 20f * u
            val height = 7.5f * u
            val r = CornerRadius(corner * size.width, corner * size.width)
            when {
                lines -> {
                    drawRoundRect(Color.White.copy(alpha = 0.92f * fade), Offset(left, top), Size(width, height), r)
                    drawRoundRect(tint.copy(alpha = fade), Offset(left, top), Size(width, height), r, style = Stroke(width = 2f * u))
                }
                twoTone -> {
                    drawRoundRect(lerp(tint, Color.White, 0.7f).copy(alpha = fade), Offset(left, top), Size(width, height), r)
                    drawRoundRect(tint.copy(alpha = fade), Offset(left, top), Size(width, height), r, style = Stroke(width = 2f * u))
                }
                else -> {
                    drawRoundRect(tint.copy(alpha = fade), Offset(left, top), Size(width, height), r)
                    // A hairline of light along the pocket's top edge, the only depth it is given.
                    drawLine(lerp(tint, Color.White, 0.35f).copy(alpha = fade), Offset(left + r.x, top), Offset(left + width - r.x, top), strokeWidth = 0.6f * u)
                }
            }
        }
    }
}
