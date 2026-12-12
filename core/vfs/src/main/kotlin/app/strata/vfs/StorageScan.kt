package app.strata.vfs

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest
import java.util.PriorityQueue

data class CategoryTotal(val count: Int = 0, val bytes: Long = 0)

/** What one walk over the phone's storage found. Hidden files and folders are left out. */
data class StorageScan(
    val fileCount: Int = 0,
    val totalBytes: Long = 0,
    val totals: Map<Category, CategoryTotal> = emptyMap(),
    /** Every file of each category, newest first. */
    val byCategory: Map<Category, List<FileEntry>> = emptyMap(),
    /** The most recently changed files of any kind, newest first. */
    val recent: List<FileEntry> = emptyList(),
    /** The biggest files of any kind, biggest first. */
    val largest: List<FileEntry> = emptyList(),
    /** Files in a downloads folder that haven't changed for a long time, oldest first. */
    val oldDownloads: List<FileEntry> = emptyList(),
    /** Groups of files that share a size, and so might be copies of each other. */
    val sameSize: List<List<FileEntry>> = emptyList(),
    /** Folders with nothing in them, Android's own standard folders left out. */
    val emptyFolders: List<FileEntry> = emptyList(),
    /** Empty files and unfinished downloads or temporary files left behind. */
    val leftovers: List<FileEntry> = emptyList(),
) {
    fun total(category: Category): CategoryTotal = totals[category] ?: CategoryTotal()
}

object StorageScanner {
    const val RECENT_COUNT = 40
    const val LARGEST_COUNT = 60
    /** Smaller files are not worth hunting for copies of. */
    const val MIN_DUPLICATE_BYTES = 100L * 1024
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val SAMPLE_BYTES = 16 * 1024

    /** Folders Android and apps expect at the top of storage, kept even when empty. */
    private val standardFolders = setOf(
        "alarms", "android", "audiobooks", "dcim", "documents", "download", "movies", "music", "notifications",
        "pictures", "podcasts", "recordings", "ringtones",
    )

    /** Endings of files a download or an app left half-done. */
    private val leftoverEndings = setOf("tmp", "temp", "crdownload", "part", "partial", "download", "opdownload")

    /** True for a file nothing needs: empty, or an unfinished download or temporary file. */
    fun isLeftover(entry: FileEntry): Boolean =
        entry.size == 0L || entry.extension in leftoverEndings || entry.name.endsWith("~") || entry.name.equals("Thumbs.db", ignoreCase = true)

