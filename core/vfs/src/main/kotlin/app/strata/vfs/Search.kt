package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

data class SearchQuery(
    /** Text the name must contain, case ignored. '*' and '?' work as wildcards. */
    val name: String = "",
    val minSize: Long? = null,
    val maxSize: Long? = null,
    /** Only items modified at or after this time, epoch milliseconds. */
    val modifiedAfter: Long? = null,
    val includeHidden: Boolean = false,
    val foldersToo: Boolean = true,
    /** Text that must appear inside the file, case ignored. Only text files up to [CONTENT_LIMIT] are read. */
    val contains: String = "",
    /** Words the name must all hold, case ignored, in any order. */
    val words: List<String> = emptyList(),
    /** Only files with one of these endings (lowercase, no dot); null means any. */
    val extensions: Set<String>? = null,
    val foldersOnly: Boolean = false,
    /** Only items modified before this time, epoch milliseconds. */
    val modifiedBefore: Long? = null,
    /** Only items somewhere inside a folder with this name, case ignored. */
    val inFolderNamed: String? = null,
    /** [name] is a regular expression, found anywhere in the name. */
    val regex: Boolean = false,
    /** Names must match capitals too. */
    val matchCase: Boolean = false,
    /** Folders holding a file called ".nosearch" are passed over, with everything in them, as in MiXplorer. */
    val respectNoSearch: Boolean = true,
    /** Also look at the names inside archives on the phone (zip, 7z, rar, tar). Not with [contains]. */
    val insideArchives: Boolean = false,
) {
    private val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)

    /** Null when [name] is a regular expression that doesn't make sense. */
    val badPattern: Boolean get() = regex && name.isNotBlank() && runCatching { Regex(name.trim()) }.isFailure

    private val pattern: Regex? = if (regex) {
        name.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Regex(it, options) }.getOrNull() }
    } else name.trim().takeIf { it.contains('*') || it.contains('?') }?.let { glob ->
        val body = glob.map {
            when (it) {
                '*' -> ".*"
                '?' -> "."
                else -> Regex.escape(it.toString())
            }
        }.joinToString("")
        Regex(body, options)
    }

    /** True when [entry] is a file worth opening to look for [contains] in it. */
    fun readsInside(entry: FileEntry): Boolean =
        !entry.isDirectory && entry.size in 1..CONTENT_LIMIT && (entry.extension in contentTypes || entry.extension.isEmpty())

    fun matches(entry: FileEntry): Boolean {
        if (entry.isDirectory && (!foldersToo || contains.isNotEmpty()) && !foldersOnly) return false
        if (foldersOnly && !entry.isDirectory) return false
        val text = name.trim()
        if (text.isNotEmpty()) {
            val ok = when {
                regex -> pattern?.containsMatchIn(entry.name) ?: false
                pattern != null -> pattern.matches(entry.name)
                else -> entry.name.contains(text, ignoreCase = !matchCase)
            }
            if (!ok) return false
        }
        if (words.any { !entry.name.contains(it, ignoreCase = !matchCase) }) return false
        if (extensions != null && (entry.isDirectory || entry.extension !in extensions)) return false
        if (inFolderNamed != null) {
            val parent = entry.path.substringBeforeLast('/', "")
            if (parent.split('/').none { it.equals(inFolderNamed, ignoreCase = true) }) return false
        }
        if (!entry.isDirectory) {
            if (minSize != null && entry.size < minSize) return false
            if (maxSize != null && entry.size > maxSize) return false
        } else if (minSize != null || maxSize != null) {
            return false
        }
        if (modifiedAfter != null && entry.lastModified < modifiedAfter) return false
        if (modifiedBefore != null && entry.lastModified >= modifiedBefore) return false
        return true
    }

    companion object {
        /** Bigger files are not read when searching inside files. */
        const val CONTENT_LIMIT = 4L * 1024 * 1024
        private val contentTypes = TextFiles.editable + setOf("html", "htm", "ts", "xhtml", "svg")
    }
}

/** True if the file at [entry] holds [needle] as text, case ignored. Unreadable and binary files count as no. */
private fun FileSystem.holds(entry: FileEntry, needle: String): Boolean = try {
    val bytes = openInput(entry.path).use { TextFiles.readAll(it, SearchQuery.CONTENT_LIMIT.toInt()) }
    TextFiles.decode(bytes).text.contains(needle, ignoreCase = true)
} catch (_: Exception) {
    false
}

/**
 * Walks [root] and everything below it, emitting matches as they are found.
 * Folders that can't be opened are skipped. Symlinked folders are not followed.
 */
fun FileSystem.search(root: String, query: SearchQuery, skip: (String) -> Boolean = { false }): Flow<FileEntry> = flow {
    val pending = ArrayDeque<String>()
    pending.addLast(root)
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val dir = pending.removeFirst()
        val children = try {
            list(dir)
        } catch (_: Exception) {
            continue
        }
        // A ".nosearch" file keeps its folder out of searches, but the folder searched from is always looked in.
        if (query.respectNoSearch && dir != root && children.any { !it.isDirectory && it.name == NO_SEARCH }) continue
        for (child in children) {
            if (child.isHidden && !query.includeHidden) continue
            if (skip(child.path)) continue
            if (query.matches(child)) {
                if (query.contains.isEmpty()) {
                    emit(child)
                } else if (query.readsInside(child)) {
                    currentCoroutineContext().ensureActive()
                    if (holds(child, query.contains)) emit(child)
                }
            }
            if (child.isDirectory && !child.isSymlink) pending.addLast(child.path)
            if (query.insideArchives && query.contains.isEmpty() && !child.isDirectory) {
                for (inner in Archives.searchable(child)) {
                    currentCoroutineContext().ensureActive()
                    if (query.matches(inner)) emit(inner)
                }
            }
        }
    }
}

/** The file that keeps a folder out of searches. */
const val NO_SEARCH = ".nosearch"
