package app.strata.vfs

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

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

/**
 * How a copy or move treats files it could not finish.
 * [resume] goes on from what an earlier, stopped run left: whole files are not copied again and a
 * half-written file is continued where the place allows it. [keepParts] is asked when the run is
 * stopped: true keeps the half-written file so the run can be resumed, false removes it.
 */
class TransferOptions(
    val resume: Boolean = false,
    val keepParts: () -> Boolean = { false },
)

data class OperationResult(
    val done: Int,
    val skipped: Int,
    val failed: List<Pair<String, String>>,
    /** The items that went to a place that was free, from where to where: the ones that can be taken back cleanly. */
    val placed: List<ChangeStep> = emptyList(),
)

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
        options: TransferOptions = TransferOptions(),
        onProgress: (Progress) -> Unit = {},
    ): OperationResult = transfer(sources, target, targetDir, move = false, onConflict, options, onProgress)

    suspend fun move(
        sources: List<Pair<FileSystem, String>>,
        target: FileSystem,
        targetDir: String,
        onConflict: suspend (FileEntry) -> ConflictChoice,
        options: TransferOptions = TransferOptions(),
        onProgress: (Progress) -> Unit = {},
    ): OperationResult = transfer(sources, target, targetDir, move = true, onConflict, options, onProgress)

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
        options: TransferOptions,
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
        val placed = mutableListOf<ChangeStep>()
        var done = 0
        var skipped = 0

        for ((fs, path) in sources) {
            currentCoroutineContext().ensureActive()
            val entry = fs.stat(path)
            if (entry == null) {
                // A move that is being gone on with has already taken some of its items away.
                if (move && options.resume) continue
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
                } else if (options.resume) {
                    // Going on with a stopped run: what is there came from that run. A folder is filled in,
                    // a file that is whole is left, anything else is written again. Nothing is asked twice.
                    // The old file stays until the new one is whole: copyTree swaps it in at the end.
                } else {
                    when (onConflict(existing)) {
                        ConflictChoice.SKIP -> { skipped++; continue }
                        ConflictChoice.KEEP_BOTH -> destName = freeName(target, targetDir, entry.name, entry.isDirectory)
                        // A file replacing a file leaves the old one where it is until the new one has arrived whole, so a
                        // copy that breaks off loses nothing. Only a folder in a file's place (or the other way) must go first.
                        ConflictChoice.REPLACE -> if (existing.isDirectory != entry.isDirectory) target.delete(existing.path)
                    }
                }
            }
            val destPath = Paths.join(targetDir, destName)
            // Free when nothing was there, or when it goes in beside what was.
            val free = existing == null || destName != entry.name
            try {
                if (move && fs.id == target.id && target.stat(destPath) == null && fs.moveFast(path, destPath)) {
                    val (f, b) = measure(target, destPath)
                    state.add(f, b, destName)
                } else if (move && fs.id == target.id && !entry.isDirectory && target.keepsPartFiles(destPath) &&
                    target.stat(destPath)?.isDirectory == false && moveOver(target, path, destPath)
                ) {
                    state.add(1, entry.size, destName)
                } else {
                    copyTree(fs, entry, target, destPath, state, options)
                    if (move) fs.delete(path)
                }
                done++
                if (free) placed += ChangeStep(path, destPath)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += path to (e.message ?: "Failed")
            }
        }
        state.finish()
        return OperationResult(done, skipped, failed, placed)
    }

    /**
     * Replaces the file at [destPath] by the one at [path], on the same storage and without copying. Stop can't come in
     * between; when a step fails both files are where they were. False if this move needs a copy.
     */
    private suspend fun moveOver(fs: FileSystem, path: String, destPath: String): Boolean = withContext(NonCancellable) {
        val part = partPath(destPath)
        if (!fs.moveFast(path, part)) return@withContext false
        try {
            fs.takePlace(part, destPath)
        } catch (e: Exception) {
            runCatching { fs.moveFast(part, path) }
            throw e
        }
        true
    }

    private suspend fun copyTree(
        src: FileSystem, entry: FileEntry, dst: FileSystem, destPath: String, state: Counter, options: TransferOptions,
    ) {
        currentCoroutineContext().ensureActive()
        if (entry.isDirectory) {
            if (dst.stat(destPath) == null) {
                dst.createDirectory(Paths.parent(destPath) ?: "/", Paths.name(destPath))
            }
            for (child in src.list(entry.path)) {
                copyTree(src, child, dst, Paths.join(destPath, child.name), state, options)
            }
        } else {
            state.current = entry.name
            if (options.resume) {
                val there = dst.stat(destPath)
                if (there != null && !there.isDirectory && sameFile(entry, there)) {
                    state.add(1, entry.size, entry.name)
                    return
                }
            }
            // Stopped by the person: what was written stays only if they mean to go on later. Broken off by a fault:
            // it stays, so a retry need not start over. What was there before stays either way, see putFile.
            val keep = { e: Exception -> e !is kotlinx.coroutines.CancellationException || options.keepParts() }
            dst.putFile(destPath, resumeUpTo = if (options.resume) entry.size else 0, keepPart = keep) { output, offset ->
                src.openInput(entry.path).use { input ->
                    var toSkip = offset
                    while (toSkip > 0) {
                        val skipped = input.skip(toSkip)
                        if (skipped <= 0) {
                            if (input.read() < 0) throw FileSystemException("${entry.name} is shorter than it was")
                            toSkip--
                        } else {
                            toSkip -= skipped
                        }
                    }
                    if (offset > 0) state.add(0, offset, entry.name)
                    var arrived = offset
                    val buf = ByteArray(bufferSize)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        arrived += n
                        state.add(0, n.toLong(), entry.name)
                    }
                    src.checkWhole(entry.path, entry.size, arrived)
                }
            }
            dst.setLastModified(destPath, entry.lastModified)
            state.add(1, 0, entry.name)
        }
    }

    /** True if [copy] looks like a finished copy of [source]: the same size, and the same time to within two seconds. */
    private fun sameFile(source: FileEntry, copy: FileEntry): Boolean =
        source.size == copy.size && kotlin.math.abs(source.lastModified - copy.lastModified) <= 2000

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
