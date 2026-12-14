package app.strata.browser

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * show, so the caller draws its usual folder.
 */
@Composable
internal fun FolderWithPreview(entry: FileEntry, tint: Color, box: Dp, fade: Float): Boolean {
    if (!FolderPreviews.supports(entry) || box < 32.dp) return false
    val px = with(LocalDensity.current) { (box * 0.62f).roundToPx() }
    val pictures = rememberFolderPictures(entry, px)
    if (pictures.isEmpty()) return false
    FolderWithPictures(pictures, tint, box, fade)
    return true
}

/** A folder drawn in [tint] with [pictures] (one or two, newest last) sticking out of it. */
@Composable
internal fun FolderWithPictures(pictures: List<ImageBitmap>, tint: Color, box: Dp, fade: Float = 1f) {
    val back = lerp(tint, Color.Black, 0.22f)
    val front = tint
    val shine = lerp(tint, Color.White, 0.25f)
    Box(Modifier.size(box), contentAlignment = Alignment.Center) {
        // The back of the folder, with its tab.
        Canvas(Modifier.size(box)) {
            val w = size.width
            val h = size.height
            val top = h * 0.16f
            val r = w * 0.07f
            val tab = Path().apply {
                moveTo(w * 0.09f, top + r)
                lineTo(w * 0.09f, top)
                quadraticTo(w * 0.09f, top - h * 0.06f, w * 0.15f, top - h * 0.06f)
                lineTo(w * 0.36f, top - h * 0.06f)
                lineTo(w * 0.44f, top)
                close()
            }
            drawPath(tab, back.copy(alpha = fade))
            drawRoundRect(back.copy(alpha = fade), Offset(w * 0.09f, top), Size(w * 0.82f, h * 0.68f), CornerRadius(r, r))
        }
        // What is inside, tilted like papers dropped in. The newest is in front.
        val one = pictures.size == 1
        val paper = box * (if (one) 0.62f else 0.5f)
        pictures.take(2).reversed().forEachIndexed { i, picture ->
            val last = i == pictures.take(2).lastIndex
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = fade,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = if (one) 0.dp else if (last) box * 0.06f else -box * 0.1f, y = -box * (if (one) 0.12f else 0.17f))
                    .rotate(if (one) 0f else if (last) 6f else -8f)
                    .size(paper, paper * 0.78f)
                    .shadow(2.dp, RoundedCornerShape(4.dp))
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.5.dp, Color.White.copy(alpha = 0.9f * fade), RoundedCornerShape(4.dp)),
            )
        }
        // The front of the folder over the lower half, lit a little at its top edge.
        Canvas(Modifier.size(box)) {
            val w = size.width
            val h = size.height
            val top = h * 0.47f
            val r = w * 0.07f
            drawRoundRect(
                Brush.verticalGradient(listOf(shine.copy(alpha = fade), front.copy(alpha = fade)), startY = top, endY = top + h * 0.2f),
                Offset(w * 0.08f, top),
                Size(w * 0.84f, h * 0.41f),
                CornerRadius(r, r),
            )
        }
    }
}
