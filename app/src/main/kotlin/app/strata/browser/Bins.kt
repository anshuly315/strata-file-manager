package app.strata.browser

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import app.strata.vfs.Paths
import app.strata.vfs.Trash
import java.io.File

/**
 * The recycle bin: one hidden folder on the phone's storage and one on every memory card and USB drive that is in now,
 * since a file can only be moved into a bin on its own drive. Shown, restored from and emptied as one.
 */
object Bins {
    const val FOLDER = ".strata-recycle-bin"

    /** Said when a bin can't take a file. It is never deleted for good instead, because that isn't what was asked. */
    const val REFUSED = "The recycle bin can't take it, so it was left where it is. To remove it anyway, choose Delete for good"

    @Volatile private var cached: Pair<Long, List<String>> = 0L to emptyList()

    /** Where a volume is mounted, or null when Android doesn't say. */
    fun placeOf(v: StorageVolume): File? {
        if (android.os.Build.VERSION.SDK_INT >= 30) return v.directory
        return runCatching { v.javaClass.getMethod("getPathFile").invoke(v) as? File }.getOrNull()
            ?: v.uuid?.let { File("/storage/$it") }?.takeIf { it.exists() }
    }

    /** The bins of the cards and drives that are in and can be written to. Looked up at most once a second. */
    private fun onCards(context: Context): List<String> {
        val now = android.os.SystemClock.elapsedRealtime()
        cached.let { (at, bins) -> if (at > 0 && now - at < 1000) return bins }
        val found = runCatching {
            context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()
                .filter { !it.isPrimary && it.state == Environment.MEDIA_MOUNTED }
                .mapNotNull { v -> placeOf(v)?.let { Paths.join(it.absolutePath, FOLDER) } }
        }.getOrDefault(emptyList())
        cached = now to found
        return found
    }

    private fun own() = Paths.join(Environment.getExternalStorageDirectory().absolutePath, FOLDER)

    fun trash(context: Context): Trash = context.applicationContext.let { app -> Trash(own(), others = { onCards(app) }) }

    /** Every bin's folder, for jobs that must not run beside another one using them. */
    fun folders(context: Context): List<String> = listOf(own()) + onCards(context.applicationContext)
}
