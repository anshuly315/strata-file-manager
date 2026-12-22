package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * A list of everything under [root], made once and kept, so a search by name, kind, size or date
 * answers at once instead of walking the storage. It is a picture of one moment ([builtAt]): files
 * made or removed since are caught by the walk that still follows an indexed search.
 */
class FileIndex(val root: String, val builtAt: Long, val entries: List<FileEntry>) {
    /** Folders holding a ".nosearch" file: searches pass them over, with everything in them. */
    private val noSearch: Set<String> = entries.filter { !it.isDirectory && it.name == NO_SEARCH }.mapNotNull { Paths.parent(it.path) }.toSet()

    fun covers(path: String): Boolean {
        val p = Paths.normalize(path)
        val r = Paths.normalize(root)
        return p == r || p.startsWith(r.trimEnd('/') + "/")
    }

    /**
     * What a search from [from] would find, by the same rules as the walk: hidden folders are not
     * looked into unless the query takes hidden items, nor are ".nosearch" folders below [from].
     */
    fun search(from: String, query: SearchQuery, skip: (String) -> Boolean = { false }): Sequence<FileEntry> {
        val base = Paths.normalize(from).trimEnd('/') + "/"
        return entries.asSequence().filter { entry ->
            if (!entry.path.startsWith(base)) return@filter false
            val inner = entry.path.substring(base.length)
            if (!query.includeHidden && inner.split('/').any { it.startsWith(".") }) return@filter false
            if (query.respectNoSearch && noSearch.isNotEmpty() && blocked(entry.path, base)) return@filter false
            query.matches(entry) && !skip(entry.path)
        }
    }

    private fun blocked(path: String, base: String): Boolean {
        var parent = Paths.parent(path)
        while (parent != null && parent.length >= base.length) {
            if (parent in noSearch) return true
            parent = Paths.parent(parent)
        }
        return false
    }

    fun save(file: File) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        DataOutputStream(GZIPOutputStream(part.outputStream().buffered(), 64 * 1024)).use { out ->
            out.writeInt(MAGIC)
            out.writeUTF(root)
            out.writeLong(builtAt)
            out.writeInt(entries.size)
            // Paths are written as what they add to the one before, which is most of the saving.
            var last = ""
            for (e in entries) {
                var same = 0
                val max = minOf(last.length, e.path.length, 0xFFFF)
                while (same < max && last[same] == e.path[same]) same++
                out.writeShort(same)
                val rest = e.path.substring(same).toByteArray(Charsets.UTF_8)
                out.writeInt(rest.size)
                out.write(rest)
                out.writeBoolean(e.isDirectory)
                out.writeLong(e.size)
                out.writeLong(e.lastModified)
                last = e.path
            }
        }
        if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
    }

    companion object {
        private const val MAGIC = 0x53494458 // "SIDX"

        /** Reads an index back, or null if the file is missing, damaged or from another version. */
        fun load(file: File): FileIndex? = try {
            DataInputStream(GZIPInputStream(file.inputStream().buffered(), 64 * 1024)).use { input ->
                if (input.readInt() != MAGIC) return null
                val root = input.readUTF()
                val builtAt = input.readLong()
                val count = input.readInt()
                val list = ArrayList<FileEntry>(count)
                var last = ""
                repeat(count) {
                    val same = input.readUnsignedShort()
                    val rest = ByteArray(input.readInt())
                    input.readFully(rest)
                    val path = last.substring(0, same) + String(rest, Charsets.UTF_8)
                    val dir = input.readBoolean()
                    val size = input.readLong()
                    val time = input.readLong()
                    list += FileEntry(path, Paths.name(path), dir, size, time)
                    last = path
                }
                FileIndex(root, builtAt, list)
            }
        } catch (_: Exception) {
            null
        }

        /**
         * Walks everything under [root], hidden folders too, and lists it. [skip] leaves a path and
         * all below it out (the recycle bin, other apps' private folders). [onCount] hears how far it is.
         */
        suspend fun build(
            fs: FileSystem,
            root: String,
            now: Long = System.currentTimeMillis(),
            skip: (String) -> Boolean = { false },
            onCount: (Int) -> Unit = {},
        ): FileIndex {
            val found = ArrayList<FileEntry>()
            val pending = ArrayDeque<String>()
            pending.addLast(Paths.normalize(root))
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val dir = pending.removeFirst()
                val children = try {
                    fs.list(dir)
                } catch (_: Exception) {
                    continue
                }
                for (child in children) {
                    if (skip(child.path)) continue
                    // Only what a search needs is kept, so a big storage stays light in memory.
                    found += FileEntry(child.path, child.name, child.isDirectory, child.size, child.lastModified)
                    if (child.isDirectory && !child.isSymlink) pending.addLast(child.path)
                }
                onCount(found.size)
            }
            // Sorted by path: neighbours share their beginnings, which the saved file makes use of.
            found.sortBy { it.path }
            return FileIndex(Paths.normalize(root), now, found)
        }
    }
}
