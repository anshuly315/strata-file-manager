package app.strata.tools

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.Closeable
import java.io.File

/** A box on a page, as fractions of the page's width and height from its top left, as the page is shown. */
data class PageBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** One place the words were found: the page (from 0), a line of text around them, and where they sit. */
class PdfHit(val page: Int, val snippet: String, val boxes: List<PageBox>)

/** An entry in the PDF's table of contents, leading to [page] (from 0), or nowhere when -1. */
class PdfHeading(val title: String, val depth: Int, val page: Int)

/** A link on a page: to a web address, or to another page (from 0). */
class PdfLink(val box: PageBox, val uri: String?, val page: Int)

/**
 * What Android's page renderer can't give: the words on each page, the table of contents and links.
 * Read with pdfbox (Apache-2.0). One thing at a time: pdfbox is not safe to use from two threads.
 */
class PdfExtras private constructor(private val doc: PDDocument) : Closeable {
    val pageCount: Int get() = doc.numberOfPages

    @Synchronized
    override fun close() = doc.close()

    /** Turns a point in the page's own space (origin at the bottom left) into fractions of the page as shown. */
    private fun place(page: PDPage, x: Float, y: Float): Pair<Float, Float> {
        val crop = page.cropBox
        val u = (x - crop.lowerLeftX) / crop.width
        val v = (crop.upperRightY - y) / crop.height
        return when (((page.rotation % 360) + 360) % 360) {
            90 -> (1 - v) to u
            180 -> (1 - u) to (1 - v)
            270 -> v to (1 - u)
            else -> u to v
        }
    }

    private fun box(page: PDPage, x0: Float, y0: Float, x1: Float, y1: Float): PageBox {
        val (ax, ay) = place(page, x0, y0)
        val (bx, by) = place(page, x1, y1)
        return PageBox(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))
    }

    /** The page's words, each character with where it is (null for spaces and line breaks the reader added). */
    private class PageText(val text: String, val where: List<TextPosition?>, val width: Float, val height: Float)

    private fun read(index: Int): PageText {
        val chars = StringBuilder()
        val where = ArrayList<TextPosition?>()
        var width = 1f
        var height = 1f
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, positions: MutableList<TextPosition>) {
                for (p in positions) {
                    width = p.pageWidth
                    height = p.pageHeight
                    val u = p.unicode ?: continue
                    for (c in u) { chars.append(c); where += p }
                }
                chars.append(' ')
                where += null
            }
            override fun writeLineSeparator() { chars.append('\n'); where += null }
        }
        stripper.sortByPosition = true
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        stripper.getText(doc)
        return PageText(chars.toString(), where, width, height)
    }

    /** Every character on page [index] (from 0) with where it sits, for selecting text by hand. */
    @Synchronized
    fun glyphs(index: Int): PageGlyphs {
        val page = read(index)
        val boxes = page.where.map { p ->
            p?.let { PageBox(it.xDirAdj / page.width, (it.yDirAdj - it.heightDir) / page.height, (it.xDirAdj + it.widthDirAdj) / page.width, it.yDirAdj / page.height) }
        }
        return PageGlyphs(page.text, boxes)
    }

    /** All the words on page [index] (from 0), for copying. */
    @Synchronized
    fun pageText(index: Int): String = PDFTextStripper().apply { sortByPosition = true; startPage = index + 1; endPage = index + 1 }.getText(doc).trim()

    /** Where [query] is found, page by page, case ignored. Stops at [limit] places or when [cancelled]. */
    @Synchronized
    fun search(query: String, limit: Int = 500, cancelled: () -> Boolean, onPage: (Int) -> Unit): List<PdfHit> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val hits = ArrayList<PdfHit>()
        for (index in 0 until pageCount) {
            if (cancelled() || hits.size >= limit) break
            onPage(index)
            val page = try { read(index) } catch (_: Exception) { continue }
            // Runs of spaces and line breaks count as one space, so words split across lines are still found.
            val flat = page.text.replace('\n', ' ')
            var at = flat.indexOf(needle, 0, ignoreCase = true)
            while (at >= 0 && hits.size < limit) {
                val boxes = ArrayList<PageBox>()
                var line: TextPosition? = null
                var left = 0f; var top = 0f; var right = 0f; var bottom = 0f
                fun flush() { if (line != null) boxes += PageBox(left / page.width, top / page.height, right / page.width, bottom / page.height) }
                for (i in at until at + needle.length) {
                    val p = page.where.getOrNull(i) ?: continue
                    val pTop = p.yDirAdj - p.heightDir
                    if (line == null || kotlin.math.abs(p.yDirAdj - line.yDirAdj) > p.heightDir / 2) {
                        flush()
                        line = p; left = p.xDirAdj; right = p.xDirAdj + p.widthDirAdj; top = pTop; bottom = p.yDirAdj
                    } else {
                        left = minOf(left, p.xDirAdj); right = maxOf(right, p.xDirAdj + p.widthDirAdj)
                        top = minOf(top, pTop); bottom = maxOf(bottom, p.yDirAdj)
                    }
                }
                flush()
                val from = (at - 40).coerceAtLeast(0)
                val to = (at + needle.length + 60).coerceAtMost(flat.length)
                val snippet = (if (from > 0) "…" else "") + flat.substring(from, to).replace(Regex("\\s+"), " ").trim() + (if (to < flat.length) "…" else "")
                hits += PdfHit(index, snippet, boxes)
                at = flat.indexOf(needle, at + needle.length, ignoreCase = true)
            }
        }
        return hits
    }

    private fun pageOf(dest: PDDestination?): Int = try {
        val resolved = if (dest is PDNamedDestination) doc.documentCatalog.findNamedDestinationPage(dest) else dest
        when (resolved) {
            is PDPageDestination -> resolved.retrievePageNumber().takeIf { it >= 0 } ?: resolved.pageNumber
            else -> -1
        }
    } catch (_: Exception) {
        -1
    }

    /** The table of contents, top to bottom, with how deep each entry sits. Empty if the PDF has none. */
    @Synchronized
    fun contents(limit: Int = 2000): List<PdfHeading> {
        val out = ArrayList<PdfHeading>()
        fun walk(node: PDOutlineNode, depth: Int) {
            for (item in node.children()) {
                if (out.size >= limit || depth > 12) return
                val target = item.destination ?: (item.action as? PDActionGoTo)?.destination
                out += PdfHeading(item.title?.trim().orEmpty().ifEmpty { "Untitled" }, depth, pageOf(target))
                walk(item, depth + 1)
            }
        }
        runCatching { doc.documentCatalog.documentOutline?.let { walk(it, 0) } }
        return out
    }

    /** The links on page [index] (from 0). */
    @Synchronized
    fun links(index: Int): List<PdfLink> = try {
        val page = doc.getPage(index)
        page.annotations.filterIsInstance<PDAnnotationLink>().mapNotNull { link ->
            val r = link.rectangle ?: return@mapNotNull null
            val box = box(page, r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY)
            when (val action = link.action) {
                is PDActionURI -> action.uri?.let { PdfLink(box, it, -1) }
                is PDActionGoTo -> pageOf(action.destination).takeIf { it >= 0 }?.let { PdfLink(box, null, it) }
                else -> pageOf(link.destination).takeIf { it >= 0 }?.let { PdfLink(box, null, it) }
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        /** Opens [file] for its words, contents and links. Kept in temporary files rather than memory. */
        fun open(context: Context, file: File, password: String?): PdfExtras {
            PDFBoxResourceLoader.init(context.applicationContext)
            val memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)
            return PdfExtras(PDDocument.load(file, password.orEmpty(), memory))
        }
    }
}

