package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs

/** How two folders are brought in line. */
enum class SyncMode(val label: String, val detail: String) {
    ONE_WAY("Copy new and changed files across", "Files missing or older on the other side are copied there. Nothing is deleted."),
    BOTH_WAYS("Both ways", "Each side gets what it lacks, and the newer copy of a changed file wins. Nothing is deleted."),
    MIRROR("Make the other side the same", "The other side becomes an exact copy: changed files are replaced and anything extra there is deleted."),
}

/** One thing a sync does. */
data class SyncStep(
    val kind: Kind,
    val fromFs: FileSystem?,
    val from: String?,
    val toFs: FileSystem,
    val to: String,
    val size: Long = 0,
    val time: Long = 0,
) {
    enum class Kind { MAKE_FOLDER, COPY, DELETE }
}

/** What a sync would do, worked out before anything changes. */
data class SyncPlan(val steps: List<SyncStep>, val clashes: List<String>) {
    val copies: Int get() = steps.count { it.kind == SyncStep.Kind.COPY }
    val deletes: Int get() = steps.count { it.kind == SyncStep.Kind.DELETE }
    val bytes: Long get() = steps.filter { it.kind == SyncStep.Kind.COPY }.sumOf { it.size }
    val isEmpty: Boolean get() = steps.isEmpty()
}

/**
 * Compares two folders, on any two file systems, and copies (or deletes) what makes them match. Two files count
 * as the same when their sizes match and their times are within two seconds (memory cards keep times to two
 * seconds). Copies keep the source's time, so the next sync sees them as the same.
 */
class FolderSync(private val bufferSize: Int = 256 * 1024) {

    suspend fun plan(a: FileSystem, aRoot: String, b: FileSystem, bRoot: String, mode: SyncMode): SyncPlan {
        val steps = ArrayList<SyncStep>()
        val clashes = ArrayList<String>()
        compare(a, Paths.normalize(aRoot), b, Paths.normalize(bRoot), mode, steps, clashes, "")
        return SyncPlan(steps, clashes)
    }

    private suspend fun compare(
        a: FileSystem, aDir: String, b: FileSystem, bDir: String, mode: SyncMode,
        steps: MutableList<SyncStep>, clashes: MutableList<String>, rel: String,
    ) {
        currentCoroutineContext().ensureActive()
        // Files still being written (by a copy or an earlier sync that broke off) are nobody's to sync.
        val left = a.list(aDir).filter { !it.name.endsWith(PART_SUFFIX) }.associateBy { it.name }
        // Only a folder that isn't there counts as empty. One that can't be read stops the sync: taking it for empty
        // would copy everything over whatever is in it.
        val right = (if (b.stat(bDir) == null) emptyList() else b.list(bDir)).filter { !it.name.endsWith(PART_SUFFIX) }.associateBy { it.name }
        for ((name, l) in left) {
            val r = right[name]
            val here = if (rel.isEmpty()) name else "$rel/$name"
            val to = Paths.join(bDir, name)
            // Both sides are named from the folders asked for, not from how a listing happens to spell them.
            val at = Paths.join(aDir, name)
            when {
                r == null -> copyAll(a, l, b, to, steps)
                l.isDirectory && r.isDirectory -> compare(a, at, b, to, mode, steps, clashes, here)
                l.isDirectory != r.isDirectory -> if (mode == SyncMode.MIRROR) {
                    steps += SyncStep(SyncStep.Kind.DELETE, null, null, b, to)
                    copyAll(a, l, b, to, steps)
                } else {
                    clashes += here
                }
                same(l, r) -> Unit
                // Mirror replaces whatever differs; one way only replaces what isn't newer over there.
                mode == SyncMode.MIRROR || mode == SyncMode.ONE_WAY && l.lastModified + 2_000 >= r.lastModified ->
                    steps += SyncStep(SyncStep.Kind.COPY, a, at, b, to, l.size, l.lastModified)
                mode == SyncMode.BOTH_WAYS -> if (l.lastModified >= r.lastModified) {
                    steps += SyncStep(SyncStep.Kind.COPY, a, at, b, to, l.size, l.lastModified)
                } else {
                    steps += SyncStep(SyncStep.Kind.COPY, b, to, a, at, r.size, r.lastModified)
                }
                // One way, and the other side's copy is newer: leave it.
                else -> Unit
            }
        }
        for ((name, r) in right) {
            if (name in left) continue
            when (mode) {
                SyncMode.MIRROR -> steps += SyncStep(SyncStep.Kind.DELETE, null, null, b, r.path)
                SyncMode.BOTH_WAYS -> copyAll(b, r, a, Paths.join(aDir, name), steps)
                SyncMode.ONE_WAY -> Unit
            }
        }
    }

