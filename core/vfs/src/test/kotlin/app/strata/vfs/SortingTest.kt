package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Test

class SortingTest {
    private fun f(name: String, dir: Boolean = false, time: Long = 0) = FileEntry("/x/$name", name, dir, 1, time)

    @Test
    fun shuffleIsStablePerSeedAndChangesWithIt() {
        val list = (1..40).map { f("file$it.txt") }
        val a = list.arrange(ListOptions(sortKey = SortKey.SHUFFLE, shuffleSeed = 7)).map { it.name }
        val again = list.reversed().arrange(ListOptions(sortKey = SortKey.SHUFFLE, shuffleSeed = 7)).map { it.name }
        val b = list.arrange(ListOptions(sortKey = SortKey.SHUFFLE, shuffleSeed = 8)).map { it.name }
        org.junit.Assert.assertEquals(a, again)
        org.junit.Assert.assertNotEquals(a, b)
        org.junit.Assert.assertNotEquals(a, list.map { it.name })
        org.junit.Assert.assertEquals(list.map { it.name }.toSet(), a.toSet())
    }

    @Test
    fun pinnedComeFirstAndPatternsHide() {
        val list = listOf(f("b.txt"), f("a.txt"), f("docs", dir = true), f("Thumbs.db"), f("notes.tmp"), f("z.txt"))
        val shown = list.arrange(ListOptions(pinned = setOf("/x/z.txt"), hide = listOf("thumbs.db", "*.tmp", "a"))).map { it.name }
        org.junit.Assert.assertEquals(listOf("z.txt", "docs", "a.txt", "b.txt"), shown)
        val all = list.arrange(ListOptions(hide = listOf("*.tmp"), showHidden = true)).map { it.name }
        org.junit.Assert.assertTrue("notes.tmp" in all)
    }

    @Test
    fun organisePlans() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val dec = 1798000000000L // 2026-12-23
        val list = listOf(f("a.jpg", time = dec), f("b.MP3", time = dec), f("c.xyz"), f("sub", dir = true), f("9lives.pdf", time = 1700000000000L))
        org.junit.Assert.assertEquals(setOf("Images", "Audio", "Other", "Documents"), Organise.plan(list, OrganiseBy.TYPE).keys)
        org.junit.Assert.assertEquals(listOf("2023-11", "2026-12", "Undated"), Organise.plan(list, OrganiseBy.MONTH, utc).keys.toList())
        org.junit.Assert.assertEquals(listOf("0-9", "A", "B", "C"), Organise.plan(list, OrganiseBy.LETTER).keys.toList())
        org.junit.Assert.assertEquals("2026", Organise.folderFor(list[0], OrganiseBy.YEAR, utc))
    }

    private fun f(name: String, size: Long = 0, dir: Boolean = false, time: Long = 0) =
        FileEntry("/x/$name", name, dir, size, time)

    @Test fun naturalOrder() {
        val names = listOf("file10", "File2", "file1").sortedWith(NaturalOrder)
        assertEquals(listOf("file1", "File2", "file10"), names)
    }

    @Test fun foldersFirstAndHidden() {
        val list = listOf(f("b.txt"), f("A", dir = true), f(".hidden"), f("a.txt"))
        assertEquals(listOf("A", "a.txt", "b.txt"), list.arrange(ListOptions()).map { it.name })
        assertEquals(4, list.arrange(ListOptions(showHidden = true)).size)
    }

    @Test fun sizeDescending() {
        val list = listOf(f("s", 1), f("l", 100), f("m", 10))
        assertEquals(listOf("l", "m", "s"), list.arrange(ListOptions(SortKey.SIZE, descending = true)).map { it.name })
    }

    @Test fun filter() {
        val list = listOf(f("report.pdf"), f("photo.jpg"))
        assertEquals(listOf("report.pdf"), list.arrange(ListOptions(filter = "REP")).map { it.name })
    }
}