/**
 * A page's characters in reading order, each with its box (null for the spaces and line breaks the
 * reader puts between runs of text). Picks words under a finger, and turns a run of characters into
 * the text to copy and the boxes to shade.
 */
class PageGlyphs(val text: String, val boxes: List<PageBox?>) {
    val isEmpty: Boolean get() = boxes.none { it != null }

    /** The character nearest to ([x], [y]), given as fractions of the page; its own line counts first. */
    fun nearest(x: Float, y: Float): Int? {
        var best: Int? = null
        var bestScore = Float.MAX_VALUE
        for ((i, b) in boxes.withIndex()) {
            if (b == null) continue
            val dy = when { y < b.top -> b.top - y; y > b.bottom -> y - b.bottom; else -> 0f }
            val dx = when { x < b.left -> b.left - x; x > b.right -> x - b.right; else -> 0f }
            val score = dy * 6 + dx
            if (score < bestScore) { bestScore = score; best = i }
        }
        return best
    }

    /** The word around character [i]: letters and digits on both sides; a lone mark is a word of its own. */
    fun wordAt(i: Int): IntRange {
        fun inWord(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’' || c == '-' || c == '_'
        if (i !in text.indices || !inWord(text[i])) return i..i
        var a = i
        var b = i
        while (a > 0 && boxes[a - 1] != null && inWord(text[a - 1])) a--
        while (b < text.lastIndex && boxes[b + 1] != null && inWord(text[b + 1])) b++
        return a..b
    }

    /** The whole page, from its first character to its last. */
    fun all(): IntRange? {
        val first = boxes.indexOfFirst { it != null }
        val last = boxes.indexOfLast { it != null }
        return if (first < 0) null else first..last
    }

    /** The text of [range], with the reader's extra spaces tidied and its line breaks kept. */
    fun textOf(range: IntRange): String =
        text.substring(range.first.coerceAtLeast(0), (range.last + 1).coerceAtMost(text.length))
            .lines().joinToString("\n") { it.replace(Regex(" {2,}"), " ").trim() }.trim()

    /** One box per line of [range], for shading what is selected. */
    fun linesOf(range: IntRange): List<PageBox> {
        val out = ArrayList<PageBox>()
        var cur: PageBox? = null
        for (i in range) {
            val b = boxes.getOrNull(i) ?: continue
            val c = cur
            cur = if (c != null && kotlin.math.abs(b.bottom - c.bottom) <= (b.bottom - b.top) / 2) {
                PageBox(minOf(c.left, b.left), minOf(c.top, b.top), maxOf(c.right, b.right), maxOf(c.bottom, b.bottom))
            } else {
                c?.let { out += it }
                b
            }
        }
        cur?.let { out += it }
        return out
    }
}
