package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** What to do when the target already has an item with the same name. */
enum class ConflictChoice { SKIP, REPLACE, KEEP_BOTH }

data class Progress(
    val filesDone: Int,
    val filesTotal: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
    val currentName: String,
) {
    val fraction: Float get() = if (bytesTotal <= 0) 0f else (bytesDone.toFloat() / bytesTotal).coerceIn(0f, 1f)
}

data class OperationResult(val done: Int, val skipped: Int, val failed: List<Pair<String, String>>)

/**
 * Copy, move and delete across any two [FileSystem]s, with progress, cancellation
 * (cancel the coroutine) and a conflict callback.
 */
class FileOperations(
    private val bufferSize: Int = 256 * 1024,
) {
    suspend fun copy(
        sources: List<Pair<FileSystem, String>>,
        target: FileSystem,
        targetDir: String,
        onConflict: suspend (FileEntry) -> ConflictChoice,
        onProgress: (Progress) -> Unit = {},
    ): OperationResult = transfer(sources, target, targetDir, move = false, onConflict, onProgress)

    suspend fun move(
        sources: List<Pair<FileSystem, String>>,
        target: FileSystem,
        targetDir: String,
        onConflict: suspend (FileEntry) -> ConflictChoice,
        onProgress: (Progress) -> Unit = {},
    ): OperationResult = transfer(sources, target, targetDir, move = true, onConflict, onProgress)

    suspend fun delete(
        items: List<Pair<FileSystem, String>>,
        onProgress: (Progress) -> Unit = {},
    ): OperationResult {
        val failed = mutableListOf<Pair<String, String>>()
        var done = 0
        items.forEachIndexed { i, (fs, path) ->
            currentCoroutineContext().ensureActive()
            onProgress(Progress(i, items.size, i.toLong(), items.size.toLong(), Paths.name(path)))
            try {
                fs.delete(path)
                done++
            } catch (e: Exception) {
                failed += path to (e.message ?: "Delete failed")
            }
        }
        onProgress(Progress(items.size, items.size, items.size.toLong(), items.size.toLong(), ""))
        return OperationResult(done, 0, failed)
    }

    private suspend fun transfer(
        sources: List<Pair<FileSystem, String>>,
        target: FileSystem,
        targetDir: String,
        move: Boolean,
        onConflict: suspend (FileEntry) -> ConflictChoice,
        onProgress: (Progress) -> Unit,
    ): OperationResult {
        for ((fs, path) in sources) {
            if (fs.id == target.id && Paths.isInside(targetDir, path)) {
                throw FileSystemException("Can't put ${Paths.name(path)} inside itself")
            }
        }
        // Measure first so progress is meaningful.
        var filesTotal = 0
        var bytesTotal = 0L
        for ((fs, path) in sources) {
            val (f, b) = measure(fs, path)
            filesTotal += f
            bytesTotal += b
        }
        val state = Counter(filesTotal, bytesTotal, onProgress)
        val failed = mutableListOf<Pair<String, String>>()
        var done = 0
        var skipped = 0

        for ((fs, path) in sources) {
            currentCoroutineContext().ensureActive()
            val entry = fs.stat(path)
            if (entry == null) {
                failed += path to "No longer exists"
                continue
            }
            var destName = entry.name
            val existing = target.stat(Paths.join(targetDir, destName))
            if (existing != null) {
                if (fs.id == target.id && Paths.normalize(existing.path) == Paths.normalize(entry.path)) {
                    // Pasting into the same folder: always keep both.
                    if (move) { skipped++; continue }
                    destName = freeName(target, targetDir, entry.name, entry.isDirectory)
                } else {
                    when (onConflict(existing)) {
                        ConflictChoice.SKIP -> { skipped++; continue }
                        ConflictChoice.KEEP_BOTH -> destName = freeName(target, targetDir, entry.name, entry.isDirectory)
                        ConflictChoice.REPLACE -> if (!(existing.isDirectory && entry.isDirectory)) target.delete(existing.path)
                    }
                }
            }
            val destPath = Paths.join(targetDir, destName)
            try {
                if (move && fs.id == target.id && target.stat(destPath) == null && fs.moveFast(path, destPath)) {
                    val (f, b) = measure(target, destPath)
                    state.add(f, b, destName)
                } else {
                    copyTree(fs, entry, target, destPath, state)
                    if (move) fs.delete(path)
                }
                done++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += path to (e.message ?: "Failed")
            }
        }
        state.finish()
        return OperationResult(done, skipped, failed)
    }

    private suspend fun copyTree(src: FileSystem, entry: FileEntry, dst: FileSystem, destPath: String, state: Counter) {
        currentCoroutineContext().ensureActive()
        if (entry.isDirectory) {
            if (dst.stat(destPath) == null) {
                dst.createDirectory(Paths.parent(destPath) ?: "/", Paths.name(destPath))
            }
            for (child in src.list(entry.path)) {
                copyTree(src, child, dst, Paths.join(destPath, child.name), state)
            }
        } else {
            state.current = entry.name
            src.openInput(entry.path).use { input ->
                dst.openOutput(destPath).use { output ->
                    val buf = ByteArray(bufferSize)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        state.add(0, n.toLong(), entry.name)
                    }
                }
            }
            dst.setLastModified(destPath, entry.lastModified)
            state.add(1, 0, entry.name)
        }
    }

    private suspend fun measure(fs: FileSystem, path: String): Pair<Int, Long> {
        val e = fs.stat(path) ?: return 0 to 0L
        if (!e.isDirectory) return 1 to e.size
        var files = 0
        var bytes = 0L
        for (child in fs.list(path)) {
            val (f, b) = measure(fs, child.path)
            files += f
            bytes += b
        }
        return files to bytes
    }

    private suspend fun freeName(fs: FileSystem, dir: String, name: String, isDirectory: Boolean): String {
        var n = 2
        while (true) {
            val candidate = Paths.numbered(name, n, isDirectory)
            if (fs.stat(Paths.join(dir, candidate)) == null) return candidate
            n++
        }
    }

    private class Counter(val filesTotal: Int, val bytesTotal: Long, val sink: (Progress) -> Unit) {
        var files = 0
        var bytes = 0L
        var current = ""
        private var lastEmit = 0L

        fun add(f: Int, b: Long, name: String) {
            files += f
            bytes += b
            current = name
            val now = System.nanoTime()
            if (f > 0 || now - lastEmit > 100_000_000L) {
                lastEmit = now
                sink(Progress(files, filesTotal, bytes, bytesTotal, current))
            }
        }

        fun finish() = sink(Progress(files, filesTotal, bytes, bytesTotal, ""))
    }
}
