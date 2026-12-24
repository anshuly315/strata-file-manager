package app.strata.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Whatever breaks off half way, the file that was there before is still there afterwards. (Audit of 24 December 2026, D1 to D7.) */
class NothingLostTest {
    @get:Rule val temp = TemporaryFolder()
    private fun File.p() = path.replace('\\', '/')

    /** The phone's files, but reading breaks off after [limit] bytes, as when Wi-Fi drops or a card is pulled. */
    private class Breaking(private val real: LocalFileSystem = LocalFileSystem(), var limit: Int = 5) : FileSystem by real {
        override fun openInput(path: String): InputStream = object : java.io.FilterInputStream(real.openInput(path)) {
            var got = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (got >= limit) throw IOException("connection lost")
                return super.read(b, off, minOf(len, limit - got)).also { got += it }
            }
        }
    }

    private fun hiddenLeft(dir: File) = dir.walk().filter { it.name.endsWith(PART_SUFFIX) }.toList()

    @Test
    fun replaceKeepsTheOldFileWhenTheCopyFails() = runBlocking {
        val from = File(temp.newFolder("a"), "x.txt").apply { writeText("the new contents") }
        val old = File(temp.newFolder("b"), "x.txt").apply { writeText("the old contents") }
        val fs = Breaking()
        val result = FileOperations().copy(listOf(fs to from.p()), fs, old.parentFile.p(), { ConflictChoice.REPLACE })
        assertEquals(1, result.failed.size)
        assertEquals("the old contents", old.readText())
        fs.limit = Int.MAX_VALUE
        assertEquals(1, FileOperations().copy(listOf(fs to from.p()), fs, old.parentFile.p(), { ConflictChoice.REPLACE }).done)
        assertEquals("the new contents", old.readText())
        assertEquals(emptyList<File>(), hiddenLeft(old.parentFile))
    }

    @Test
    fun moveReplacesAFileAndAFolderTakesAFilesPlace() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); val fs = LocalFileSystem()
        File(a, "x.txt").writeText("new"); File(b, "x.txt").writeText("old")
        assertEquals(1, FileOperations().move(listOf(fs to File(a, "x.txt").p()), fs, b.p(), { ConflictChoice.REPLACE }).done)
        assertEquals("new", File(b, "x.txt").readText()); assertFalse(File(a, "x.txt").exists())
        File(a, "y").mkdir(); File(a, "y/in.txt").writeText("in"); File(b, "y").writeText("a file called y")
        assertEquals(1, FileOperations().copy(listOf(fs to File(a, "y").p()), fs, b.p(), { ConflictChoice.REPLACE }).done)
        assertEquals("in", File(b, "y/in.txt").readText())
        assertEquals(emptyList<File>(), hiddenLeft(b))
    }

    @Test
    fun aBrokenSyncLeavesNoShortFileToComeBackOverTheGoodOne() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b")
        val good = File(a, "x.txt").apply { writeText("the good and newer contents"); setLastModified(1_700_000_000_000) }
        File(b, "x.txt").apply { writeText("older"); setLastModified(1_600_000_000_000) }
        val fs = Breaking(); val sync = FolderSync()
        assertEquals(1, sync.run(sync.plan(fs, a.p(), fs, b.p(), SyncMode.BOTH_WAYS)).failed.size)
        assertEquals("older", File(b, "x.txt").readText())
        assertEquals(emptyList<File>(), hiddenLeft(b))
        fs.limit = Int.MAX_VALUE
        sync.run(sync.plan(fs, a.p(), fs, b.p(), SyncMode.BOTH_WAYS))
        assertEquals("the good and newer contents", good.readText())
        assertEquals("the good and newer contents", File(b, "x.txt").readText())
    }

    @Test
    fun aFolderThatCannotBeReadStopsTheSync() {
        val a = temp.newFolder("a"); val b = temp.newFolder("b")
        File(a, "x.txt").apply { writeText("old"); setLastModified(1_600_000_000_000) }
        File(b, "x.txt").apply { writeText("much newer work"); setLastModified(1_700_000_000_000) }
        val real = LocalFileSystem()
        val fs = object : FileSystem by real {
            override suspend fun list(path: String): List<FileEntry> = if (path.endsWith("/b")) throw FileSystemException("server busy") else real.list(path)
        }
        assertEquals("server busy", assertThrows(FileSystemException::class.java) { runBlocking { FolderSync().plan(fs, a.p(), fs, b.p(), SyncMode.ONE_WAY) } }.message)
        // A folder that isn't there is still simply filled.
        assertEquals(1, runBlocking { FolderSync().plan(real, a.p(), real, File(temp.root, "none").p(), SyncMode.ONE_WAY) }.copies)
    }

    @Test
    fun aHalfWrittenFileIsNotSynced() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); val fs = LocalFileSystem()
        File(a, ".film.mkv$PART_SUFFIX").writeText("half")
        assertTrue(FolderSync().plan(fs, a.p(), fs, b.p(), SyncMode.BOTH_WAYS).isEmpty)
    }

    private fun vault(): Pair<Vault, List<VaultItem>> {
        val vault = Vault(temp.newFolder("v")).apply { create("one") }
        for (n in listOf("a", "b", "c")) vault.add("one", n, "/$n", 1, 1, n.byteInputStream())
        return vault to vault.items("one")
    }

    private fun Vault.read(password: String, item: VaultItem) = ByteArrayOutputStream().also { open(password, item, it) }.toString()

    @Test
    fun aPasswordChangeThatFailsLeavesTheVaultAsItWas() {
        val (vault, items) = vault()
        // The second file can't be read, standing in for the phone running full or the app being stopped.
        val locked = File(vault.dir, "${items[1].id}.aes"); val kept = locked.readBytes()
        locked.writeBytes(kept.copyOf(kept.size - 9))
        assertThrows(Exception::class.java) { vault.changePassword("one", "two") }
        locked.writeBytes(kept)
        assertTrue(vault.opens("one")); assertFalse(vault.opens("two"))
        assertEquals(listOf("a", "b", "c"), items.map { vault.read("one", it) })
        assertEquals(emptyList<String>(), vault.dir.list()!!.filter { it.endsWith(".rekey") || it.endsWith(".tmp") || it == "rekey.pending" })
    }

    @Test
    fun aPasswordChangeStoppedWhileSwappingIsFinishedNextTime() {
        for (stopAfter in 1..5) {
            val (vault, items) = vault()
            var swaps = 0
            assertThrows(IllegalStateException::class.java) { vault.changePassword("one", "two") { if (++swaps == stopAfter) error("the app was closed") } }
            // Opened afresh, as after a restart.
            val again = Vault(vault.dir)
            assertTrue("stopped after $stopAfter", again.opens("two")); assertFalse(again.opens("one"))
            assertEquals(listOf("a", "b", "c"), again.items("two").map { again.read("two", it) })
            assertEquals(3, items.size)
            assertEquals(emptyList<String>(), again.dir.list()!!.filter { it.endsWith(".rekey") || it == "rekey.pending" })
            vault.dir.deleteRecursively()
        }
    }

    @Test
    fun aPasswordChangeWorksAndAStrayFileFromAnOldTryIsCleared() {
        val (vault, items) = vault()
        File(vault.dir, "${items[0].id}.aes.rekey").writeText("left by a change that never finished")
        assertTrue(vault.opens("one"))
        vault.changePassword("one", "two")
        assertTrue(vault.opens("two")); assertFalse(vault.opens("one"))
        assertEquals(listOf("a", "b", "c"), vault.items("two").map { vault.read("two", it) })
    }

    @Test
    fun aSaveThatFailsLeavesTheFileAsItWas() = runBlocking {
        val file = File(temp.newFolder("d"), "notes.txt").apply { writeText("what was there") }
        val real = LocalFileSystem()
        val full = object : FileSystem by real {
            override fun openOutput(path: String): OutputStream = object : java.io.FilterOutputStream(real.openOutput(path)) {
                override fun write(b: ByteArray, off: Int, len: Int) { super.write(b, off, len / 2); throw IOException("No space left on device") }
            }
        }
        assertThrows(IOException::class.java) { runBlocking { full.writeWhole(file.p(), "the new and longer text".toByteArray()) } }
        assertEquals("what was there", file.readText())
        assertEquals(listOf("notes.txt"), file.parentFile.list()!!.toList())
        real.writeWhole(file.p(), "the new and longer text".toByteArray())
        assertEquals("the new and longer text", file.readText())
        real.writeWhole(File(file.parentFile, "fresh.txt").p(), "x".toByteArray())
        assertEquals(listOf("fresh.txt", "notes.txt"), file.parentFile.list()!!.sorted())
    }
}
