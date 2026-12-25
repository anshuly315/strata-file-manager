package app.strata.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.graphics.pdf.PdfRenderer
import android.media.ThumbnailUtils
import android.os.ParcelFileDescriptor
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import app.strata.ops.Operations
import app.strata.tools.Tools
import app.strata.vfs.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

/**
 * Small pictures of photos, videos, apps and the first page of PDFs for the file list. Made off the main thread, a few
 * at a time, and kept in memory while there is room. Only for files stored on the phone itself.
 */
object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val gate = Semaphore(3)

    fun supports(entry: FileEntry): Boolean {
        if (entry.isDirectory || entry.size <= 0) return false
        val type = entry.extension
        if (type !in Tools.photoTypes && type !in Tools.videoTypes && type != "apk" && type != "pdf") return false
        if (!Operations.fs.needsCopyToOpen(entry.path)) return true
        // On a server or cloud: the service's own preview where it makes one, otherwise a small photo fetched whole.
        return app.strata.elevated.RoutingFileSystem.isRemote(entry.path) && app.strata.settings.AppSettings.cloudPreviews && type != "apk"
    }

    /** Photos up to this size are fetched whole for a preview when the service makes none. */
    private const val REMOTE_PHOTO_LIMIT = 10L shl 20

    /** Remote previews are kept on disk too, so scrolling back or opening the folder again costs nothing. */
    private fun diskFile(context: Context, key: String): File {
        val name = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(context.cacheDir, "cloud-previews").apply { mkdirs() }, "$name.img")
    }

    private suspend fun remote(context: Context, entry: FileEntry, px: Int, key: String): Bitmap? {
        // Nothing readable from an encrypted folder is ever kept on the phone: its previews live in memory only.
        val disk = if (app.strata.net.Unlocked.has(entry.path)) null else diskFile(context, key)
        if (disk?.isFile == true) return decode(disk.readBytes(), px)
        val made = runCatching { Operations.fs.thumbnail(entry.path, px) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: if (entry.extension in Tools.photoTypes && entry.size in 1..REMOTE_PHOTO_LIMIT) {
                Operations.fs.openInput(entry.path).use { it.readBytes() }
            } else {
                null
            }
            ?: return null
        val bitmap = decode(made, px) ?: return null
        // A small copy on disk, whatever size came down.
        if (disk != null) runCatching { disk.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
        return bitmap
    }

    private fun decode(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = runCatching {
            when (ExifInterface(java.io.ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        return if (turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
    }

    /** Rows and tiles share a few sizes, so a picture made for one is reused by the next. */
    fun bucket(px: Int): Int = when (app.strata.settings.AppSettings.pictureQuality) {
        0 -> if (px <= 160) 96 else 192
        2 -> when {
            px <= 128 -> 192
            px <= 256 -> 384
            else -> 640
        }
        else -> usual(px)
    }

    private fun usual(px: Int): Int = when {
        px <= 128 -> 128
        px <= 256 -> 256
        else -> 384
    }

    fun key(entry: FileEntry, px: Int): String = "${entry.path}|${entry.lastModified}|${entry.size}|$px"

    fun cached(key: String): Bitmap? = cache.get(key)

    suspend fun load(context: Context, entry: FileEntry, px: Int, key: String): Bitmap? {
        cache.get(key)?.let { return it }
        if (key in failed) return null
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                // MiXplorer's empty .nothumbnail file: the files of that folder keep their plain icons.
                if (withoutPictures(entry.path)) return@withContext null
                val made = try {
                    if (Operations.fs.needsCopyToOpen(entry.path)) remote(context, entry, px, key) else when (entry.extension) {
                        "apk" -> appIcon(context, entry.path, px)
                        "pdf" -> pdfPage(entry.path, px)
                        in Tools.videoTypes -> videoFrame(entry.path, px)
                        else -> picture(entry.path, px)
                    }
                } catch (_: Throwable) {
                    // Includes running out of memory on a huge picture: the plain icon stays.
                    null
                }
                if (made == null) failed += key else cache.put(key, made)
                made
            }
        }
    }

    private val plainFolders = LruCache<String, Pair<Long, Boolean>>(64)

    private fun withoutPictures(path: String): Boolean {
        if (!FolderDots.supports(path)) return false
        val folder = File(path).parentFile ?: return false
        val changed = folder.lastModified()
        plainFolders.get(folder.path)?.let { (at, plain) -> if (at == changed) return plain }
        return File(folder, ".nothumbnail").exists().also { plainFolders.put(folder.path, changed to it) }
    }

    private fun picture(path: String, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        // Keep the shorter side at least as large as the tile, so a cropped tile stays sharp.
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = try {
            when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }
        return if (turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
    }

    private fun videoFrame(path: String, px: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return ThumbnailUtils.createVideoThumbnail(File(path), Size(px, px), null)
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.frameAtTime?.let { frame ->
                val scale = px.toFloat() / minOf(frame.width, frame.height)
                if (scale >= 1f) frame else Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** The first page of a PDF, on white like paper, as wide as the tile. Locked PDFs keep the plain icon. */
    private fun pdfPage(path: String, px: Int): Bitmap? {
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            app.strata.tools.Pdfs.open(File(path), fd).use { renderer ->
                if (renderer.pageCount < 1) return null
                renderer.openPage(0).use { page ->
                    val width = px
                    val height = (px.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(px / 2, px * 2)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                }
            }
        }
    }

    private fun appIcon(context: Context, path: String, px: Int): Bitmap? {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(path, 0)?.applicationInfo ?: return null
        // The icon lives inside the file, so the app's "installed" paths must point at it.
        info.sourceDir = path
        info.publicSourceDir = path
        return info.loadIcon(pm).toBitmap(px, px)
    }
}

/** The thumbnail for [entry] at about [size], or null while it is being made or when there is none. */
@Composable
fun rememberThumbnail(entry: FileEntry, size: Dp): ImageBitmap? {
    if (!Thumbnails.supports(entry) || !ViewTuning.thumbnails) return null
    val context = LocalContext.current
    val px = Thumbnails.bucket(with(LocalDensity.current) { size.roundToPx() })
    val key = Thumbnails.key(entry, px)
    var bitmap by remember(key) { mutableStateOf(Thumbnails.cached(key)) }
    LaunchedEffect(key) {
        if (bitmap == null) bitmap = Thumbnails.load(context.applicationContext, entry, px, key)
    }
    return remember(bitmap) { bitmap?.asImageBitmap() }
}
