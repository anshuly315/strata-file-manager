package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ViewersTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun hexEditsStayBesideTheFileUntilSaved() {
        val f = tmp.newFile("a.bin").apply { writeBytes(ByteArray(600_000) { (it % 251).toByte() }) }
        HexDocument(f).use { doc ->
            assertEquals(600_000L, doc.size)
            assertTrue(doc.write(5, 0x7F))
            assertTrue(doc.write(5, 0x11))
            assertFalse(doc.write(600_000, 1))
            assertEquals(0x11, doc.read(0, 16)[5].toInt())
            assertEquals(5.toByte(), f.readBytes()[5])          // the file itself is untouched
            assertEquals(5L, doc.undo())
            assertEquals(0x7F, doc.read(5, 1)[0].toInt())
            doc.undo()
            assertFalse(doc.isModified)
            doc.redo(); doc.redo()
            doc.save()
            assertFalse(doc.isModified)
        }
        assertEquals(0x11, f.readBytes()[5].toInt())
        assertEquals(600_000L, f.length())
    }

    @Test fun hexFindSeesAcrossPiecesAndUnsavedChanges() {
        val bytes = ByteArray(700_000)
        // Straddles the 256 KB join.
        "NEEDLE".toByteArray().copyInto(bytes, 262_141)
        val f = tmp.newFile("b.bin").apply { writeBytes(bytes) }
        HexDocument(f).use { doc ->
            assertEquals(262_141L, doc.find("NEEDLE".toByteArray()))
            assertEquals(-1L, doc.find("NEEDLE".toByteArray(), from = 262_142))
            doc.write(10, 'Z'.code.toByte())
            assertEquals(10L, doc.find(byteArrayOf('Z'.code.toByte())))
        }
        assertArrayEquals(byteArrayOf(0x4F, 0x6B, 0x1A), HexDocument.parseHex("4f 6B,0x1a"))
        assertEquals(null, HexDocument.parseHex("4g"))
        assertEquals("258 (big-endian 513)", HexDocument.inspect(byteArrayOf(2, 1)).first { it.first == "16-bit" }.second)
    }

    @Test fun pagerReadsAnyRunOfLines() {
        val lines = (0 until 5000).map { "line $it" + if (it % 7 == 0) " é" else "" }
        for ((name, end, last) in listOf(Triple("unix", "\n", true), Triple("dos", "\r\n", true), Triple("open", "\n", false))) {
            val text = lines.joinToString(end) + if (last) end else ""
            val f = tmp.newFile("$name.log").apply { writeText(text) }
            TextPager.open(f).use { p ->
                assertEquals(name, 5000, p.lineCount)
                assertEquals(name, lines.subList(0, 3), p.lines(0, 3))
                assertEquals(name, lines.subList(255, 258), p.lines(255, 3))
                assertEquals(name, lines.subList(4998, 5000), p.lines(4998, 10))
                assertEquals(name, 4321, p.find("LINE 4321"))
                assertEquals(name, -1, p.find("nowhere"))
            }
        }
        val empty = tmp.newFile("empty.log")
        TextPager.open(empty).use { assertEquals(0, it.lineCount); assertEquals(emptyList<String>(), it.lines(0, 5)) }
        val exact = tmp.newFile("exact.log").apply { writeText((0 until 512).joinToString("") { "x$it\n" }) }
        TextPager.open(exact).use { assertEquals(512, it.lineCount); assertEquals(listOf("x511"), it.lines(511, 5)) }
    }

    @Test fun diffNamesWhatWasTakenOutAndPutIn() {
        val a = listOf("one", "two", "three", "four")
        val b = listOf("one", "2", "three", "four", "five")
        val r = TextDiff.compare(a, b)
        assertEquals(2, r.added)
        assertEquals(1, r.removed)
        assertEquals(
            listOf("=one", "-two", "+2", "=three", "=four", "+five"),
            r.lines.map { (when (it.kind) { DiffLine.Kind.SAME -> "="; DiffLine.Kind.ADDED -> "+"; else -> "-" }) + it.text },
        )
        assertTrue(TextDiff.compare(a, a).same)
        assertEquals(4, TextDiff.compare(emptyList(), a).added)
    }

    @Test fun csvKeepsQuotedCellsWhole() {
        val rows = Csv.parse("name,note\r\n\"Rao, A\",\"said \"\"hi\"\"\nthen left\"\nlast,\n")
        assertEquals(listOf(listOf("name", "note"), listOf("Rao, A", "said \"hi\"\nthen left"), listOf("last", "")), rows)
        assertEquals('\t', Csv.separatorOf("a\tb\tc\n1\t2\t3\n"))
        assertEquals(';', Csv.separatorOf("a;b\n1,5;2\n"))
        assertEquals(2, Csv.parse("a,b\n1,2\n3,4\n", maxRows = 2).size)
    }
}
