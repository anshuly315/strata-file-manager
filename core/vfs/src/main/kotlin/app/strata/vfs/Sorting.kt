package app.strata.vfs

enum class SortKey { NAME, SIZE, DATE, TYPE }

data class ListOptions(
    val sortKey: SortKey = SortKey.NAME,
    val descending: Boolean = false,
    val foldersFirst: Boolean = true,
    val showHidden: Boolean = false,
    val filter: String = "",
    /** Headings split the list by what it is sorted by. */
    val grouped: Boolean = false,
)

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
    val visible = asSequence()
        .filter { options.showHidden || !it.isHidden }
        .filter { options.filter.isBlank() || it.name.contains(options.filter.trim(), ignoreCase = true) }
        .toList()
    val byName = Comparator<FileEntry> { x, y -> NaturalOrder.compare(x.name, y.name) }
    val key: Comparator<FileEntry> = when (options.sortKey) {
        SortKey.NAME -> byName
        SortKey.SIZE -> compareBy<FileEntry> { it.size }.then(byName)
        SortKey.DATE -> compareBy<FileEntry> { it.lastModified }.then(byName)
        SortKey.TYPE -> compareBy<FileEntry> { it.extension }.then(byName)
    }
    val ordered = if (options.descending) key.reversed() else key
    val full = if (options.foldersFirst) compareBy<FileEntry> { !it.isDirectory }.then(ordered) else ordered
    return visible.sortedWith(full)
}
