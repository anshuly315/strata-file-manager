package app.strata.vfs

/** Small helpers for '/'-separated paths. */
object Paths {
    fun parent(path: String): String? {
        val trimmed = normalize(path)
        if (trimmed == "/") return null
        val i = trimmed.lastIndexOf('/')
        return if (i <= 0) "/" else trimmed.substring(0, i)
    }

    fun name(path: String): String = normalize(path).substringAfterLast('/')

    fun join(parent: String, name: String): String {
        val p = normalize(parent)
        return if (p == "/") "/$name" else "$p/$name"
    }

    fun normalize(path: String): String {
        if (path.isEmpty()) return "/"
        val parts = ArrayDeque<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(part)
            }
        }
        return "/" + parts.joinToString("/")
    }

    /** Android's other names for the phone's own storage. They are links to it, not folders of their own. */
    private val storageAliases = listOf("/sdcard", "/mnt/sdcard", "/storage/self/primary")

    /**
     * [path] under its one real name. "/sdcard/Music" and "/storage/emulated/0/Music" are the same folder;
     * what is remembered about a folder (its colour, cover, tags, view) is kept under the real name, so a
     * folder reached by another name must not look like a different one.
     */
    fun real(path: String, storage: String = "/storage/emulated/0"): String {
        val clean = normalize(path)
        for (alias in storageAliases) {
            if (clean == alias) return storage
            if (clean.startsWith("$alias/")) return storage + clean.substring(alias.length)
        }
        return clean
    }

    /** True if [child] is [ancestor] or lies inside it. */
    fun isInside(child: String, ancestor: String): Boolean {
        val c = normalize(child)
        val a = normalize(ancestor)
        return c == a || a == "/" || c.startsWith("$a/")
    }

    /** Breadcrumb segments from the root to [path], each as (label, path). */
    fun segments(path: String, root: String = "/"): List<Pair<String, String>> {
        val p = normalize(path)
        val r = normalize(root)
        val start = if (isInside(p, r)) r else "/"
        val result = mutableListOf(Paths.name(start).ifEmpty { "/" } to start)
        if (p == start) return result
        val rest = if (start == "/") p.removePrefix("/") else p.removePrefix("$start/")
        var current = start
        for (part in rest.split('/')) {
            current = join(current, part)
            result += part to current
        }
        return result
    }

    /** "name.ext" -> "name (2).ext", used when keeping both copies. */
    fun numbered(name: String, n: Int, isDirectory: Boolean): String {
        if (isDirectory) return "$name ($n)"
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) "$name ($n)" else "${name.substring(0, dot)} ($n)${name.substring(dot)}"
    }
}
