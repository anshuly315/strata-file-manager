package app.strata.net

import app.strata.vfs.Paths
import java.io.File
import java.io.IOException

/**
 * What the phone's servers offer: one folder, or several side by side under a top level that exists only in name.
 * Every server asks here what a path stands for, so they all keep to the same limits: nothing outside the shared
 * folders is ever reached, and neither the top level nor the shared folders themselves can be changed.
 */
class ShareTree(root: File, folders: Map<String, File> = emptyMap()) {
    /** The shared folder, or the empty folder standing for the top level when there are several. */
    val top: File = root.canonicalFile
    private val folders: Map<String, File> = folders.mapValues { it.value.canonicalFile }

    val several: Boolean get() = folders.isNotEmpty()

    /** The file at [path], whether or not it exists yet; null when it is outside what is shared. */
    fun find(path: String): File? {
        val p = Paths.normalize("/$path").removePrefix("/")
        if (p.isEmpty()) return top
        val file = if (!several) File(top, p) else {
            val first = p.substringBefore('/')
            val base = folders[first] ?: folders.entries.firstOrNull { it.key.equals(first, ignoreCase = true) }?.value ?: return null
            if ('/' in p) File(base, p.substringAfter('/')) else base
        }
        val real = try { file.canonicalPath } catch (_: IOException) { return null }
        return file.takeIf { holds(real) }
    }

    /** Whether a real place, links followed, lies inside what is shared. */
    fun holds(real: String): Boolean =
        (if (several) folders.values else listOf(top)).any { real == it.path || real.startsWith(it.path.trimEnd(File.separatorChar) + File.separator) }

    /** The path others know [file] by. */
    fun pathOf(file: File): String {
        if (file == top) return "/"
        if (!several) return "/" + file.relativeTo(top).path.replace(File.separatorChar, '/')
        // The nearest shared folder above it, for when one shared folder lies inside another.
        val (name, base) = folders.entries.filter { file == it.value || file.startsWith(it.value) }.maxByOrNull { it.value.path.length } ?: return "/"
        return if (file == base) "/$name" else "/$name/" + file.relativeTo(base).path.replace(File.separatorChar, '/')
    }

    fun nameOf(file: File): String = if (several) folders.entries.firstOrNull { it.value == file }?.key ?: file.name else file.name

    fun children(folder: File): List<File> = if (several && folder == top) folders.values.toList() else folder.listFiles().orEmpty().toList()

    /** Places that must stay as they are: the top level, what lies directly in it when it is only a name, and each shared folder. */
    fun fixed(file: File): Boolean = file == top || (several && (file.parentFile == top || file in folders.values))

    companion object {
        /** Gives each folder a name of its own: two called "Music" become "Music" and "Music (2)". */
        fun named(folders: List<Pair<String, File>>): Map<String, File> {
            val out = LinkedHashMap<String, File>()
            for ((wanted, file) in folders) {
                val base = wanted.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().ifEmpty { "Folder" }
                var name = base
                var n = 2
                while (out.keys.any { it.equals(name, ignoreCase = true) }) name = "$base (${n++})"
                out[name] = file
            }
            return out
        }

        /** Makes [stage] an empty folder holding only empty folders named after [folders], for servers that list the disk themselves. */
        fun stage(stage: File, folders: Map<String, File>): File {
            stage.mkdirs()
            // Only ever empty folders: anything with something in it isn't ours and stays.
            stage.listFiles().orEmpty().filter { it.name !in folders }.forEach { it.delete() }
            for (name in folders.keys) File(stage, name).mkdir()
            return stage
        }
    }
}
