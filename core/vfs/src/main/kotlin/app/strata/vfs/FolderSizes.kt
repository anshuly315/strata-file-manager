package app.strata.vfs

import java.io.File
import java.nio.file.Files

/**
 * One folder or file in a picture of where the space went.
 * A folder's [bytes] and [files] count everything below it.
 */
class SizeNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val bytes: Long,
    /** Files below this folder; 1 for a file. */
    val files: Int,
    /** Biggest first. Folders, the files worth showing by themselves, and at most one [isRest] entry. */
    val children: List<SizeNode> = emptyList(),
    /** Stands for the many small files of a folder, shown as one line. */
    val isRest: Boolean = false,
) {
    /** The node at [target] below this one, or null. */
    fun find(target: String): SizeNode? {
        if (target == path) return this
        if (!isDirectory || !Paths.isInside(target, path)) return null
        for (child in children) if (!child.isRest) child.find(target)?.let { return it }
        return null
    }
}

/** Adds up folder sizes, for the storage analyser. Links are not followed, so nothing is counted twice. */
object FolderSizes {
    /** Files at least this big get a line of their own. Smaller ones are summed up per folder. */
    const val OWN_LINE_BYTES = 1L shl 20

    /**
     * Walks [root] and everything below it, hidden files included.
     * [onFolder] hears the name of each folder as the walk reaches it.
     * Returns null if cancelled.
     */
    fun scan(
        root: File,
        ownLine: Long = OWN_LINE_BYTES,
        isCancelled: () -> Boolean = { false },
        onFolder: (String) -> Unit = {},
    ): SizeNode? = walk(root, root.absolutePath, ownLine, isCancelled, onFolder, depth = 0)

    private fun walk(dir: File, path: String, ownLine: Long, isCancelled: () -> Boolean, onFolder: (String) -> Unit, depth: Int): SizeNode? {
        if (isCancelled()) return null
        // Only the upper levels are worth announcing; deeper ones flash by too fast to read.
        if (depth <= 2) onFolder(path)
        val children = ArrayList<SizeNode>()
        var bytes = 0L
        var files = 0
        var restBytes = 0L
        var restFiles = 0
        for (file in dir.listFiles().orEmpty()) {
            if (isLink(file)) continue
            val childPath = Paths.join(path, file.name)
            if (file.isDirectory) {
                // Far deeper than any real folder tree: a loop the link check missed.
                if (depth > 80) continue
                val node = walk(file, childPath, ownLine, isCancelled, onFolder, depth + 1) ?: return null
                children += node
                bytes += node.bytes
                files += node.files
            } else {
                val size = file.length()
                bytes += size
                files++
                if (size >= ownLine) {
                    children += SizeNode(file.name, childPath, false, size, 1)
                } else {
                    restBytes += size
                    restFiles++
                }
            }
        }
        if (restFiles > 0) {
            children += SizeNode(if (restFiles == 1) "1 smaller file" else "$restFiles smaller files", path, false, restBytes, restFiles, isRest = true)
        }
        children.sortWith(compareByDescending<SizeNode> { it.bytes }.thenBy(NaturalOrder) { it.name })
        return SizeNode(dir.name.ifEmpty { "/" }, path, true, bytes, files, children)
    }

    private fun isLink(file: File): Boolean = try {
        Files.isSymbolicLink(file.toPath())
    } catch (_: Exception) {
        false
    }
}

/** Matches file names against a pattern with '*' and '?', case ignored. Several patterns can be separated by ';' or ','. */
class NamePattern(text: String) {
    private val parts: List<Regex> = text.split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }.map { glob ->
        // Plain text without wildcards means "contains".
        val wild = if (glob.contains('*') || glob.contains('?')) glob else "*$glob*"
        Regex(
            wild.map {
                when (it) {
                    '*' -> ".*"
                    '?' -> "."
                    else -> Regex.escape(it.toString())
                }
            }.joinToString(""),
            RegexOption.IGNORE_CASE,
        )
    }

    val isEmpty: Boolean get() = parts.isEmpty()

    fun matches(name: String): Boolean = parts.any { it.matches(name) }
}
