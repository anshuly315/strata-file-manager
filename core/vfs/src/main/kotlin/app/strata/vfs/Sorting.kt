package app.strata.vfs

enum class SortKey { NAME, SIZE, DATE, TYPE, SHUFFLE }

data class ListOptions(
    val sortKey: SortKey = SortKey.NAME,
    val descending: Boolean = false,
    val foldersFirst: Boolean = true,
    val showHidden: Boolean = false,
    val filter: String = "",
    /** Headings split the list by what it is sorted by. */
    val grouped: Boolean = false,
    /** Decides the order when [sortKey] is SHUFFLE: the same number gives the same order, a new one a new order. */
    val shuffleSeed: Long = 0,
    /** Paths kept at the top of their folder, above everything else. */
    val pinned: Set<String> = emptySet(),
    /** Names left out of every list unless hidden files are shown: exact names, or patterns with '*' and '?'. */
    val hide: List<String> = emptyList(),
)

/** Whether [name] fits one of the hide patterns: a plain word must be the whole name, wildcards match parts. */
class HidePatterns(patterns: List<String>) {
    private val exact = patterns.map { it.trim() }.filter { it.isNotEmpty() && '*' !in it && '?' !in it }.map { it.lowercase() }.toSet()
    private val wild = patterns.map { it.trim() }.filter { '*' in it || '?' in it }.map { glob ->
        Regex(glob.map { when (it) { '*' -> ".*"; '?' -> "."; else -> Regex.escape(it.toString()) } }.joinToString(""), RegexOption.IGNORE_CASE)
    }
    val isEmpty: Boolean get() = exact.isEmpty() && wild.isEmpty()
    fun hides(name: String): Boolean = name.lowercase() in exact || wild.any { it.matches(name) }
}

private fun mixed(seed: Long, name: String): Long {
    var h = seed xor -0x61c8864680b583ebL
    for (c in name) { h = (h xor c.code.toLong()) * 0x100000001b3L; h = h xor (h ushr 29) }
    return h
}


/** Compares names the way people expect: "file2" before "file10", case ignored. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i
                val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}

fun List<FileEntry>.arrange(options: ListOptions): List<FileEntry> {
    val hide = HidePatterns(options.hide)
    val visible = asSequence()
        .filter { options.showHidden || (!it.isHidden && (hide.isEmpty || !hide.hides(it.name))) }
        .filter { options.filter.isBlank() || it.name.contains(options.filter.trim(), ignoreCase = true) }
        .toList()
    val byName = Comparator<FileEntry> { x, y -> NaturalOrder.compare(x.name, y.name) }
    val key: Comparator<FileEntry> = when (options.sortKey) {
        SortKey.NAME -> byName
        SortKey.SIZE -> compareBy<FileEntry> { it.size }.then(byName)
        SortKey.DATE -> compareBy<FileEntry> { it.lastModified }.then(byName)
        SortKey.TYPE -> compareBy<FileEntry> { it.extension }.then(byName)
        SortKey.SHUFFLE -> compareBy<FileEntry> { mixed(options.shuffleSeed, it.name) }.then(byName)
    }
    val ordered = if (options.descending) key.reversed() else key
    val full = if (options.foldersFirst) compareBy<FileEntry> { !it.isDirectory }.then(ordered) else ordered
    val pinnedFirst = if (options.pinned.isEmpty()) full else compareBy<FileEntry> { it.path !in options.pinned }.then(full)
    return visible.sortedWith(pinnedFirst)
}
