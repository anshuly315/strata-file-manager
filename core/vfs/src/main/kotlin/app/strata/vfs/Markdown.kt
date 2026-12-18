package app.strata.vfs

/** A stretch of text within a line of Markdown, with how it is to look. */
data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    /** Where it leads, for a link. */
    val link: String? = null,
    /** The picture's address, for a picture within a line. [text] is then its description. */
    val image: String? = null,
)

/** One block of a Markdown file, top to bottom. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: List<MdSpan>) : MdBlock
    data class Paragraph(val text: List<MdSpan>) : MdBlock
    data class Code(val language: String, val text: String) : MdBlock
    /** [depth] is 1 for a quote, 2 for a quote inside a quote. */
    data class Quote(val depth: Int, val text: List<MdSpan>) : MdBlock
    /** [marker] is "•", a number such as "3.", or "☐" / "☑" for a task. [depth] starts at 0. */
    data class Item(val depth: Int, val marker: String, val text: List<MdSpan>) : MdBlock
    data class Table(val header: List<List<MdSpan>>, val rows: List<List<List<MdSpan>>>) : MdBlock
    data class Image(val description: String, val source: String) : MdBlock
    data object Rule : MdBlock
}

/**
 * Reads the Markdown most files use: headings, paragraphs, bold, italic, struck-through and code text,
 * links, pictures, lists with nesting and tasks, quotes, fenced code, tables and rules.
 * Raw HTML is shown as written.
 */
object Markdown {
    private val heading = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val bullet = Regex("^(\\s*)([-*+])\\s+(.*)$")
    private val numbered = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
    private val task = Regex("^\\[([ xX])]\\s+(.*)$")
    private val rule = Regex("^ {0,3}([-*_])( *\\1){2,} *$")
    private val fence = Regex("^ {0,3}(```+|~~~+)\\s*([^`\\s]*).*$")
    private val tableRule = Regex("^\\s*\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$")
    private val loneImage = Regex("^!\\[([^\\]]*)]\\(\\s*<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\s*\\)$")

