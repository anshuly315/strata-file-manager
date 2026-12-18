package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFilesTest {
    @Test
    fun keepsEncodingAndLineEnds() {
        val windows = "one\r\ntwo\r\n".toByteArray()
        val doc = TextFiles.decode(windows)
        assertEquals("one\ntwo\n", doc.text)
        assertEquals("\r\n", doc.lineEnd)
        assertArrayEquals(windows, TextFiles.encode(doc.text, doc))

        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "héllo".toByteArray()
        val withBom = TextFiles.decode(bom)
        assertEquals("héllo", withBom.text)
        assertArrayEquals(bom, TextFiles.encode(withBom.text, withBom))

        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hi\n".toByteArray(Charsets.UTF_16LE)
        val wide = TextFiles.decode(utf16)
        assertEquals("hi\n", wide.text)
        assertTrue(!wide.binary)
        assertArrayEquals(utf16, TextFiles.encode(wide.text, wide))
    }

    @Test
    fun olderWesternFilesKeepTheirLetters() {
        // "café, naïve – €5" as an old Windows file stores it.
        val western = "café, naïve – €5\r\n".toByteArray(charset("windows-1252"))
        val doc = TextFiles.decode(western)
        assertEquals("café, naïve – €5\n", doc.text)
        assertEquals(TextFiles.WESTERN, doc.charset)
        assertArrayEquals(western, TextFiles.encode(doc.text, doc))
        // Valid UTF-8 stays UTF-8.
        assertEquals(Charsets.UTF_8, TextFiles.decode("café".toByteArray()).charset)
    }

    @Test
    fun refusesToSaveWhatTheEncodingCantHold() {
        val doc = TextFiles.decode("plain\n".toByteArray(charset("windows-1252")) + byteArrayOf(0xE9.toByte()))
        assertEquals(TextFiles.WESTERN, doc.charset)
        try {
            TextFiles.encode("line one\nnamaste नमस्ते", doc)
            org.junit.Assert.fail("should refuse")
        } catch (e: UnencodableTextException) {
            assertEquals("न", e.character)
            assertEquals(2, e.line)
        }
        assertEquals(null, TextFiles.firstUnencodable("😀", Charsets.UTF_8))
        // Moved to UTF-8, the same text saves.
        val utf8 = doc.copy(charset = Charsets.UTF_8)
        assertEquals("namaste नमस्ते", String(TextFiles.encode("namaste नमस्ते", utf8), Charsets.UTF_8))
    }

    @Test
    fun spotsBinary() {
        assertTrue(TextFiles.decode(byteArrayOf(1, 2, 0, 4)).binary)
        assertTrue(!TextFiles.decode("plain".toByteArray()).binary)
    }

    @Test
    fun findAndLines() {
        val text = "Alpha\nbeta alpha\nALPHA"
        assertEquals(listOf(0, 11, 17), TextFiles.find(text, "alpha"))
        assertEquals(listOf(11), TextFiles.find(text, "alpha", ignoreCase = false))
        assertEquals(0, TextFiles.lineStart(text, 1))
        assertEquals(6, TextFiles.lineStart(text, 2))
        assertEquals(17, TextFiles.lineStart(text, 99))
    }

    @Test(expected = TextTooLargeException::class)
    fun refusesHugeFiles() {
        TextFiles.readAll(ByteArray(100).inputStream(), 50)
    }
}
