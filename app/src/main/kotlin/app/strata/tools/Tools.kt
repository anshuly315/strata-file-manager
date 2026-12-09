package app.strata.tools

import app.strata.ops.OperationScope
import app.strata.vfs.Archives
import app.strata.vfs.FileEntry
import app.strata.vfs.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/** The screens Strata opens files in itself. Everything else goes to another app. */
enum class BuiltIn { ARCHIVE, EDITOR, APK, PHOTO, VIDEO }

object Tools {
    val apkTypes = setOf("apk", "apks", "xapk", "apkm")
    /** Pictures Android can decode itself. */
    val photoTypes = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
    /** Videos Android's own player usually plays. */
    val videoTypes = setOf("mp4", "m4v", "mkv", "webm", "3gp", "mov")

    /** Where a tap on [entry] leads inside Strata, or null if it belongs to another app. */
    fun builtInFor(entry: FileEntry): BuiltIn? = when {
        entry.isDirectory -> null
        entry.extension in apkTypes -> BuiltIn.APK
        Archives.canOpen(entry.name) -> BuiltIn.ARCHIVE
        entry.extension in TextFiles.editable -> BuiltIn.EDITOR
        entry.extension in photoTypes -> BuiltIn.PHOTO
        entry.extension in videoTypes -> BuiltIn.VIDEO
        else -> null
    }

}

/**
 * Unpacks [archive] into a new folder in [parent] named after the archive.
 * Runs as a queued operation and returns its closing message.
 */
suspend fun OperationScope.extractArchive(archive: File, parent: String, only: Set<String>? = null, totalBytes: Long = 0): String {
    val context = currentCoroutineContext()
    return withContext(Dispatchers.IO) {
        val base = Archives.baseName(archive.name)
        var target = File(parent, base)
        var n = 2
        // Never unpack over something that is already there.
        while (target.exists()) target = File(parent, "$base (${n++})")
        val count = Archives.extract(archive, target, only, totalBytes, isCancelled = { !context.isActive }, onProgress = report)
        "Extracted ${if (count == 1) "1 file" else "$count files"} into ${target.name}"
    }
}
