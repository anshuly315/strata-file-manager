package app.strata.vfs

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderSyncTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val fs = LocalFileSystem()
    private val sync = FolderSync()

    private fun File.put(rel: String, text: String, time: Long): File =
        resolve(rel).apply { parentFile.mkdirs(); writeText(text); setLastModified(time) }

    private fun setUp(): Pair<File, File> {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        a.put("same.txt", "x", 1_000_000)
        b.put("same.txt", "x", 1_001_000)
        a.put("newer-here.txt", "new", 3_000_000)
        b.put("newer-here.txt", "old", 2_000_000)
        a.put("newer-there.txt", "old", 2_000_000)
        b.put("newer-there.txt", "newer", 3_000_000)
        a.put("only-here/deep/file.txt", "deep", 1_000_000)
        b.put("only-there.txt", "extra", 1_000_000)
        return a to b
    }

    @Test
    fun oneWayCopiesMissingAndOlderButDeletesNothing() = runTest {
        val (a, b) = setUp()
        val plan = sync.plan(fs, a.path, fs, b.path, SyncMode.ONE_WAY)
        assertEquals(0, plan.deletes)
        assertEquals(2, plan.copies)
        sync.run(plan)
        assertEquals("new", b.resolve("newer-here.txt").readText())
        assertEquals("newer", b.resolve("newer-there.txt").readText())
        assertEquals("deep", b.resolve("only-here/deep/file.txt").readText())
        assertTrue(b.resolve("only-there.txt").exists())
        // Times are kept, so a second run finds nothing to do.
        assertTrue(sync.plan(fs, a.path, fs, b.path, SyncMode.ONE_WAY).isEmpty)
    }

    @Test
    fun bothWaysLetsTheNewerWin() = runTest {
        val (a, b) = setUp()
        sync.run(sync.plan(fs, a.path, fs, b.path, SyncMode.BOTH_WAYS))
        assertEquals("new", b.resolve("newer-here.txt").readText())
        assertEquals("newer", a.resolve("newer-there.txt").readText())
        assertEquals("extra", a.resolve("only-there.txt").readText())
        assertEquals("deep", b.resolve("only-here/deep/file.txt").readText())
        assertTrue(sync.plan(fs, a.path, fs, b.path, SyncMode.BOTH_WAYS).isEmpty)
    }

    @Test
    fun mirrorMakesTheOtherSideTheSame() = runTest {
        val (a, b) = setUp()
        val plan = sync.plan(fs, a.path, fs, b.path, SyncMode.MIRROR)
        assertEquals(1, plan.deletes)
        sync.run(plan)
        assertFalse(b.resolve("only-there.txt").exists())
        assertEquals("old", b.resolve("newer-there.txt").readText())
        assertEquals(a.walk().filter { it.isFile }.map { it.relativeTo(a).path }.sorted().toList(), b.walk().filter { it.isFile }.map { it.relativeTo(b).path }.sorted().toList())
        assertTrue(sync.plan(fs, a.path, fs, b.path, SyncMode.MIRROR).isEmpty)
    }
}
