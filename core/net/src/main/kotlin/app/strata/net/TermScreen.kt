package app.strata.net

/**
 * The screen of a text terminal: takes what a server sends (letters mixed with "escape" commands, as xterm knows
 * them) and keeps what should be seen. Knows cursor moves, colours, clearing, scrolling parts, the second screen that
 * editors use, and the questions programs ask. One thread feeds it at a time; [snapshot] may be called from another.
 */
class TermScreen(cols: Int, rows: Int, private val reply: (String) -> Unit = {}) {
    /** A stretch of a line in one style. Colours are 0xRRGGBB, or null for the usual ones. */
    data class Span(val from: Int, val to: Int, val fore: Int?, val back: Int?, val bold: Boolean, val underline: Boolean)
    data class Line(val text: String, val spans: List<Span>)
    data class View(val lines: List<Line>, val row: Int, val col: Int, val cursor: Boolean)

    var cols = cols; private set
    var rows = rows; private set

    private class Row(size: Int, fill: Long) {
        val letters = IntArray(size) { ' '.code }
        val styles = LongArray(size) { fill }
        /** Goes on in the next line because it was too long, not because the program ended it. */
        var ready: Line? = null
    }

    private var screen = MutableList(rows) { Row(cols, 0) }
    private var other: MutableList<Row>? = null
    private val past = ArrayDeque<Row>()
    private var x = 0
    private var y = 0
    private var wrapNext = false
    private var style = 0L
    private var top = 0
    private var bottom = rows - 1
    private var saved = Triple(0, 0, 0L)
    private var savedMain = Triple(0, 0, 0L)
    private var shown = true
    private var autoWrap = true
    private var insert = false
    private var graphics = false
    private var lastLetter = ' '.code
    var arrowsForProgram = false; private set
    var bracketPaste = false; private set
    var title = ""; private set

    private enum class At { TEXT, ESCAPE, COMMAND, WORDS, WORDS_END, CHARSET, HASH, SKIP }
    private var at = At.TEXT
    private val command = StringBuilder()
    private var charsetFirst = false
    private var need = 0
    private var code = 0

    @Synchronized
    fun feed(bytes: ByteArray, size: Int = bytes.size) {
        for (i in 0 until size) {
            val b = bytes[i].toInt() and 0xFF
            // Letters outside plain ASCII come in two to four bytes.
            when {
                need > 0 && b and 0xC0 == 0x80 -> { code = code shl 6 or (b and 0x3F); if (--need == 0) take(code) }
                b < 0x80 -> { if (need > 0) { need = 0; take(0xFFFD) }; take(b) }
                b and 0xE0 == 0xC0 -> { code = b and 0x1F; need = 1 }
                b and 0xF0 == 0xE0 -> { code = b and 0x0F; need = 2 }
                b and 0xF8 == 0xF0 -> { code = b and 0x07; need = 3 }
                else -> { need = 0; take(0xFFFD) }
            }
        }
    }

    fun feed(text: String) = feed(text.toByteArray())

    private fun take(c: Int) {
        if (c == 0x1B && at != At.WORDS) { at = At.ESCAPE; return }
        when (at) {
            At.TEXT -> if (c < 0x20 || c == 0x7F) control(c) else put(c)
            At.ESCAPE -> escape(c)
            At.COMMAND -> when {
                c < 0x20 -> control(c)
                c in 0x40..0x7E -> { at = At.TEXT; run(command.toString(), c.toChar()) }
                command.length < 256 -> command.append(c.toChar())
                else -> at = At.TEXT
            }
            At.WORDS -> when {
                c == 0x07 -> { at = At.TEXT; words(command.toString()) }
                c == 0x1B -> at = At.WORDS_END
                command.length < 2048 -> command.appendCodePoint(c)
            }
            At.WORDS_END -> { at = At.TEXT; words(command.toString()) }
            At.CHARSET -> { at = At.TEXT; if (charsetFirst) graphics = c == '0'.code }
            At.HASH -> at = At.TEXT
            At.SKIP -> if (c == 0x07) at = At.TEXT
        }
    }

    private fun control(c: Int) {
        when (c) {
            0x08 -> { if (x > 0) x--; wrapNext = false }
            0x09 -> { x = minOf((x / 8 + 1) * 8, cols - 1) }
            0x0A, 0x0B, 0x0C -> down()
            0x0D -> { x = 0; wrapNext = false }
        }
    }

