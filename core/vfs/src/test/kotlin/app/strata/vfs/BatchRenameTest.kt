package app.strata.vfs

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BatchRenameTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun entry(name: String, dir: Boolean = false) = FileEntry("/x/$name", name, dir, 0, 0)

    @Test
    fun templateCounterAndExtension() {
        val plan = BatchRename.plan(
            listOf(entry("IMG_1.jpg"), entry("IMG_7.jpg"), entry("notes"), entry("Folder.v2", dir = true)),
            RenameRule(template = "Trip {n}", start = 9, digits = 3),
        )
        assertNull(plan.problem)
        assertEquals(listOf("Trip 009.jpg", "Trip 010.jpg", "Trip 011", "Trip 012"), plan.steps.map { it.newName })
    }

    @Test
    fun findReplaceRegexAndCase() {
        val files = listOf(entry("My Holiday Photo.JPG"), entry("my_second photo.png"))
        assertEquals(
            listOf("My-Holiday-Photo.JPG", "my_second-photo.png"),
            BatchRename.plan(files, RenameRule(find = " ", replace = "-")).steps.map { it.newName },
        )
        assertEquals(
            listOf("Photo My Holiday.JPG", "my_second photo.png"),
            BatchRename.plan(files, RenameRule(find = "^(My Holiday) (Photo)$", replace = "$2 $1", regex = true)).steps.map { it.newName },
        )
        assertEquals(
            listOf("MY HOLIDAY PHOTO.JPG", "MY_SECOND PHOTO.png"),
            BatchRename.plan(files, RenameRule(case = LetterCase.UPPER)).steps.map { it.newName },
        )
        assertEquals("My Holiday Photo.jpg", BatchRename.plan(files, RenameRule(template = "{name}.{ext}", case = LetterCase.TITLE)).steps[0].newName.let { it.dropLast(3) + "jpg" })
    }

    @Test
    fun problems() {
        val files = listOf(entry("a.txt"), entry("b.txt"))
        assertNotNull(BatchRename.plan(files, RenameRule(template = "same")).problem)
        assertNotNull(BatchRename.plan(files, RenameRule(template = "c{n}"), siblings = listOf("a.txt", "b.txt", "C1.txt")).problem)
        assertNotNull(BatchRename.plan(files, RenameRule(find = "(", regex = true)).problem)
        assertNotNull(BatchRename.plan(files, RenameRule(template = "a/{n}")).problem)
        assertNull(BatchRename.plan(files, RenameRule(template = "c{n}"), siblings = listOf("a.txt", "b.txt")).problem)
    }

    @Test
    fun swapsNamesWithoutLosingFiles() = runTest {
        val fs = LocalFileSystem()
        val dir = tmp.newFolder("r")
        File(dir, "1.txt").writeText("one")
        File(dir, "2.txt").writeText("two")
        File(dir, "3.txt").writeText("three")
        val entries = listOf("1.txt", "2.txt", "3.txt").map { fs.stat(File(dir, it).path)!! }
        // Shift every name up by one: 1 -> 2, 2 -> 3, 3 -> 4.
        val plan = BatchRename.plan(entries, RenameRule(template = "{n}", start = 2), siblings = dir.list()!!.toList())
        assertNull(plan.problem)
        assertEquals(3, BatchRename.apply(fs, plan))
        assertEquals("one", File(dir, "2.txt").readText())
        assertEquals("two", File(dir, "3.txt").readText())
        assertEquals("three", File(dir, "4.txt").readText())
        assertEquals(3, dir.list()!!.size)
    }
}
