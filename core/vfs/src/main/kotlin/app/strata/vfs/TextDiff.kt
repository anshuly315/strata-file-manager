package app.strata.vfs

/** One line of a comparison: in both files, only in the first ("removed") or only in the second ("added"). */
data class DiffLine(val kind: Kind, val text: String, val left: Int, val right: Int) {
    enum class Kind { SAME, REMOVED, ADDED }
}

data class DiffResult(val lines: List<DiffLine>, val added: Int, val removed: Int) {
    val same: Boolean get() = added == 0 && removed == 0
}

/**
 * Compares two texts line by line and says which lines were taken out and which put in, in order.
 * Lines the two share at the start and the end are set aside first; the middle is matched by the longest
 * run of lines both keep in order. Above [LIMIT] differing lines on a side the middle is shown as all
 * removed then all added, which is still true and keeps memory in hand.
 */
object TextDiff {
    const val LIMIT = 4000

    fun compare(a: List<String>, b: List<String>): DiffResult {
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < a.size - head && tail < b.size - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
        val ma = a.subList(head, a.size - tail)
        val mb = b.subList(head, b.size - tail)
        val out = ArrayList<DiffLine>(a.size + mb.size)
        for (i in 0 until head) out += DiffLine(DiffLine.Kind.SAME, a[i], i, i)

        if (ma.size > LIMIT || mb.size > LIMIT) {
            ma.forEachIndexed { i, t -> out += DiffLine(DiffLine.Kind.REMOVED, t, head + i, -1) }
            mb.forEachIndexed { j, t -> out += DiffLine(DiffLine.Kind.ADDED, t, -1, head + j) }
        } else {
            // len[i][j]: how many lines ma[i..] and mb[j..] can keep in common, in order.
            val n = ma.size
            val m = mb.size
            val len = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
                len[i][j] = if (ma[i] == mb[j]) len[i + 1][j + 1] + 1 else maxOf(len[i + 1][j], len[i][j + 1])
            }
            var i = 0
            var j = 0
            while (i < n && j < m) {
                when {
                    ma[i] == mb[j] -> { out += DiffLine(DiffLine.Kind.SAME, ma[i], head + i, head + j); i++; j++ }
                    len[i + 1][j] >= len[i][j + 1] -> { out += DiffLine(DiffLine.Kind.REMOVED, ma[i], head + i, -1); i++ }
                    else -> { out += DiffLine(DiffLine.Kind.ADDED, mb[j], -1, head + j); j++ }
                }
            }
            while (i < n) { out += DiffLine(DiffLine.Kind.REMOVED, ma[i], head + i, -1); i++ }
            while (j < m) { out += DiffLine(DiffLine.Kind.ADDED, mb[j], -1, head + j); j++ }
        }
        for (k in 0 until tail) {
            val ia = a.size - tail + k
            out += DiffLine(DiffLine.Kind.SAME, a[ia], ia, b.size - tail + k)
        }
        return DiffResult(out, out.count { it.kind == DiffLine.Kind.ADDED }, out.count { it.kind == DiffLine.Kind.REMOVED })
    }
}

/** Reads comma- or tab-separated text into rows of cells. */
object Csv {
    /** The separator [text] most likely uses: whichever of tab, semicolon and comma splits its first lines most evenly. */
    fun separatorOf(text: String): Char {
        // Only the start is tried, and through the real reader, so a line break inside quotes doesn't mislead.
        val start = text.take(16 * 1024)
        return listOf(',', '\t', ';').maxBy { sep ->
            val counts = parse(start, sep, maxRows = 8).filter { it.any(String::isNotEmpty) }.map { it.size }
            if (counts.isEmpty() || counts.min() < 2) 0 else counts.min() * 100 - (counts.max() - counts.min())
        }
    }

    /** Rows of cells. Quoted cells may hold the separator, line breaks and doubled quotes (""). At most [maxRows]. */
    fun parse(text: String, separator: Char = separatorOf(text), maxRows: Int = Int.MAX_VALUE): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endRow() { row.add(cell.toString()); cell.setLength(0); rows.add(row); row = ArrayList() }
        while (i < text.length && rows.size < maxRows) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isEmpty() -> quoted = true
                c == separator -> { row.add(cell.toString()); cell.setLength(0) }
                c == '\r' -> if (i + 1 >= text.length || text[i + 1] != '\n') endRow()
                c == '\n' -> endRow()
                else -> cell.append(c)
            }
            i++
        }
        if (rows.size < maxRows && (cell.isNotEmpty() || row.isNotEmpty())) endRow()
        return rows
    }
}