    private fun escape(c: Int) {
        at = At.TEXT
        when (c.toChar()) {
            '[' -> { command.clear(); at = At.COMMAND }
            ']' -> { command.clear(); at = At.WORDS }
            'P', '_', '^', 'X' -> at = At.SKIP
            '(' -> { charsetFirst = true; at = At.CHARSET }
            ')', '*', '+' -> { charsetFirst = false; at = At.CHARSET }
            '#' -> at = At.HASH
            '7' -> saved = Triple(x, y, style)
            '8' -> back(saved)
            'D' -> down()
            'E' -> { x = 0; down() }
            'M' -> if (y == top) scrollDown(1) else if (y > 0) y--
            'c' -> reset()
        }
    }

    private fun back(to: Triple<Int, Int, Long>) { x = to.first.coerceIn(0, cols - 1); y = to.second.coerceIn(0, rows - 1); style = to.third; wrapNext = false }

    private fun words(text: String) { if (text.startsWith("0;") || text.startsWith("2;")) title = text.substring(2).filter { it >= ' ' }.take(200) }

    private fun reset() {
        screen = MutableList(rows) { Row(cols, 0) }; other = null; x = 0; y = 0; style = 0; top = 0; bottom = rows - 1
        shown = true; autoWrap = true; insert = false; graphics = false; arrowsForProgram = false; bracketPaste = false; wrapNext = false
    }

    private fun put(letter: Int) {
        val c = if (graphics && letter in 0x60..0x7E) LINES[letter - 0x60].code else letter
        val wide = width(c)
        if (wide == 0) return
        if (wrapNext || x + wide > cols) { if (autoWrap) { x = 0; down() } else x = cols - wide; wrapNext = false }
        val row = screen[y]
        if (insert) shift(row, x, wide)
        row.letters[x] = c; row.styles[x] = style
        if (wide == 2 && x + 1 < cols) { row.letters[x + 1] = 0; row.styles[x + 1] = style }
        row.ready = null
        lastLetter = letter
        if (x + wide >= cols) { x = cols - 1; wrapNext = true } else x += wide
    }

    private fun down() { wrapNext = false; if (y == bottom) scrollUp(1) else if (y < rows - 1) y++ }

    /** A new line has only the background colour in force. */
    private fun blank() = Row(cols, style and BACK_MASK)

    private fun scrollUp(n: Int) = repeat(n.coerceIn(0, rows)) {
        val gone = screen.removeAt(top)
        // Only whole-screen scrolling on the main screen is worth remembering.
        if (top == 0 && other == null) { past.addLast(gone); if (past.size > MOST_PAST) past.removeFirst() }
        screen.add(bottom, blank())
    }

    private fun scrollDown(n: Int) = repeat(n.coerceIn(0, rows)) { screen.removeAt(bottom); screen.add(top, blank()) }

    private fun shift(row: Row, from: Int, n: Int) {
        for (i in cols - 1 downTo from + n) { row.letters[i] = row.letters[i - n]; row.styles[i] = row.styles[i - n] }
        wipe(row, from, from + n)
    }

    private fun wipe(row: Row, from: Int, to: Int) {
        for (i in from.coerceAtLeast(0) until to.coerceAtMost(cols)) { row.letters[i] = ' '.code; row.styles[i] = style and BACK_MASK }
        row.ready = null
    }

