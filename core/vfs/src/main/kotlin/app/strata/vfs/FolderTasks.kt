package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The jobs besides syncing that can run by themselves: clearing out a folder, and keeping dated archives of one. */
object FolderTasks {
    private const val DAY = 86_400_000L

    /** Files touched this recently may still be being written, so they wait for the next run. */
    private const val SETTLED = 120_000L

    /** Why a task from [from] to [to] can't be set up, or null when it can. */
    fun problem(from: String, to: String): String? {
        val a = Paths.normalize(from)
        val b = Paths.normalize(to)
        return when {
            from.isBlank() || to.isBlank() -> "Choose both folders"
            a == b -> "Choose two different folders"
            b.startsWith(if (a == "/") a else "$a/") -> "The second folder can't be inside the first"
            else -> null
        }
    }

    private fun check(from: String, to: String) = problem(from, to)?.let { throw FileSystemException(it) }

    /**
     * Moves the files directly in [from] that are at least [olderDays] old to [to]. Folders and hidden files stay.
     * A name that is taken there gets a number, so nothing is ever replaced.
     */
    suspend fun clearOut(fs: FileSystem, from: String, to: String, olderDays: Int, now: Long = System.currentTimeMillis()): OperationResult {
        check(from, to)
        val before = now - maxOf(olderDays * DAY, SETTLED)
        val files = fs.list(from).filter { !it.isDirectory && !it.name.startsWith(".") && it.lastModified in 1..before }
        if (files.isEmpty()) return OperationResult(0, 0, emptyList())
        return FileOperations().move(files.map { fs to it.path }, fs, to, onConflict = { ConflictChoice.KEEP_BOTH })
    }

    /** What an archive of [folder] made at [now] is called. */
    fun archiveName(folder: String, now: Long): String = "${label(folder)} ${stamp().format(Date(now))}.zip"

    private fun label(folder: String) = Paths.name(folder).ifEmpty { "Storage" }
    private fun stamp() = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US)

    /**
     * Packs [from] into a new dated zip in [to]. With [keep] above 0, only that many of the archives this task made
     * are left afterwards, the newest ones; other files in [to] are never touched. Returns the archive's name.
     */
    suspend fun archive(fs: FileSystem, from: String, to: String, keep: Int, now: Long = System.currentTimeMillis()): String {
        check(from, to)
        val name = archiveName(from, now)
        val target = Paths.join(to, name)
        if (fs.stat(target) != null) throw FileSystemException("$name is already there")
        val part = partPath(target)
        val job = currentCoroutineContext()
        try {
            fs.openOutput(part).use { Archives.zip(fs, listOf(from), it, isCancelled = { !job.isActive }) }
            fs.rename(part, name)
        } catch (e: Throwable) {
            runCatching { fs.delete(part) }
            throw e
        }
        // Old ones go only once the new one is safely there.
        if (keep > 0) {
            val ours = Regex(Regex.escape(label(from)) + " \\d{4}-\\d{2}-\\d{2} \\d{4}\\.zip")
            fs.list(to).filter { !it.isDirectory && ours.matches(it.name) }.sortedByDescending { it.name }.drop(keep).forEach { fs.delete(it.path) }
        }
        return name
    }
}