    /**
     * Walks [roots] and sorts what it finds. Folders in [skip] (absolute paths) are not entered,
     * nor are hidden folders or links. [downloads] are the folders whose old files get listed.
     */
    fun scan(
        roots: List<File>,
        skip: Set<String> = emptySet(),
        downloads: List<File> = emptyList(),
        now: Long = System.currentTimeMillis(),
        oldAfterDays: Int = 90,
        isCancelled: () -> Boolean = { false },
    ): StorageScan {
        var count = 0
        var bytes = 0L
        val counts = IntArray(Category.entries.size)
        val sizes = LongArray(Category.entries.size)
        val lists = Category.entries.associateWith { ArrayList<FileEntry>() }
        val recent = PriorityQueue<FileEntry>(compareBy { it.lastModified })
        val largest = PriorityQueue<FileEntry>(compareBy { it.size })
        val old = ArrayList<FileEntry>()
        val bySize = HashMap<Long, MutableList<FileEntry>>()
        val empty = ArrayList<FileEntry>()
        val leftover = ArrayList<FileEntry>()
        val rootPaths = roots.map { it.absolutePath }.toSet()
        val downloadPaths = downloads.map { it.absolutePath.trimEnd('/') + "/" }
        val oldBefore = now - oldAfterDays * DAY_MS

        val pending = ArrayDeque<File>()
        pending.addAll(roots)
        while (pending.isNotEmpty()) {
            if (isCancelled()) break
            val dir = pending.removeLast()
            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir.absolutePath !in rootPaths) {
                val atTop = dir.parentFile?.absolutePath in rootPaths
                if (!(atTop && dir.name.lowercase() in standardFolders)) {
                    empty += FileEntry(dir.absolutePath, dir.name, true, 0, dir.lastModified())
                }
            }
            for (child in children) {
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (child.absolutePath in skip || isLink(child)) continue
                    pending.addLast(child)
                    continue
                }
                if (!child.isFile) continue
                val entry = FileEntry(child.absolutePath, name, false, child.length(), child.lastModified())
                count++
                bytes += entry.size
                FileTypes.category(entry.extension)?.let { category ->
                    counts[category.ordinal]++
                    sizes[category.ordinal] += entry.size
                    lists.getValue(category).add(entry)
                }
                recent.add(entry)
                if (recent.size > RECENT_COUNT) recent.poll()
                largest.add(entry)
                if (largest.size > LARGEST_COUNT) largest.poll()
                if (entry.lastModified in 1 until oldBefore && downloadPaths.any { entry.path.startsWith(it) }) old.add(entry)
                if (isLeftover(entry)) leftover += entry
                if (entry.size >= MIN_DUPLICATE_BYTES) bySize.getOrPut(entry.size) { ArrayList(1) }.add(entry)
            }
        }
        return StorageScan(
            fileCount = count,
            totalBytes = bytes,
            totals = Category.entries.associateWith { CategoryTotal(counts[it.ordinal], sizes[it.ordinal]) },
            byCategory = lists.mapValues { (_, files) -> files.sortedByDescending { it.lastModified } },
            recent = recent.sortedByDescending { it.lastModified },
            largest = largest.sortedByDescending { it.size },
            oldDownloads = old.sortedBy { it.lastModified },
            sameSize = bySize.values.filter { it.size > 1 }.sortedByDescending { it.first().size },
            emptyFolders = empty.sortedBy { it.path.lowercase() },
            leftovers = leftover.sortedByDescending { it.size },
        )
    }

    /**
     * Finds true copies among [sameSize] groups by comparing contents: a quick sample of each
     * file first, then a full checksum of the ones that still look alike. Biggest groups first.
     * [onProgress] gets a value from 0 to 1.
     */
    fun duplicates(
        sameSize: List<List<FileEntry>>,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
    ): List<List<FileEntry>> {
        val result = ArrayList<List<FileEntry>>()
        val totalBytes = sameSize.sumOf { group -> group.sumOf { it.size } }.coerceAtLeast(1)
        var doneBytes = 0L
        for (group in sameSize) {
            if (isCancelled()) break
            val alike = group.groupBy { sample(it) }.filter { (key, files) -> key != null && files.size > 1 }.values
            for (candidates in alike) {
                if (isCancelled()) break
                candidates.groupBy { checksum(it, isCancelled) }
                    .filter { (key, files) -> key != null && files.size > 1 }
                    .values
                    .forEach { copies -> result.add(copies.sortedBy { it.lastModified }) }
            }
            doneBytes += group.sumOf { it.size }
            onProgress(doneBytes.toFloat() / totalBytes)
        }
        return result.sortedByDescending { it.first().size * (it.size - 1) }
    }

    /** A fingerprint of the start, middle and end of the file; null if it can't be read. */
    private fun sample(entry: FileEntry): String? = try {
        RandomAccessFile(entry.path, "r").use { file ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(SAMPLE_BYTES)
            val length = file.length()
            for (offset in longArrayOf(0, (length - SAMPLE_BYTES) / 2, length - SAMPLE_BYTES)) {
                file.seek(offset.coerceAtLeast(0))
                val read = file.read(buffer)
                if (read > 0) digest.update(buffer, 0, read)
            }
            hex(digest.digest())
        }
    } catch (_: Exception) {
        null
    }

    private fun checksum(entry: FileEntry, isCancelled: () -> Boolean): String? = try {
        File(entry.path).inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(256 * 1024)
            while (true) {
                if (isCancelled()) return null
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
            hex(digest.digest())
        }
    } catch (_: Exception) {
        null
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun isLink(file: File): Boolean = try {
        Files.isSymbolicLink(file.toPath())
    } catch (_: Exception) {
        false
    }
}