    fun parse(text: String): List<MdBlock> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<MdBlock>()
        val para = ArrayList<String>()
        fun endParagraph() {
            if (para.isEmpty()) return
            val joined = para.joinToString(" ") { it.trim() }
            para.clear()
            val image = loneImage.matchEntire(joined)
            out += if (image != null) MdBlock.Image(image.groupValues[1], image.groupValues[2]) else MdBlock.Paragraph(inline(joined))
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fenced = fence.matchEntire(line)
            if (fenced != null) {
                endParagraph()
                val mark = fenced.groupValues[1]
                val body = ArrayList<String>()
                i++
                while (i < lines.size && !lines[i].trim().let { it.startsWith(mark) && it.all { c -> c == mark[0] } }) body += lines[i++]
                i++ // the closing fence, if there was one
                out += MdBlock.Code(fenced.groupValues[2], body.joinToString("\n"))
                continue
            }
            if (line.isBlank()) { endParagraph(); i++; continue }
            // Four spaces or a tab, outside a list: code as written.
            if (para.isEmpty() && (line.startsWith("    ") || line.startsWith("\t")) && out.lastOrNull() !is MdBlock.Item) {
                val body = ArrayList<String>()
                while (i < lines.size && (lines[i].startsWith("    ") || lines[i].startsWith("\t") || (lines[i].isBlank() && i + 1 < lines.size && lines[i + 1].startsWith("    ")))) {
                    body += lines[i].removePrefix("\t").removePrefix("    ")
                    i++
                }
                out += MdBlock.Code("", body.joinToString("\n").trimEnd())
                continue
            }
            heading.matchEntire(line)?.let { m ->
                endParagraph()
                out += MdBlock.Heading(m.groupValues[1].length, inline(m.groupValues[2]))
                i++
                return@let true
            }?.let { continue }
            // "Title" over a line of === or --- is a heading too.
            if (para.size == 1 && line.trim().let { it.length >= 2 && (it.all { c -> c == '=' } || it.all { c -> c == '-' }) }) {
                val title = para.single().trim()
                para.clear()
                out += MdBlock.Heading(if (line.trim()[0] == '=') 1 else 2, inline(title))
                i++
                continue
            }
            if (rule.matches(line)) { endParagraph(); out += MdBlock.Rule; i++; continue }
            if (line.trimStart().startsWith(">")) {
                endParagraph()
                var rest = line.trimStart()
                var depth = 0
                while (rest.startsWith(">")) { depth++; rest = rest.drop(1).trimStart() }
                // Lines of one quote that follow each other are one block.
                val last = out.lastOrNull()
                if (last is MdBlock.Quote && last.depth == depth && rest.isNotBlank() && i > 0 && lines[i - 1].trimStart().startsWith(">") && lines[i - 1].trimStart().trimStart('>', ' ').isNotBlank()) {
                    out[out.lastIndex] = MdBlock.Quote(depth, last.text + MdSpan(" ") + inline(rest))
                } else if (rest.isNotBlank()) {
                    out += MdBlock.Quote(depth, inline(rest))
                }
                i++
                continue
            }
            val item = bullet.matchEntire(line) ?: numbered.matchEntire(line)
            if (item != null) {
                endParagraph()
                val indent = item.groupValues[1].replace("\t", "    ").length
                var body = item.groupValues[3]
                var marker = if (item.groupValues[2][0].isDigit()) "${item.groupValues[2]}." else "•"
                task.matchEntire(body)?.let { t -> marker = if (t.groupValues[1] == " ") "☐" else "☑"; body = t.groupValues[2] }
                // Lines indented under an item, without a marker of their own, carry it on.
                i++
                while (i < lines.size && lines[i].isNotBlank() && lines[i].startsWith(" ") && bullet.matchEntire(lines[i]) == null && numbered.matchEntire(lines[i]) == null) {
                    body += " " + lines[i].trim()
                    i++
                }
                out += MdBlock.Item(indent / 2, marker, inline(body))
                continue
            }
            if (line.contains('|') && i + 1 < lines.size && tableRule.matches(lines[i + 1]) && lines[i + 1].contains('-')) {
                endParagraph()
                val header = cells(line)
                val rows = ArrayList<List<List<MdSpan>>>()
                i += 2
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    rows += cells(lines[i]).map(::inline)
                    i++
                }
                out += MdBlock.Table(header.map(::inline), rows)
                continue
            }
            para += line
            i++
        }
        endParagraph()
        // Items nest by how far in they are, relative to the least indented item of their list.
        return levelItems(out)
    }

    private fun levelItems(blocks: List<MdBlock>): List<MdBlock> {
        val out = ArrayList<MdBlock>(blocks.size)
        var i = 0
        while (i < blocks.size) {
            if (blocks[i] !is MdBlock.Item) { out += blocks[i++]; continue }
            var j = i
            while (j < blocks.size && blocks[j] is MdBlock.Item) j++
            val run = blocks.subList(i, j).map { it as MdBlock.Item }
            val depths = run.map { it.depth }.distinct().sorted()
            out += run.map { it.copy(depth = depths.indexOf(it.depth)) }
            i = j
        }
        return out
    }

    private fun cells(line: String): List<String> {
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var k = 0
        val s = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        while (k < s.length) {
            when {
                s[k] == '\\' && k + 1 < s.length && s[k + 1] == '|' -> { cell.append('|'); k++ }
                s[k] == '|' -> { out += cell.toString().trim(); cell.setLength(0) }
                else -> cell.append(s[k])
            }
            k++
        }
        out += cell.toString().trim()
        return out
    }

    /** The looks within one line: bold, italic, code, struck-through, links and pictures. */
    fun inline(text: String): List<MdSpan> {
        val out = ArrayList<MdSpan>()
        val plain = StringBuilder()
        var bold = false
        var italic = false
        var strike = false
        fun flush() {
            if (plain.isNotEmpty()) { out += MdSpan(plain.toString(), bold, italic, strike = strike); plain.setLength(0) }
        }
        fun wordChar(at: Int) = at in text.indices && text[at].isLetterOrDigit()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_{}[]()#+-.!|~<>" -> { plain.append(text[i + 1]); i += 2 }
                c == '`' -> {
                    var ticks = 1
                    while (i + ticks < text.length && text[i + ticks] == '`') ticks++
                    val close = text.indexOf("`".repeat(ticks), i + ticks)
                    if (close < 0) { plain.append(c); i++ } else {
                        flush()
                        out += MdSpan(text.substring(i + ticks, close).trim(), bold, italic, code = true, strike = strike)
                        i = close + ticks
                    }
                }
                c == '!' && i + 1 < text.length && text[i + 1] == '[' -> {
                    val link = linkAt(text, i + 1)
                    if (link == null) { plain.append(c); i++ } else {
                        flush()
                        out += MdSpan(link.first, image = link.second)
                        i = link.third
                    }
                }
                c == '[' -> {
                    val link = linkAt(text, i)
                    if (link == null) { plain.append(c); i++ } else {
                        flush()
                        // What the link shows may have looks of its own.
                        out += inline(link.first).map { it.copy(bold = it.bold || bold, italic = it.italic || italic, strike = it.strike || strike, link = link.second) }
                        i = link.third
                    }
                }
                c == '<' -> {
                    val close = text.indexOf('>', i)
                    val inside = if (close > 0) text.substring(i + 1, close) else ""
                    if (inside.startsWith("http://") || inside.startsWith("https://") || inside.startsWith("mailto:")) {
                        flush()
                        out += MdSpan(inside.removePrefix("mailto:"), bold, italic, strike = strike, link = inside)
                        i = close + 1
                    } else { plain.append(c); i++ }
                }
                (c == '*' || c == '_') && i + 1 < text.length && text[i + 1] == c -> {
                    val mark = "$c$c"
                    // Opens only if it closes later; "snake__case" inside a word is left alone.
                    val inWord = c == '_' && wordChar(i - 1) && wordChar(i + 2)
                    if (!inWord && (bold || text.indexOf(mark, i + 2) > 0)) { flush(); bold = !bold; i += 2 } else { plain.append(mark); i += 2 }
                }
                c == '*' || c == '_' -> {
                    val inWord = c == '_' && wordChar(i - 1) && wordChar(i + 1)
                    val spaced = !italic && (i + 1 >= text.length || text[i + 1].isWhitespace())
                    if (!inWord && !spaced && (italic || text.indexOf(c, i + 1) > 0)) { flush(); italic = !italic; i++ } else { plain.append(c); i++ }
                }
                c == '~' && i + 1 < text.length && text[i + 1] == '~' -> {
                    if (strike || text.indexOf("~~", i + 2) > 0) { flush(); strike = !strike; i += 2 } else { plain.append("~~"); i += 2 }
                }
                else -> { plain.append(c); i++ }
            }
        }
        flush()
        return out
    }

    /** At "[" in [text]: what it shows, where it leads and where the link ends; null if this is no link. */
    private fun linkAt(text: String, open: Int): Triple<String, String, Int>? {
        var depth = 0
        var close = -1
        for (k in open until text.length) {
            if (text[k] == '\\') continue
            if (text[k] == '[') depth++
            if (text[k] == ']') { depth--; if (depth == 0) { close = k; break } }
        }
        if (close < 0 || close + 1 >= text.length || text[close + 1] != '(') return null
        val end = text.indexOf(')', close + 2)
        if (end < 0) return null
        // The address, without a "title in quotes" after it.
        val target = text.substring(close + 2, end).trim().substringBefore(" \"").trim().removeSurrounding("<", ">")
        return Triple(text.substring(open + 1, close), target, end + 1)
    }
}
