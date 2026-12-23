package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** What was done to files, in a form that can be taken back. */
enum class ChangeKind { MOVED, RENAMED, COPIED, CREATED, BINNED }

/** One item: where it was and where it is now. For the recycle bin [to] is its number there; for something new [from] is empty. */
data class ChangeStep(val from: String, val to: String)

data class Change(
    val id: Long,
    val at: Long,
    val kind: ChangeKind,
    val steps: List<ChangeStep>,
    /** What the person was told when it was done. */
    val said: String = "",
    /** Items that were part of it but can't be put back, such as ones that replaced another file. */
    val lost: Int = 0,
    val undone: Boolean = false,
)

/** Takes changes back. Nothing is ever overwritten or lost: what is in the way stops that item, and copies go to the recycle bin. */
class ChangeUndo(private val fs: FileSystem, private val trash: Trash, private val canBin: (String) -> Boolean = { true }) {
    suspend fun undo(change: Change, onProgress: (Progress) -> Unit = {}): OperationResult {
        check(!change.undone) { "This was put back already" }
        if (change.kind == ChangeKind.RENAMED) return rename(change)
        var done = 0
        val failed = mutableListOf<Pair<String, String>>()
        val total = change.steps.size
        // The last thing done is the first taken back.
        change.steps.asReversed().forEachIndexed { i, step ->
            currentCoroutineContext().ensureActive()
            val name = Paths.name(step.from.ifEmpty { step.to })
            onProgress(Progress(i, total, i.toLong(), total.toLong(), name))
            try {
                when (change.kind) {
                    ChangeKind.MOVED -> moveBack(step)
                    ChangeKind.COPIED, ChangeKind.CREATED -> {
                        if (fs.stat(step.to) == null) throw FileSystemException("it is no longer there")
                        if (!canBin(step.to) || !trash.put(step.to)) throw FileSystemException("the recycle bin can't take it, so delete it yourself")
                    }
                    ChangeKind.BINNED -> trash.restore(trash.list().firstOrNull { it.id == step.to } ?: throw FileSystemException("it is no longer in the recycle bin"))
                    ChangeKind.RENAMED -> Unit
                }
                done++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += step.from.ifEmpty { step.to } to (e.message ?: "couldn't be put back")
            }
        }
        return OperationResult(done, 0, failed)
    }

    private suspend fun moveBack(step: ChangeStep) {
        if (fs.stat(step.to) == null) throw FileSystemException("it is no longer where it was moved to")
        if (fs.stat(step.from) != null) throw FileSystemException("something else has its old name now")
        val home = Paths.parent(step.from) ?: "/"
        makeFolder(home)
        if (fs.moveFast(step.to, step.from)) return
        // To another drive or server the contents have to travel, so it goes under its present name first.
        val now = Paths.name(step.to)
        val was = Paths.name(step.from)
        if (now != was && fs.stat(Paths.join(home, now)) != null) throw FileSystemException("$now is in the way in its old folder")
        val result = FileOperations().move(listOf(fs to step.to), fs, home, { ConflictChoice.SKIP })
        if (result.failed.isNotEmpty()) throw FileSystemException(result.failed.first().second)
        if (now != was) fs.rename(Paths.join(home, now), was)
    }

    private suspend fun makeFolder(path: String) {
        if (fs.stat(path) != null) return
        val parent = Paths.parent(path) ?: return
        makeFolder(parent)
        fs.createDirectory(parent, Paths.name(path))
    }

    /** All together, because names may have been swapped among them. */
    private suspend fun rename(change: Change): OperationResult {
        val steps = change.steps.map { s -> RenameStep(fs.stat(s.to) ?: throw FileSystemException("${Paths.name(s.to)} is no longer there"), Paths.name(s.from)) }
        val leaving = change.steps.map { it.to.lowercase() }.toSet()
        for (s in change.steps) if (s.from.lowercase() !in leaving && fs.stat(s.from) != null) throw FileSystemException("${Paths.name(s.from)} is taken by something else now")
        return OperationResult(BatchRename.apply(fs, RenamePlan(steps, null)), 0, emptyList())
    }
}
