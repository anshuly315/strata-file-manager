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

    /** A source whose files break off after [limit] bytes, like a network share that drops out. */
    private class Flaky(private val inner: FileSystem, var limit: Int) : FileSystem by inner {
        override val id = "flaky"
        override fun openInput(path: String): java.io.InputStream {
            val real = inner.openInput(path)
            var read = 0
            return object : java.io.InputStream() {
                override fun read(): Int {
                    if (read >= limit) throw java.io.IOException("Connection lost")
                    read++
                    return real.read()
                }
                override fun close() = real.close()
            }
        }
    }

    @Test fun brokenCopyLeavesNoFinishedLookingFile() = runTest {
        val src = tmp.newFolder("src")
        File(src, "film.bin").writeText("0123456789abcdefghij")
        val dst = tmp.newFolder("dst")
        val flaky = Flaky(fs, limit = 8)
        val r = ops.copy(listOf(flaky to File(src, "film.bin").path), fs, dst.path, { ConflictChoice.SKIP })
        assertEquals(1, r.failed.size)
        assertFalse("nothing under the real name", File(dst, "film.bin").exists())
        val part = File(dst, ".film.bin$PART_SUFFIX")
        assertEquals("the part holds what arrived", "01234567", part.readText())

        // Trying again goes on from the part instead of starting over.
        flaky.limit = Int.MAX_VALUE
        var last: Progress? = null
        val again = ops.copy(
            listOf(flaky to File(src, "film.bin").path), fs, dst.path, { error("no prompt expected") },
            TransferOptions(resume = true),
        ) { last = it }
        assertEquals(1, again.done)
        assertEquals("0123456789abcdefghij", File(dst, "film.bin").readText())
        assertFalse(part.exists())
        assertEquals(20L, last!!.bytesDone)
    }

    @Test fun resumeSkipsFilesThatAreWhole() = runTest {
        val (src, dst) = tree()
        ops.copy(listOf(fs to src.path), fs, dst.path, { ConflictChoice.SKIP })
        // One file went missing at the target; the other is whole and must not be opened again.
        File(dst, "src/sub/b.txt").delete()
        val opened = ArrayList<String>()
        val watching = object : FileSystem by fs {
            override fun openInput(path: String): java.io.InputStream { opened += File(path).name; return fs.openInput(path) }
        }
        val r = ops.copy(listOf(watching to src.path), fs, dst.path, { error("no prompt expected") }, TransferOptions(resume = true))
        assertEquals(1, r.done)
        assertEquals(listOf("b.txt"), opened)
        assertEquals("world!", File(dst, "src/sub/b.txt").readText())
    }

    @Test fun cancelledCopyRemovesItsPartUnlessPaused() = runTest {
        for (pause in listOf(false, true)) {
            val src = tmp.newFolder("src-$pause")
            File(src, "big.bin").writeText("0123456789abcdefghij")
            val dst = tmp.newFolder("dst-$pause")
            val job = kotlinx.coroutines.Job()
            try {
                kotlinx.coroutines.withContext(job) {
                    ops.copy(
                        listOf(fs to File(src, "big.bin").path), fs, dst.path, { ConflictChoice.SKIP },
                        TransferOptions(keepParts = { pause }),
                    ) { p -> if (p.bytesDone > 0) job.cancel() }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
            }
            assertFalse(File(dst, "big.bin").exists())
            assertEquals("pause=$pause", pause, File(dst, ".big.bin$PART_SUFFIX").exists())
        }
    }
}
