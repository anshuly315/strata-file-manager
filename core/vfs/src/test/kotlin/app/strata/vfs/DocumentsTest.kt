package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DocumentsTest {
    @Test fun jsonBecomesATree() {
        val root = DataTree.json("""{"name": "Aé\n", "tags": ["x", 2, -1.5e3, true, null], "inner": {"k": {}} , "e": []}""")
        assertEquals(TreeNode.Kind.OBJECT, root.kind)
        assertEquals(listOf("name", "tags", "inner", "e"), root.children.map { it.name })
        assertEquals("Aé\n", root.children[0].value)
        val tags = root.children[1]
        assertEquals(listOf("x", "2", "-1.5e3", "true", "null"), tags.children.map { it.value })
        assertEquals(listOf(TreeNode.Kind.TEXT, TreeNode.Kind.NUMBER, TreeNode.Kind.NUMBER, TreeNode.Kind.WORD, TreeNode.Kind.WORD), tags.children.map { it.kind })
        assertEquals(listOf("0", "1", "2", "3", "4"), tags.children.map { it.name })
        assertEquals(10, root.size)
        assertEquals("json", DataTree.kindOf("  [1]"))
        assertEquals("xml", DataTree.kindOf("﻿<a/>"))
        assertNull(DataTree.kindOf("hello"))
    }

    @Test fun brokenJsonSaysWhere() {
        for ((text, part) in listOf("{\n\"a\": 1,\n}" to "Line 3", "[1 2]" to "\",\" or \"]\"", "{\"a\": tru}" to "not a value", "[1] x" to "follows", "\"open" to "not closed", "[".repeat(500) to "deep")) {
            try { DataTree.json(text); fail("should not read: $text") } catch (e: DataFormatException) { assertTrue("${e.message} lacks $part", e.message!!.contains(part)) }
        }
    }

    @Test fun xmlBecomesATree() {
        val root = DataTree.xml("""<?xml version="1.0"?><app id="7"><name>Strata</name><!-- note --><list><i>1</i><i>2</i></list>loose<empty/></app>""".toByteArray())
        assertEquals("app", root.name)
        assertEquals(listOf("id", "name", "list", "text", "empty"), root.children.map { it.name })
        assertEquals("7", root.children[0].value)
        assertEquals(TreeNode.Kind.ATTRIBUTE, root.children[0].kind)
        assertEquals("Strata", root.children[1].value)
        assertEquals(listOf("1", "2"), root.children[2].children.map { it.value })
        assertEquals("loose", root.children[3].value)
        try { DataTree.xml("<a><b></a>".toByteArray()); fail() } catch (_: DataFormatException) { }
    }

    @Test fun xmlDoesNotFetchOtherFiles() {
        val secret = java.io.File.createTempFile("secret", ".txt").apply { writeText("TOP-SECRET"); deleteOnExit() }
        val text = """<?xml version="1.0"?><!DOCTYPE a [<!ENTITY x SYSTEM "${secret.toURI()}">]><a>&x;</a>"""
        val shown = try { DataTree.xml(text.toByteArray()).let { it.value.orEmpty() + it.children.joinToString { c -> c.value.orEmpty() } } } catch (_: DataFormatException) { "" }
        assertTrue(shown, !shown.contains("TOP-SECRET"))
    }

    @Test fun markdownBlocks() {
        val md = """
            # Title #
            First line
            second line.

            Sub
            ---
            - one
              - [x] done
              - [ ] todo
            1. first
               carried on
            > quoted
            > more

            ```kotlin
            val x = 1
            # not a heading
            ```
            | A | B |
            |---|:-:|
            | 1 | `c\|d` |

            ***
            ![cat](pics/cat.png)
        """.trimIndent()
        val blocks = Markdown.parse(md)
        fun text(spans: List<MdSpan>) = spans.joinToString("") { it.text }
        val kinds = blocks.map { it::class.simpleName }
        assertEquals(listOf("Heading", "Paragraph", "Heading", "Item", "Item", "Item", "Item", "Quote", "Code", "Table", "Rule", "Image"), kinds)
        assertEquals("Title", text((blocks[0] as MdBlock.Heading).text))
        assertEquals("First line second line.", text((blocks[1] as MdBlock.Paragraph).text))
        assertEquals(2, (blocks[2] as MdBlock.Heading).level)
        assertEquals(listOf(0 to "•", 1 to "☑", 1 to "☐", 0 to "1."), blocks.subList(3, 7).map { (it as MdBlock.Item).depth to it.marker })
        assertEquals("first carried on", text((blocks[6] as MdBlock.Item).text))
        assertEquals("quoted more", text((blocks[7] as MdBlock.Quote).text))
        assertEquals(MdBlock.Code("kotlin", "val x = 1\n# not a heading"), blocks[8])
        val table = blocks[9] as MdBlock.Table
        assertEquals(listOf("A", "B"), table.header.map(::text))
        assertEquals(listOf("1", "c|d"), table.rows.single().map(::text))
        assertEquals(MdBlock.Image("cat", "pics/cat.png"), blocks[11])
    }

    @Test fun markdownInline() {
        val spans = Markdown.inline("a **bold _both_** `co*de` ~~gone~~ [see **this**](http://x.y \"t\") snake_case_name 2 * 3 \\*lit\\* <https://z.w> ![p](i.png)")
        assertEquals(
            listOf(
                MdSpan("a "), MdSpan("bold ", bold = true), MdSpan("both", bold = true, italic = true), MdSpan(" "),
                MdSpan("co*de", code = true), MdSpan(" "), MdSpan("gone", strike = true), MdSpan(" "),
                MdSpan("see ", link = "http://x.y"), MdSpan("this", bold = true, link = "http://x.y"),
                MdSpan(" snake_case_name 2 * 3 *lit* "), MdSpan("https://z.w", link = "https://z.w"), MdSpan(" "), MdSpan("p", image = "i.png"),
            ),
            spans,
        )
        assertEquals(listOf(MdSpan("lone * star and _ under")), Markdown.inline("lone * star and _ under"))
    }

    @Test fun fontFactsFromTables() {
        // A font made by hand: three tables, one name in Windows English and one only in old Mac form.
        fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
        fun u32(v: Int) = u16(v shr 16) + u16(v and 0xFFFF)
        val family = "Test Sans".toByteArray(Charsets.UTF_16BE)
        val style = "Bold".toByteArray(Charsets.ISO_8859_1)
        val name = u16(0) + u16(2) + u16(6 + 24) +
            u16(3) + u16(1) + u16(0x409) + u16(1) + u16(family.size) + u16(0) +
            u16(1) + u16(0) + u16(0) + u16(2) + u16(style.size) + u16(family.size) +
            family + style
        val maxp = u32(0x00010000) + u16(321) + ByteArray(26)
        val head = ByteArray(18) + u16(2048) + ByteArray(34)
        val tables = listOf("head" to head, "maxp" to maxp, "name" to name)
        var offset = 12 + tables.size * 16
        var directory = byteArrayOf(0, 1, 0, 0) + u16(tables.size) + ByteArray(6)
        var body = ByteArray(0)
        for ((tag, data) in tables) {
            directory += tag.toByteArray() + u32(0) + u32(offset) + u32(data.size)
            body += data
            offset += data.size
        }
        val facts = FontFacts.read(directory + body)!!
        assertEquals("TrueType", facts.kind)
        assertEquals("Test Sans", facts.family)
        assertEquals("Bold", facts.style)
        assertEquals(321, facts.glyphs)
        assertEquals(2048, facts.unitsPerEm)
        assertNull(FontFacts.read("not a font at all".toByteArray()))
        assertNull(FontFacts.read(byteArrayOf(0, 1, 0, 0, 0, 9)))
    }

    @Test fun archivesCompareByNameAndSize() {
        val r = ArchiveCompare.compare(mapOf("/a" to 1L, "/b" to 2L, "/c" to 3L), mapOf("/b" to 2L, "/c" to 30L, "/d" to 4L))
        assertEquals(1, r.sameCount)
        assertEquals(
            listOf("/a" to EntryDifference.Kind.ONLY_FIRST, "/c" to EntryDifference.Kind.DIFFERENT_SIZE, "/d" to EntryDifference.Kind.ONLY_SECOND),
            r.differences.map { it.path to it.kind },
        )
    }
}
