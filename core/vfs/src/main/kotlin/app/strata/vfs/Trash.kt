package app.strata.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** One item in the recycle bin. */
data class TrashItem(
    val id: String,
    /** Where the item lived before it was deleted. */
    val originalPath: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    /** When it was moved to the bin, epoch milliseconds. */
    val deletedAt: Long,
) {
    /** Path of the stored copy inside the bin, set by [Trash]. */
    var storedPath: String = ""
        internal set
}

/**
 * A recycle bin kept in a hidden folder at the top of a storage volume, so that
 * binning a file is a rename on the same volume and takes no extra space.
 *
 * Layout: `<root>/files/<id>` holds the item, `<root>/info/<id>` holds its record.
 */
class Trash(rootDir: String, private val now: () -> Long = System::currentTimeMillis) {
    private val files = File(rootDir, "files")
    private val info = File(rootDir, "info")

    /** True if [path] is on the bin's side of things and must not be binned again. */
    fun contains(path: String): Boolean =
        File(path).absoluteFile.toPath().normalize().startsWith(files.parentFile.absoluteFile.toPath().normalize())

    /** Moves [path] into the bin. Returns false if it could not be moved (e.g. another volume). */
    suspend fun put(path: String): Boolean = bin(path) != null

    /** Like [put], but gives the item's number in the bin, to take just this one out again; null if it could not be moved. */
    suspend fun bin(path: String): String? = withContext(Dispatchers.IO) {
        val source = File(path)
        if (!source.exists()) return@withContext null
        files.mkdirs()
        info.mkdirs()
        File(files.parentFile, ".nomedia").createNewFile()
        val id = UUID.randomUUID().toString()
        val isDir = source.isDirectory
        val size = if (isDir) source.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else source.length()
        val record = listOf(source.absolutePath, isDir.toString(), size.toString(), now().toString()).joinToString("\n")
        val infoFile = File(info, id)
        infoFile.writeText(record)
        if (source.renameTo(File(files, id))) {
            id
        } else {
            infoFile.delete()
            null
        }
    }

    suspend fun list(): List<TrashItem> = withContext(Dispatchers.IO) {
        info.listFiles().orEmpty().mapNotNull { read(it) }.sortedByDescending { it.deletedAt }
    }

    /**
     * Puts an item back where it was. If something else now has that name, the restored
     * item gets a numbered name. Returns the path it was restored to.
     */
    suspend fun restore(item: TrashItem): String = withContext(Dispatchers.IO) {
        val stored = File(files, item.id)
        if (!stored.exists()) {
            File(info, item.id).delete()
            throw FileSystemException("${item.name} is no longer in the recycle bin")
        }
        val original = File(item.originalPath)
        val parent = original.parentFile ?: throw FileSystemException("Can't restore ${item.name}")
        parent.mkdirs()
        var target = original
        var n = 2
        while (target.exists()) {
            target = File(parent, Paths.numbered(item.name, n++, item.isDirectory))
        }
        if (!stored.renameTo(target)) throw FileSystemException("Couldn't restore ${item.name}")
        File(info, item.id).delete()
        target.absolutePath
    }

    suspend fun delete(item: TrashItem) = withContext(Dispatchers.IO) {
        File(files, item.id).deleteRecursively()
        File(info, item.id).delete()
        Unit
    }

    suspend fun empty() = withContext(Dispatchers.IO) {
        files.listFiles().orEmpty().forEach { it.deleteRecursively() }
        info.listFiles().orEmpty().forEach { it.delete() }
    }

    /** Removes items binned more than [days] days ago. Returns how many were removed. */
    suspend fun purgeOlderThan(days: Int): Int {
        val cutoff = now() - days * 24L * 60 * 60 * 1000
        val old = list().filter { it.deletedAt < cutoff }
        old.forEach { delete(it) }
        return old.size
    }

    /**
     * Removes the items binned longest ago until what is left takes at most [maxBytes]. Items from the last day always
     * stay, so a delete can be taken back even when it is larger than the whole bin. Returns how many were removed.
     */
    suspend fun trimTo(maxBytes: Long): Int {
        val items = list()
        var total = items.sumOf { it.size }
        var removed = 0
        for (item in items.asReversed()) {
            if (total <= maxBytes || item.deletedAt > now() - 24L * 60 * 60 * 1000) break
            delete(item)
            total -= item.size
            removed++
        }
        return removed
    }

    private fun read(infoFile: File): TrashItem? {
        val lines = try {
            infoFile.readLines()
        } catch (_: Exception) {
            return null
        }
        if (lines.size < 4) return null
        val stored = File(files, infoFile.name)
        if (!stored.exists()) {
            infoFile.delete()
            return null
        }
        return TrashItem(
            id = infoFile.name,
            originalPath = lines[0],
            name = File(lines[0]).name,
            isDirectory = lines[1].toBoolean(),
            size = lines[2].toLongOrNull() ?: 0,
            deletedAt = lines[3].toLongOrNull() ?: 0,
        ).also { it.storedPath = stored.absolutePath }
    }
}
