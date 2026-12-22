package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BooksTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun zip(name: String, files: Map<String, String>): File {
        val file = File(temp.root, name)
        ZipOutputStream(file.outputStream()).use { out ->
            for ((path, text) in files) {
                out.putNextEntry(ZipEntry(path))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private val container = """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""

    @Test
    fun epub3WithNav() {
        val opf = """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>The Quiet Hours</dc:title><dc:creator>A. Writer</dc:creator></metadata>
            <manifest>
              <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
              <item id="c1" href="text/one.xhtml" media-type="application/xhtml+xml"/>
              <item id="c2" href="text/two%20b.xhtml" media-type="application/xhtml+xml"/>
              <item id="pic" href="img/cover.jpg" media-type="image/jpeg" properties="cover-image"/>
              <item id="css" href="style.css" media-type="text/css"/>
            </manifest>
            <spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>"""
        val nav = """<html><body><nav><ol><li><a href="text/one.xhtml">Morning <b>light</b></a></li>
            <li><a href="text/two%20b.xhtml#top">Two &amp; a half</a></li></ol></nav></body></html>"""
        val file = zip(
            "book.epub",
            mapOf(
                "mimetype" to "application/epub+zip", "META-INF/container.xml" to container, "OEBPS/content.opf" to opf,
                "OEBPS/nav.xhtml" to nav, "OEBPS/text/one.xhtml" to "<html><body>One</body></html>",
                "OEBPS/text/two b.xhtml" to "<html><body>Two</body></html>", "OEBPS/img/cover.jpg" to "x", "OEBPS/style.css" to "p{}",
            ),
        )
        Epub.open(file).use { book ->
            assertEquals("The Quiet Hours", book.title)
            assertEquals("A. Writer", book.author)
            assertEquals(listOf("OEBPS/text/one.xhtml", "OEBPS/text/two b.xhtml"), book.chapters.map { it.path })
            assertEquals(listOf("Morning light", "Two & a half"), book.chapters.map { it.title })
            assertEquals("OEBPS/img/cover.jpg", book.cover)
            assertTrue(String(book.read("OEBPS/text/two b.xhtml")!!).contains("Two"))
            assertNotNull(book.read("/OEBPS/text/two%20b.xhtml"))
            assertNull(book.read("OEBPS/nope.xhtml"))
            assertEquals(1, book.chapterOf("OEBPS/text/two%20b.xhtml#note"))
            assertEquals(-1, book.chapterOf("OEBPS/style.css"))
        }
        assertEquals("OEBPS/img/a.png", Epub.resolve("OEBPS/text", "../img/a.png"))
        assertEquals("a.png", Epub.resolve("", "../../a.png"))
        assertEquals("text/html", Epub.mime("x/One.XHTML"))
    }

    @Test
    fun epub2WithNcxAndNoNames() {
        val opf = """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Old Book</dc:title><meta name="cover" content="cv"/></metadata>
            <manifest>
              <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
              <item id="a" href="a.html" media-type="application/xhtml+xml"/>
              <item id="b" href="b.html" media-type="application/xhtml+xml"/>
              <item id="cv" href="c.png" media-type="image/png"/>
            </manifest>
            <spine toc="ncx"><itemref idref="a"/><itemref idref="b"/></spine></package>"""
        val ncx = """<ncx><navMap><navPoint id="1"><navLabel><text>Start here</text></navLabel><content src="a.html"/></navPoint></navMap></ncx>"""
        val file = zip(
            "old.epub",
            mapOf("META-INF/container.xml" to container, "OEBPS/content.opf" to opf, "OEBPS/toc.ncx" to ncx, "OEBPS/a.html" to "a", "OEBPS/b.html" to "b", "OEBPS/c.png" to "p"),
        )
        Epub.open(file).use { book ->
            assertEquals(listOf("Start here", "Part 2"), book.chapters.map { it.title })
            assertEquals("OEBPS/c.png", book.cover)
        }
    }

    @Test
    fun notABook() {
        val plain = File(temp.root, "x.epub").apply { writeText("hello") }
        try {
            Epub.open(plain)
            fail("A text file opened as a book")
        } catch (e: EpubException) {
            assertTrue(e.message!!.contains("isn't an EPUB"))
        }
        try {
            Epub.open(zip("y.epub", mapOf("a.txt" to "a")))
            fail("A plain zip opened as a book")
        } catch (_: EpubException) {
        }
    }

    @Test
    fun comicPagesInReadingOrder() {
        val file = zip(
            "c.cbz",
            mapOf("p10.jpg" to "ten", "p2.jpg" to "two", "P1.PNG" to "one", "notes.txt" to "n", "__MACOSX/p1.jpg" to "x", ".thumb.jpg" to "t", "ch2/p1.webp" to "c2"),
        )
        Comic.open(file, File(temp.root, "scratch")).use { comic ->
            assertEquals(listOf("ch2/p1.webp", "P1.PNG", "p2.jpg", "p10.jpg"), comic.pages)
            assertEquals("two", String(comic.page(2)!!))
            assertNull(comic.page(9))
        }
    }

    @Test
    fun comicInATarIsUnpackedOnceAndCleared() {
        // A .cbt is a tar; write a tiny one by hand: one 512-byte header, the data padded, two empty blocks.
        fun entry(name: String, data: ByteArray): ByteArray {
            val header = ByteArray(512)
            name.toByteArray().copyInto(header)
            "0000644\u0000".toByteArray().copyInto(header, 100)
            "0000000\u0000".toByteArray().copyInto(header, 108)
            "0000000\u0000".toByteArray().copyInto(header, 116)
            String.format("%011o\u0000", data.size).toByteArray().copyInto(header, 124)
            "00000000000\u0000".toByteArray().copyInto(header, 136)
            "        ".toByteArray().copyInto(header, 148)
            header[156] = '0'.code.toByte()
            "ustar\u000000".toByteArray().copyInto(header, 257)
            val sum = header.sumOf { it.toInt() and 0xff }
            String.format("%06o\u0000 ", sum).toByteArray().copyInto(header, 148)
            return header + data + ByteArray((512 - data.size % 512) % 512)
        }
        val file = File(temp.root, "c.cbt")
        file.writeBytes(entry("b.jpg", "bee".toByteArray()) + entry("a.jpg", "ay".toByteArray()) + ByteArray(1024))
        val scratch = File(temp.root, "scratch2")
        val comic = Comic.open(file, scratch)
        assertEquals(listOf("a.jpg", "b.jpg"), comic.pages)
        assertEquals("bee", String(comic.page(1)!!))
        comic.close()
        assertFalse(scratch.exists())
        // Still not offered as an archive to browse.
        assertFalse(Archives.canOpen("c.cbt"))
        assertFalse(Archives.canOpen("book.epub"))
    }
}
