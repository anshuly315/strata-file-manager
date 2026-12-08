package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Test

class SortingTest {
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
