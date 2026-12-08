package app.strata.vfs

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileOperationsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val fs = LocalFileSystem()
    private val ops = FileOperations(bufferSize = 4)

    private fun tree(): Pair<File, File> {
        val src = tmp.newFolder("src")
        File(src, "a.txt").writeText("hello")
        File(src, "sub").mkdir()
        File(src, "sub/b.txt").writeText("world!")
        val dst = tmp.newFolder("dst")
        return src to dst
    }

    @Test fun copyFolderWithProgress() = runTest {
        val (src, dst) = tree()
        var last: Progress? = null
        val r = ops.copy(listOf(fs to src.path), fs, dst.path, { ConflictChoice.SKIP }) { last = it }
        assertEquals(1, r.done)
        assertEquals("world!", File(dst, "src/sub/b.txt").readText())
        assertEquals(2, last!!.filesTotal)
        assertEquals(11L, last!!.bytesDone)
        assertTrue(src.exists())
    }

    @Test fun moveRemovesSource() = runTest {
        val (src, dst) = tree()
        ops.move(listOf(fs to File(src, "a.txt").path), fs, dst.path, { ConflictChoice.SKIP })
        assertFalse(File(src, "a.txt").exists())
        assertEquals("hello", File(dst, "a.txt").readText())
    }

    @Test fun conflictKeepBothAndReplace() = runTest {
        val (src, dst) = tree()
        File(dst, "a.txt").writeText("old")
        ops.copy(listOf(fs to File(src, "a.txt").path), fs, dst.path, { ConflictChoice.KEEP_BOTH })
        assertEquals("hello", File(dst, "a (2).txt").readText())
        assertEquals("old", File(dst, "a.txt").readText())
        ops.copy(listOf(fs to File(src, "a.txt").path), fs, dst.path, { ConflictChoice.REPLACE })
        assertEquals("hello", File(dst, "a.txt").readText())
    }

    @Test fun pasteIntoSameFolderKeepsBoth() = runTest {
        val (src, _) = tree()
        ops.copy(listOf(fs to File(src, "a.txt").path), fs, src.path, { error("no prompt expected") })
        assertTrue(File(src, "a (2).txt").exists())
    }

    @Test(expected = FileSystemException::class)
    fun refuseCopyIntoItself() = runTest {
        // The engine works on '/'-separated paths, as on Android. Skip on Windows hosts.
        org.junit.Assume.assumeTrue(File.separatorChar == '/')
        val (src, _) = tree()
        ops.copy(listOf(fs to src.path), fs, File(src, "sub").path, { ConflictChoice.SKIP })
    }

    @Test fun deleteAndRename() = runTest {
        val (src, _) = tree()
        val renamed = fs.rename(File(src, "a.txt").path, "c.txt")
        assertEquals("c.txt", renamed.name)
        ops.delete(listOf(fs to File(src, "sub").path))
        assertFalse(File(src, "sub").exists())
    }
}
