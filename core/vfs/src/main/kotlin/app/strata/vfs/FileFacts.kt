package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.security.MessageDigest

/** What a selection adds up to. */
data class Totals(val files: Int = 0, val folders: Int = 0, val bytes: Long = 0) {
    operator fun plus(other: Totals) = Totals(files + other.files, folders + other.folders, bytes + other.bytes)
}

object FileFacts {
    val algorithms = listOf("MD5", "SHA-1", "SHA-256")

    /**
     * Counts everything under [entries] (the entries themselves included). Folders that can't be
     * opened count as empty; links to folders are not followed. [onUpdate] gets running totals.
     */
    suspend fun measure(fs: FileSystem, entries: List<FileEntry>, onUpdate: (Totals) -> Unit = {}): Totals {
        var total = Totals()
        var sinceUpdate = 0
        val waiting = ArrayDeque(entries)
        while (waiting.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val entry = waiting.removeLast()
            if (entry.isDirectory) {
                total += Totals(folders = 1)
                if (!entry.isSymlink) {
                    try {
                        waiting.addAll(fs.list(entry.path))
                    } catch (_: FileSystemException) {
                    }
                }
            } else {
                total += Totals(files = 1, bytes = entry.size)
            }
            if (++sinceUpdate >= 200) {
                sinceUpdate = 0
                onUpdate(total)
            }
        }
        onUpdate(total)
        return total
    }

    /**
     * MD5, SHA-1 and SHA-256 of a stream in one pass, as lower-case hex by algorithm name.
     * Returns null if [isCancelled] turns true on the way. Closes nothing.
     */
    fun checksums(input: InputStream, isCancelled: () -> Boolean = { false }, onProgress: (Long) -> Unit = {}): Map<String, String>? {
        val digests = algorithms.map { MessageDigest.getInstance(it) }
        val buffer = ByteArray(256 * 1024)
        var done = 0L
        while (true) {
            if (isCancelled()) return null
            val n = input.read(buffer)
            if (n < 0) break
            digests.forEach { it.update(buffer, 0, n) }
            done += n
            onProgress(done)
        }
        return algorithms.zip(digests) { name, digest -> name to digest.digest().joinToString("") { "%02x".format(it) } }.toMap(LinkedHashMap())
    }
}
