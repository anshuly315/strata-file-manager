package app.strata.vfs

import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** Thrown when a file that should be an e-book can't be read as one. */
class EpubException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * An EPUB e-book opened for reading: its title, its chapters in reading order, and any file inside
 * it (a chapter's page, a picture, a style sheet) by its path. Books locked with DRM can't be read.
 */
class Epub private constructor(private val zip: ZipFile) : Closeable {
    class Chapter(
        /** The chapter's file inside the book, from the top of the archive. */
        val path: String,
        val title: String,
    )

    var title: String = ""
        private set
    var author: String = ""
        private set

    /** The picture on the front, as a path inside the book, when the book names one. */
    var cover: String? = null
        private set
    var chapters: List<Chapter> = emptyList()
        private set

    /** A file inside the book, or null if it isn't there. */
    fun read(path: String): ByteArray? {
        val wanted = path.removePrefix("/")
        val entry = zip.getEntry(wanted) ?: zip.getEntry(decode(wanted)) ?: return null
        if (entry.isDirectory) return null
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    /** Which chapter a link inside the book leads to, or -1. */
    fun chapterOf(path: String): Int {
        val clean = decode(path.removePrefix("/").substringBefore('#').substringBefore('?'))
        return chapters.indexOfFirst { it.path == clean }
    }

    override fun close() = zip.close()

    private fun load() {
        if (zip.getEntry("META-INF/encryption.xml") != null && zip.getEntry("META-INF/rights.xml") != null) {
            throw EpubException("This book is locked by its seller (DRM), so only the seller's app can open it")
        }
        val container = read("META-INF/container.xml") ?: throw EpubException("This isn't an EPUB book: it has no contents page")
        val opfPath = Regex("""full-path\s*=\s*["']([^"']+)["']""").find(String(container, Charsets.UTF_8))?.groupValues?.get(1)
            ?: throw EpubException("This EPUB doesn't say where its contents are")
        val opfBytes = read(opfPath) ?: throw EpubException("This EPUB's list of chapters is missing")
        val base = opfPath.substringBeforeLast('/', "")
        val doc = try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            // Books are files from anywhere: nothing outside the book is ever fetched while reading one.
            runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.isExpandEntityReferences = false }
            factory.newDocumentBuilder().parse(opfBytes.inputStream())
        } catch (e: Exception) {
            throw EpubException("This EPUB's list of chapters can't be read", e)
        }
        fun elements(name: String): List<Element> {
            val out = ArrayList<Element>()
            val all = doc.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val e = all.item(i) as? Element ?: continue
                if (e.tagName.substringAfter(':') == name) out += e
            }
            return out
        }
        title = elements("title").firstOrNull()?.textContent?.trim().orEmpty()
        author = elements("creator").firstOrNull()?.textContent?.trim().orEmpty()

        class Item(val href: String, val type: String, val properties: String)
        val items = LinkedHashMap<String, Item>()
        for (e in elements("item")) {
            val href = e.getAttribute("href")
            if (href.isEmpty()) continue
            items[e.getAttribute("id")] = Item(resolve(base, decode(href)), e.getAttribute("media-type"), e.getAttribute("properties"))
        }
        val spine = elements("itemref").mapNotNull { items[it.getAttribute("idref")] }
            .filter { it.type.isEmpty() || "html" in it.type || "xml" in it.type }

        // Chapter names come from the book's own contents list: EPUB 3's "nav" page, or EPUB 2's "ncx".
        val names = HashMap<String, String>()
        val nav = items.values.firstOrNull { "nav" in it.properties.split(' ') }
        if (nav != null) {
            val text = read(nav.href)?.let { String(it, Charsets.UTF_8) }.orEmpty()
            val folder = nav.href.substringBeforeLast('/', "")
            for (m in Regex("""<a\b[^>]*?href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(text)) {
                val target = resolve(folder, decode(m.groupValues[1].substringBefore('#')))
                names.putIfAbsent(target, plain(m.groupValues[2]))
            }
        }
        val ncxId = elements("spine").firstOrNull()?.getAttribute("toc").orEmpty()
        val ncx = items[ncxId] ?: items.values.firstOrNull { it.type == "application/x-dtbncx+xml" }
        if (ncx != null) {
            val text = read(ncx.href)?.let { String(it, Charsets.UTF_8) }.orEmpty()
            val folder = ncx.href.substringBeforeLast('/', "")
            val point = Regex("""<navLabel>\s*<text>(.*?)</text>\s*</navLabel>\s*<content\b[^>]*?src\s*=\s*["']([^"']+)["']""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            for (m in point.findAll(text)) {
                val target = resolve(folder, decode(m.groupValues[2].substringBefore('#')))
                names.putIfAbsent(target, plain(m.groupValues[1]))
            }
        }
        chapters = spine.mapIndexed { i, item -> Chapter(item.href, names[item.href]?.takeIf { it.isNotBlank() } ?: "Part ${i + 1}") }
        if (chapters.isEmpty()) throw EpubException("This EPUB has no chapters to read")

        val coverId = elements("meta").firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
        cover = (items.values.firstOrNull { "cover-image" in it.properties.split(' ') } ?: items[coverId])?.href
    }

    companion object {
        fun open(file: File): Epub {
            val zip = try {
                ZipFile(file)
            } catch (e: Exception) {
                throw EpubException("${file.name} isn't an EPUB book, or it is damaged", e)
            }
            val book = Epub(zip)
            try {
                book.load()
            } catch (e: Exception) {
                zip.close()
                throw if (e is EpubException) e else EpubException("${file.name} can't be read as a book", e)
            }
            return book
        }

        /** [href] as written inside a file in [folder], as a path from the top of the book. */
        fun resolve(folder: String, href: String): String {
            val parts = ArrayList<String>()
            val from = if (href.startsWith("/")) href else if (folder.isEmpty()) href else "$folder/$href"
            for (part in from.split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                    else -> parts += part
                }
            }
            return parts.joinToString("/")
        }

        private fun decode(text: String): String = try {
            java.net.URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            text
        }

        private fun plain(html: String): String = html.replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim()

        /** The kind of a file inside a book, for showing it. */
        fun mime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
            "xhtml", "html", "htm", "xml" -> "text/html"
            "css" -> "text/css"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "js" -> "text/javascript"
            else -> "application/octet-stream"
        }
    }
}
