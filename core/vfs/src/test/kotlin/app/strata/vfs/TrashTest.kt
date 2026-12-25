package app.strata.vfs

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun putListRestore() = runTest {
        val root = tmp.newFolder("vol")
        val f = File(root, "docs/a.txt").apply { parentFile.mkdirs(); writeText("hello") }
        val trash = Trash(File(root, ".bin").path)
        assertTrue(trash.put(f.path))
        assertFalse(f.exists())
        val item = trash.list().single()
        assertEquals("a.txt", item.name)
        assertEquals(5L, item.size)
        File(root, "docs/a.txt").writeText("newer")
        val restored = trash.restore(item)
        assertEquals("a (2).txt", File(restored).name)
        assertEquals("hello", File(restored).readText())
        assertTrue(trash.list().isEmpty())
    }

    @Test fun trimsTheOldestButNeverTheLastDay() = runTest {
        val root = tmp.newFolder("vol")
        val day = 86_400_000L
        var clock = 1_000 * day
        val trash = Trash(File(root, ".bin").path) { clock }
        for (n in 1..4) { trash.put(File(root, "$n").apply { writeText("x".repeat(100)) }.path); clock += day }
        assertEquals(2, trash.trimTo(250))
        assertEquals(listOf("4", "3"), trash.list().map { it.name })
        trash.put(File(root, "big").apply { writeText("x".repeat(9_000)) }.path)
        trash.trimTo(250)
        assertEquals(listOf("big"), trash.list().map { it.name })
    }

    @Test fun folderAndEmpty() = runTest {
        val root = tmp.newFolder("vol")
        val dir = File(root, "pics").apply { mkdirs() }
        File(dir, "1.jpg").writeText("12345678")
        val trash = Trash(File(root, ".bin").path)
        trash.put(dir.path)
        val item = trash.list().single()
        assertTrue(item.isDirectory)
        assertEquals(8L, item.size)
        trash.empty()
        assertTrue(trash.list().isEmpty())
        assertTrue(File(root, ".bin/files").listFiles()!!.isEmpty())
    }

    @Test fun purgeOld() = runTest {
        val root = tmp.newFolder("vol")
        var clock = 1_000L
        val trash = Trash(File(root, ".bin").path) { clock }
        File(root, "old.txt").writeText("x")
        trash.put(File(root, "old.txt").path)
        clock += 31L * 24 * 60 * 60 * 1000
        File(root, "new.txt").writeText("y")
        trash.put(File(root, "new.txt").path)
        assertEquals(1, trash.purgeOlderThan(30))
        assertEquals("new.txt", trash.list().single().name)
    }

    @Test fun containsGuardsBinFolder() {
        val trash = Trash("/vol/.bin")
        assertTrue(trash.contains("/vol/.bin/files/x"))
        assertFalse(trash.contains("/vol/Download"))
    }

    /** A memory card has a bin of its own, since nothing can be renamed from it to the phone; both show as one. */
    @Test
    fun aCardHasItsOwnBin() = runTest {
        val phone = java.nio.file.Files.createTempDirectory("phone").toFile()
        val card = java.nio.file.Files.createTempDirectory("card").toFile()
        try {
            var cards = listOf(File(card, ".bin").path)
            val trash = Trash(File(phone, ".bin").path, others = { cards })
            val mine = File(phone, "a.txt").apply { writeText("A") }
            val theirs = File(card, "DCIM/b.jpg").apply { parentFile.mkdirs(); writeText("BB") }
            assertTrue(trash.put(mine.path)); assertTrue(trash.put(theirs.path))
            assertEquals(1, File(card, ".bin/files").list()!!.size)
            assertEquals(1, File(phone, ".bin/files").list()!!.size)
            assertEquals(setOf("a.txt", "b.jpg"), trash.list().map { it.name }.toSet())
            assertTrue(trash.contains(File(card, ".bin/files/x").path))

            // Pulled out: its files aren't shown, and nothing about them is forgotten.
            cards = emptyList()
            assertEquals(listOf("a.txt"), trash.list().map { it.name })
            cards = listOf(File(card, ".bin").path)
            trash.restore(trash.list().first { it.name == "b.jpg" })
            assertEquals("BB", theirs.readText())

            trash.put(theirs.path)
            trash.empty()
            assertEquals(0, trash.list().size)
            assertEquals(0, File(card, ".bin/files").list()!!.size)
        } finally {
            phone.deleteRecursively(); card.deleteRecursively()
        }
    }
}