    private fun run(text: String, what: Char) {
        val mark = text.firstOrNull()?.takeIf { it in "?>=!" }
        if (text.any { it in " \"'$" }) return
        val numbers = text.dropWhile { it in "?>=!" }.split(';', ':').map { it.toIntOrNull() ?: 0 }
        fun n(i: Int = 0, usual: Int = 1) = (numbers.getOrNull(i) ?: 0).let { if (it == 0) usual else it }.coerceAtMost(9999)
        if (mark == '?') {
            if (what == 'h' || what == 'l') for (m in numbers) mode(m, what == 'h')
            return
        }
        if (mark != null) { if (mark == '>' && what == 'c') reply("\u001B[>0;276;0c"); return }
        when (what) {
            'A' -> { y = maxOf(if (y >= top) top else 0, y - n()); wrapNext = false }
            'B', 'e' -> { y = minOf(if (y <= bottom) bottom else rows - 1, y + n()); wrapNext = false }
            'C', 'a' -> { x = minOf(cols - 1, x + n()); wrapNext = false }
            'D' -> { x = maxOf(0, x - n()); wrapNext = false }
            'E' -> { y = minOf(rows - 1, y + n()); x = 0; wrapNext = false }
            'F' -> { y = maxOf(0, y - n()); x = 0; wrapNext = false }
            'G', '`' -> { x = n().coerceIn(1, cols) - 1; wrapNext = false }
            'd' -> { y = n().coerceIn(1, rows) - 1; wrapNext = false }
            'H', 'f' -> { y = n(0).coerceIn(1, rows) - 1; x = n(1).coerceIn(1, cols) - 1; wrapNext = false }
            'J' -> when (n(0, 0)) {
                0 -> { wipe(screen[y], x, cols); for (i in y + 1 until rows) wipe(screen[i], 0, cols) }
                1 -> { for (i in 0 until y) wipe(screen[i], 0, cols); wipe(screen[y], 0, x + 1) }
                2 -> for (r in screen) wipe(r, 0, cols)
                3 -> past.clear()
            }
            'K' -> when (n(0, 0)) { 0 -> wipe(screen[y], x, cols); 1 -> wipe(screen[y], 0, x + 1); 2 -> wipe(screen[y], 0, cols) }
            'L' -> if (y in top..bottom) repeat(minOf(n(), bottom - y + 1)) { screen.removeAt(bottom); screen.add(y, blank()) }
            'M' -> if (y in top..bottom) repeat(minOf(n(), bottom - y + 1)) { screen.removeAt(y); screen.add(bottom, blank()) }
            'P' -> { val r = screen[y]; val k = minOf(n(), cols - x); for (i in x until cols - k) { r.letters[i] = r.letters[i + k]; r.styles[i] = r.styles[i + k] }; wipe(r, cols - k, cols) }
            '@' -> shift(screen[y], x, minOf(n(), cols - x))
            'X' -> wipe(screen[y], x, x + n())
            'S' -> scrollUp(n())
            'T' -> scrollDown(n())
            'b' -> repeat(minOf(n(), cols * rows)) { put(lastLetter) }
            'r' -> { val a = n(0).coerceIn(1, rows) - 1; val b = n(1, rows).coerceIn(1, rows) - 1; if (a < b) { top = a; bottom = b; x = 0; y = 0; wrapNext = false } }
            's' -> saved = Triple(x, y, style)
            'u' -> back(saved)
            'h', 'l' -> if (4 in numbers) insert = what == 'h'
            'n' -> if (n() == 6) reply("\u001B[${y + 1};${x + 1}R") else if (n() == 5) reply("\u001B[0n")
            'c' -> reply("\u001B[?62;22c")
            'm' -> paint(numbers)
        }
    }

    private fun mode(m: Int, on: Boolean) {
        when (m) {
            1 -> arrowsForProgram = on
            7 -> autoWrap = on
            25 -> shown = on
            2004 -> bracketPaste = on
            47, 1047, 1049 -> if (on && other == null) {
                if (m == 1049) savedMain = Triple(x, y, style)
                other = screen
                screen = MutableList(rows) { Row(cols, 0) }
                top = 0; bottom = rows - 1
            } else if (!on && other != null) {
                screen = other!!; other = null
                top = 0; bottom = rows - 1
                if (m == 1049) back(savedMain)
            }
            1048 -> if (on) savedMain = Triple(x, y, style) else back(savedMain)
        }
    }

    private fun paint(numbers: List<Int>) {
        var i = 0
        while (i < numbers.size) {
            when (val n = numbers[i]) {
                0 -> style = 0
                1 -> style = style or BOLD
                4 -> style = style or UNDER
                7 -> style = style or SWAP
                21, 22 -> style = style and BOLD.inv()
                24 -> style = style and UNDER.inv()
                27 -> style = style and SWAP.inv()
                in 30..37 -> fore(BASIC[n - 30])
                in 40..47 -> back(BASIC[n - 40])
                in 90..97 -> fore(BASIC[n - 82])
                in 100..107 -> back(BASIC[n - 92])
                39 -> style = style and FORE_MASK.inv()
                49 -> style = style and BACK_MASK.inv()
                38, 48 -> {
                    val colour = when (numbers.getOrNull(i + 1)) {
                        5 -> indexed(numbers.getOrNull(i + 2) ?: 0).also { i += 2 }
                        2 -> ((numbers.getOrNull(i + 2) ?: 0) and 255 shl 16 or ((numbers.getOrNull(i + 3) ?: 0) and 255 shl 8) or ((numbers.getOrNull(i + 4) ?: 0) and 255)).also { i += 4 }
                        else -> return
                    }
                    if (n == 38) fore(colour) else back(colour)
                }
            }
            i++
        }
    }

    private fun fore(rgb: Int) { style = style and FORE_MASK.inv() or (rgb.toLong() + 1) }
    private fun back(rgb: Int) { style = style and BACK_MASK.inv() or (rgb.toLong() + 1 shl 25) }