    private suspend fun copyAll(from: FileSystem, entry: FileEntry, to: FileSystem, target: String, steps: MutableList<SyncStep>) {
        if (!entry.isDirectory) {
            steps += SyncStep(SyncStep.Kind.COPY, from, entry.path, to, target, entry.size, entry.lastModified)
            return
        }
        steps += SyncStep(SyncStep.Kind.MAKE_FOLDER, from, entry.path, to, target)
        for (child in from.list(entry.path)) copyAll(from, child, to, Paths.join(target, child.name), steps)
    }

    private fun same(l: FileEntry, r: FileEntry) = l.size == r.size && abs(l.lastModified - r.lastModified) <= 2_000

    /** Carries out [plan]. Failures are collected; the rest goes on. */
    suspend fun run(plan: SyncPlan, onProgress: (Progress) -> Unit = {}): OperationResult {
        val failed = ArrayList<Pair<String, String>>()
        var done = 0
        val total = plan.steps.size
        val bytesTotal = plan.bytes
        var bytes = 0L
        val buffer = ByteArray(bufferSize)
        plan.steps.forEachIndexed { i, step ->
            currentCoroutineContext().ensureActive()
            onProgress(Progress(i, total, bytes, bytesTotal, Paths.name(step.to)))
            try {
                when (step.kind) {
                    SyncStep.Kind.MAKE_FOLDER -> if (step.toFs.stat(step.to)?.isDirectory != true) {
                        step.toFs.createDirectory(Paths.parent(step.to) ?: "/", Paths.name(step.to))
                    }
                    SyncStep.Kind.DELETE -> step.toFs.delete(step.to)
                    SyncStep.Kind.COPY -> {
                        val from = step.fromFs!!
                        // Under a hidden name until it is whole. A copy that broke off used to leave a short file with a
                        // new date, which the next sync took for the newer one and copied back over the good file.
                        val hidden = step.toFs.keepsPartFiles(step.to)
                        val writeTo = if (hidden) partPath(step.to) else step.to
                        try {
                            from.openInput(step.from!!).use { input ->
                                step.toFs.openOutput(writeTo).use { output ->
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        output.write(buffer, 0, n)
                                        bytes += n
                                        onProgress(Progress(i, total, bytes, bytesTotal, Paths.name(step.to)))
                                    }
                                }
                            }
                            if (hidden && !step.toFs.moveFast(writeTo, step.to)) {
                                if (step.toFs.stat(step.to) != null) step.toFs.delete(step.to)
                                step.toFs.rename(writeTo, Paths.name(step.to))
                            }
                        } catch (e: Exception) {
                            // Half a file must not stay: without a hidden name it already has the real one.
                            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { runCatching { step.toFs.delete(writeTo) } }
                            throw e
                        }
                        if (step.time > 0) runCatching { step.toFs.setLastModified(step.to, step.time) }
                    }
                }
                done++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += step.to to (e.message ?: "Failed")
            }
        }
        onProgress(Progress(total, total, bytesTotal, bytesTotal, ""))
        return OperationResult(done, 0, failed)
    }
}
