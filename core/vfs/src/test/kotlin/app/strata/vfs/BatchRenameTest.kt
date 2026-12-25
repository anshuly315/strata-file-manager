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
    @Test
    fun namesTypedAsLines() {
        fun f(name: String) = FileEntry("/d/$name", name, false, 1, 0)
        val items = listOf(f("a.txt"), f("b.txt"), f("c.txt"))
        val plan = BatchRename.fromLines(items, "one.txt\nb.txt\r\n three.txt \n", listOf("a.txt", "b.txt", "c.txt", "z.txt"))
        org.junit.Assert.assertNull(plan.problem)
        org.junit.Assert.assertEquals(listOf("one.txt", "b.txt", "three.txt"), plan.steps.map { it.newName })
        org.junit.Assert.assertEquals(2, plan.changed)
        org.junit.Assert.assertTrue(BatchRename.fromLines(items, "x\ny").problem!!.contains("2 lines for 3 items"))
        org.junit.Assert.assertNotNull(BatchRename.fromLines(items, "x\nx\ny").problem)
        org.junit.Assert.assertNotNull(BatchRename.fromLines(items, "z.txt\nb.txt\nc.txt", listOf("a.txt", "b.txt", "c.txt", "z.txt")).problem)
        org.junit.Assert.assertNotNull(BatchRename.fromLines(items, "a/b\nb.txt\nc.txt").problem)
        org.junit.Assert.assertNotNull(BatchRename.fromLines(items, "\nb.txt\nc.txt").problem)
    }

    @Test
    fun rulesWorkOneAfterAnother() {
        fun f(name: String, date: Long) = FileEntry("/d/$name", name, false, 1, date)
        val items = listOf(f("b (copy).txt", 20), f("a (copy).txt", 10))
        val rules = listOf(
            RenameRule(find = " (copy)"),
            RenameRule(template = "{n}_{name}", digits = 2, order = RenameOrder.DATE),
            RenameRule(case = LetterCase.UPPER, newExtension = "md"),
        )
        val plan = BatchRename.plan(items, rules)
        assertNull(plan.problem)
        assertEquals(mapOf("b (copy).txt" to "02_B.md", "a (copy).txt" to "01_A.md"), plan.steps.associate { it.entry.name to it.newName })
        // Two that pass through the same name on the way are fine; only the last names count.
        val same = BatchRename.plan(items, listOf(RenameRule(template = "x"), RenameRule(template = "{name}{n}")))
        assertNull(same.problem)
        assertEquals(setOf("x1.txt", "x2.txt"), same.steps.map { it.newName }.toSet())
        // A step with a bad pattern stops the whole chain and changes nothing.
        val bad = BatchRename.plan(items, listOf(RenameRule(template = "x{n}"), RenameRule(find = "(", regex = true)))
        assertNotNull(bad.problem)
        assertEquals(0, bad.changed)
    }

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

    @Test
    fun mixplorerExtras() {
        val a = FileEntry("/trip/Paris/IMG_0001.JPG", "IMG_0001.JPG", false, 2_500_000, 1_700_000_000_000)
        val b = FileEntry("/trip/Paris/IMG_0002.JPG", "IMG_0002.JPG", false, 100, 1_600_000_000_000)
        // Cut "IMG_", count down by ten from 50, folder name in front, extension lower case.
        val plan = BatchRename.plan(
            listOf(a, b),
            RenameRule(template = "{parent} {n} {name}", removeFirst = 4, start = 50, step = -10, digits = 2, newExtension = "jpg"),
        )
        assertEquals(listOf("Paris 50 0001.jpg", "Paris 40 0002.jpg"), plan.steps.map { it.newName })
        // Numbered oldest first; inserting before the last two letters; sentence case; tidy spaces.
        val ordered = BatchRename.plan(
            listOf(a, b),
            RenameRule(template = "{n}  HELLO world", order = RenameOrder.DATE, insertText = "-x", insertAt = -3, case = LetterCase.SENTENCE, tidySpaces = true),
        )
        assertEquals(listOf("1 hello wor-xld.JPG", "2 hello wor-xld.JPG").sorted(), ordered.steps.map { it.newName }.sorted())
        assertEquals("IMG_0002.JPG", ordered.steps.first().entry.name)
        // Match case off by default; on, "img" no longer matches.
        assertEquals("photo_0001.JPG", BatchRename.plan(listOf(a), RenameRule(find = "img", replace = "photo")).steps[0].newName)
        assertEquals("IMG_0001.JPG", BatchRename.plan(listOf(a), RenameRule(find = "img", replace = "photo", matchCase = true)).steps[0].newName)
        // Facts from the file, and dates in any pattern; extension removed.
        val facts = BatchRename.Facts { mapOf("taken" to "1700000000000", "artist" to "AC/DC") }
        // An APK's name and version, as the app's own facts give them.
        val apk = BatchRename.Facts { mapOf("app" to "WhatsApp", "version" to "2.26.1") }
        val named = BatchRename.plan(listOf(a), RenameRule(template = "{app} {version}", newExtension = ""), facts = apk)
        org.junit.Assert.assertEquals("WhatsApp 2.26.1", named.steps[0].newName)
        val withFacts = BatchRename.plan(listOf(a), RenameRule(template = "{taken:yyyy} {artist} {size}", newExtension = ""), facts = facts)
        assertEquals("2023 AC-DC 2.4MB", withFacts.steps[0].newName)
    }

    /** A swap within the group and a name the place refuses: everything goes back to the names it had. */
    @Test
    fun aRefusedNamePutsEverythingBack() = kotlinx.coroutines.runBlocking {
        val d = java.nio.file.Files.createTempDirectory("rename").toFile()
        try {
            listOf("a", "b", "c", "d").forEach { java.io.File(d, it).writeText(it) }
            val real = LocalFileSystem()
            val fs = object : FileSystem by real {
                override suspend fun rename(path: String, newName: String): FileEntry {
                    if (newName == "z") throw FileSystemException("That name isn't allowed here")
                    return real.rename(path, newName)
                }
            }
            val e = real.list(d.path.replace('\\', '/')).associateBy { it.name }
            val plan = RenamePlan(listOf(RenameStep(e["a"]!!, "b"), RenameStep(e["b"]!!, "a"), RenameStep(e["d"]!!, "y"), RenameStep(e["c"]!!, "z")), null)
            val said = runCatching { BatchRename.apply(fs, plan) }.exceptionOrNull()?.message
            org.junit.Assert.assertEquals("That name isn't allowed here. Nothing was renamed.", said)
            org.junit.Assert.assertEquals(listOf("a=a", "b=b", "c=c", "d=d"), d.listFiles()!!.map { it.name + "=" + it.readText() }.sorted())
        } finally {
            d.deleteRecursively()
        }
    }
}