    private fun indexed(n: Int): Int = when (n) {
        in 0..15 -> BASIC[n]
        in 16..231 -> { fun part(v: Int): Int { return if (v == 0) 0 else 55 + 40 * v }; val k = n - 16; part(k / 36) shl 16 or (part(k / 6 % 6) shl 8) or part(k % 6) }
        in 232..255 -> { val g = 8 + 10 * (n - 232); g shl 16 or (g shl 8) or g }
        else -> 0
    }

    /** Fits the screen to a new size. Lines keep their left part; programs draw themselves anew. */
    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        if (newCols < 2 || newRows < 2 || (newCols == cols && newRows == rows)) return
        fun fit(r: Row) = Row(newCols, 0).also { n -> for (i in 0 until minOf(cols, newCols)) { n.letters[i] = r.letters[i]; n.styles[i] = r.styles[i] } }
        fun fit(list: MutableList<Row>, main: Boolean): MutableList<Row> {
            val out = list.mapTo(ArrayList(), ::fit)
            // Empty lines below the cursor go first, then lines from the top move into the past.
            while (out.size > newRows) if (out.lastIndex > y) out.removeAt(out.lastIndex) else { val r = out.removeAt(0); if (main) past.addLast(r); if (main || other != null) y = maxOf(0, y - 1) }
            while (out.size < newRows) out.add(Row(newCols, 0))
            return out
        }
        screen = fit(screen, other == null)
        other = other?.let { fit(it, false) }
        cols = newCols; rows = newRows
        top = 0; bottom = rows - 1
        x = x.coerceIn(0, cols - 1); y = y.coerceIn(0, rows - 1); wrapNext = false
    }

    /** Everything to show: earlier lines first, then the screen, and where the cursor is among them. */
    @Synchronized
    fun snapshot(): View {
        val before = if (other == null) past.toList() else emptyList()
        return View(before.map(::line) + screen.map(::line), before.size + y, x, shown)
    }

    private fun line(r: Row): Line = r.ready ?: run {
        var end = r.letters.size
        while (end > 0 && (r.letters[end - 1] == ' '.code) && r.styles[end - 1] and (BACK_MASK or SWAP or UNDER) == 0L) end--
        val text = StringBuilder()
        val spans = ArrayList<Span>()
        var i = 0
        while (i < end) {
            val s = r.styles[i]
            val from = text.length
            while (i < end && r.styles[i] == s) { if (r.letters[i] != 0) text.appendCodePoint(r.letters[i]); i++ }
            if (s != 0L) {
                var f = ((s and FORE_MASK).toInt() - 1).takeIf { it >= 0 }
                var b = ((s and BACK_MASK shr 25).toInt() - 1).takeIf { it >= 0 }
                if (s and SWAP != 0L) { val t = f ?: PAPER_TEXT; f = b ?: PAPER; b = t }
                spans += Span(from, text.length, f, b, s and BOLD != 0L, s and UNDER != 0L)
            }
        }
        Line(text.toString(), spans).also { r.ready = it }
    }

    companion object {
        /** The usual colours of the page and of its letters. */
        const val PAPER = 0x0D0F12
        const val PAPER_TEXT = 0xE4E8EE
        private const val MOST_PAST = 3000
        private const val FORE_MASK = 0x1FFFFFFL
        private const val BACK_MASK = 0x1FFFFFFL shl 25
        private const val BOLD = 1L shl 50
        private const val UNDER = 1L shl 51
        private const val SWAP = 1L shl 52
        private const val LINES = "◆▒␉␌␍␊°±␤␋┘┐┌└┼⎺⎻─⎼⎽├┤┴┬│≤≥π≠£·"
        private val BASIC = intArrayOf(
            0x2B2F36, 0xE0626A, 0x8CC570, 0xE3B341, 0x62A8EA, 0xC27DDB, 0x4FB8C4, 0xC9D1D9,
            0x6B7480, 0xFF8A80, 0xB2E08E, 0xFFD479, 0x8CC8FF, 0xE0A3F5, 0x7FE0E8, 0xFFFFFF,
        )

        /** How many places a letter takes: none for marks that sit on the one before, two for Chinese, Japanese, Korean and emoji. */
        private fun width(c: Int): Int = when {
            c in 0x300..0x36F || c in 0x200B..0x200F || c in 0xFE00..0xFE0F -> 0
            c in 0x1100..0x115F || c in 0x2E80..0xA4CF || c in 0xAC00..0xD7A3 || c in 0xF900..0xFAFF || c in 0xFE30..0xFE6F || c in 0xFF00..0xFF60 || c in 0x1F300..0x1FAFF || c in 0x20000..0x3FFFD -> 2
            else -> 1
        }
    }
}
