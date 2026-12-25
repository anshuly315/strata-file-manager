package app.strata.vfs

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Stop, a broken line and a refused rename at the worst moments: the old file or the new one is always there, whole. */
class InterruptedTest {
    @get:Rule val temp = TemporaryFolder()
    private fun File.p() = path.replace('\\', '/')
    private fun File.tree() = walk().filter { it.isFile }.map { it.name + "=" + it.readText().take(20) }.sorted().toList()

    private class Hook(val real: LocalFileSystem = LocalFileSystem()) : FileSystem by real {
        var afterFast: (() -> Unit)? = null; var beforeRename: (() -> Unit)? = null; var fast = true
        override suspend fun moveFast(source: String, targetPath: String): Boolean = if (!fast) false else real.moveFast(source, targetPath).also { afterFast?.invoke(); afterFast = null }
        override suspend fun rename(path: String, newName: String): FileEntry { beforeRename?.invoke(); return real.rename(path, newName) }
    }

    /** Stop is pressed in the middle of a move that replaces a file. */
    @Test fun stopDuringMoveReplace() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); File(a, "x.txt").writeText("NEW"); File(b, "x.txt").writeText("OLD")
        val fs = Hook(); lateinit var job: Job
        fs.afterFast = { job.cancel() }
        job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { FileOperations().move(listOf(fs to File(a, "x.txt").p()), fs, b.p(), { ConflictChoice.REPLACE }) }
        job.start(); job.join()
        assertTrue("the moved file is visible somewhere", (a.tree() + b.tree()).any { it == "x.txt=NEW" })
    }

    /** Stop between removing the old file and naming the new one, in a plain copy. */
    @Test fun stopDuringCopySwap() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); File(a, "x.txt").writeText("NEW"); File(b, "x.txt").writeText("OLD")
        val fs = object : FileSystem by LocalFileSystem() {
            val real = LocalFileSystem(); lateinit var job: Job
            override suspend fun delete(path: String) { real.delete(path); if (path.endsWith("/b/x.txt")) job.cancel() }
        }
        fs.job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { FileOperations().copy(listOf(fs to File(a, "x.txt").p()), fs, b.p(), { ConflictChoice.REPLACE }) }
        fs.job.start(); fs.job.join()
        assertTrue("the target still has x.txt", File(b, "x.txt").exists())
    }

    /** the save could not take its name after the old file went. */
    @Test fun writeWholeKeepsSomething() = runBlocking {
        val f = File(temp.newFolder("w"), "notes.txt").apply { writeText("OLD") }
        val fs = Hook().apply { fast = false; beforeRename = { throw FileSystemException("connection lost") } }
        runCatching { fs.writeWhole(f.p(), "NEW".toByteArray()) }
        assertTrue("old or new text is still there", f.parentFile.tree().isNotEmpty())
    }

    /** a source that ends early without an error, and the move that then deletes the original. */
    @Test fun shortReadIsNotAWholeFile() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); File(a, "film.mkv").writeText("0123456789")
        val far = object : FileSystem by LocalFileSystem() {
            override val id = "far"
            override fun openInput(path: String): InputStream = ByteArrayInputStream(File(path).readBytes().copyOf(4))
        }
        val r = FileOperations().move(listOf(far to File(a, "film.mkv").p()), LocalFileSystem(), b.p(), { ConflictChoice.REPLACE })
        assertTrue("the whole file is still somewhere", (a.tree() + b.tree()).any { it == "film.mkv=0123456789" })
    }

    /** a cloud without part files, whose upload is finished when the stream is closed; the source breaks off, or Stop is pressed. */
    private class Cloud(val real: LocalFileSystem = LocalFileSystem()) : FileSystem by real {
        override val id = "cloud"
        override fun keepsPartFiles(path: String) = false
        override suspend fun moveFast(source: String, targetPath: String) = false
        override fun openOutput(path: String): java.io.OutputStream = object : ByteArrayOutputStream() { override fun close() { File(path).writeBytes(toByteArray()) } }
    }
    @Test fun replaceOnACloudBreaksOff() = runBlocking {
        val a = temp.newFolder("a"); val b = temp.newFolder("b"); File(a, "x.txt").writeText("NEW CONTENTS"); File(b, "x.txt").writeText("GOOD OLD")
        val src = object : FileSystem by LocalFileSystem() { override fun openInput(path: String): InputStream = object : java.io.FilterInputStream(File(path).inputStream()) {
            var n = 0; override fun read(b: ByteArray, off: Int, len: Int): Int { if (n++ > 0) throw java.io.IOException("card pulled out"); return super.read(b, off, 4) } } }
        val r = FileOperations().copy(listOf(src to File(a, "x.txt").p()), Cloud(), b.p(), { ConflictChoice.REPLACE })
        assertEquals(listOf("x.txt=GOOD OLD"), b.tree())
    }

    /** An upload sent in one go: given up, nothing may reach the cloud. */
    private class OneGo(val real: LocalFileSystem = LocalFileSystem()) : FileSystem by real {
        override val id = "onego"
        override fun keepsPartFiles(path: String) = false
        override fun keepsOldUntilClosed(path: String) = true
        override fun openOutput(path: String): OutputStream = object : ByteArrayOutputStream(), Abandonable {
            private var given = false
            override fun close() { if (!given) File(path).writeBytes(toByteArray()) }
            override fun abandon() { given = true }
        }
    }

    @Test fun anUploadThatIsGivenUpIsNeverSent() = runBlocking {
        val d = temp.newFolder("cloud"); File(d, "x.txt").writeText("GOOD OLD"); val fs = OneGo()
        for (name in listOf("x.txt", "new.txt")) runCatching { fs.putFile(File(d, name).p()) { out, _ -> out.write(1); throw java.io.IOException("line lost") } }
        assertEquals(listOf("x.txt=GOOD OLD"), d.tree())
        fs.putFile(File(d, "x.txt").p()) { out, _ -> out.write("NEW".toByteArray()) }
        assertEquals(listOf("x.txt=NEW"), d.tree())
    }

    /** A place without hidden parts, where the whole file is swapped in: nothing but the new one is left. */
    /** Zip and PDF writers close their stream on the way out of a failure, which tells a cloud drive the file is done. */
    @Test fun aWriterThatClosesAsItGivesUpSendsNothing() = runBlocking {
        val root = temp.newFolder()
        val fs = OneGo()
        val to = File(root, "pack.zip")
        val stop = runCatching {
            fs.putFile(to.p()) { out, _ ->
                java.util.zip.ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(java.util.zip.ZipEntry("a.txt"))
                    zip.write(1)
                    throw java.io.IOException("card pulled out")
                }
            }
        }
        assertTrue(stop.isFailure)
        assertFalse("half an archive was sent", to.exists())
        // And one that is finished arrives whole, closed by the writer or not.
        fs.putFile(to.p()) { out, _ -> java.util.zip.ZipOutputStream(out).use { zip -> zip.putNextEntry(java.util.zip.ZipEntry("a.txt")); zip.write(1) } }
        assertEquals("a.txt", java.util.zip.ZipFile(to).use { it.entries().nextElement().name })
    }

    /** A hidden old copy left by a crash can be the only good one, so nothing may be written over it. */
    @Test fun putInPlaceLeavesAnEarlierOldCopyAlone() {
        val root = temp.newFolder()
        val target = File(root, "a.txt").apply { writeText("old") }
        val left = File(root, ".a.txt.strata-old").apply { writeText("from a crash") }
        // A folder can't be renamed over a file, so this takes the way round that some storage needs.
        val made = File(root, "made").apply { mkdir() }
        putInPlace(made, target)
        assertTrue(target.isDirectory)
        assertEquals("from a crash", left.readText())
        assertEquals(setOf("a.txt", ".a.txt.strata-old"), root.list()!!.toSet())
    }

    @Test fun aFinishedReplaceLeavesNoOldCopyBehind() = runBlocking {
        val d = temp.newFolder("c"); File(d, "x.txt").writeText("OLD"); val fs = Cloud()
        fs.putFile(File(d, "x.txt").p()) { out, _ -> out.write("NEW".toByteArray()) }
        assertEquals(listOf("x.txt=NEW"), d.tree())
    }

    @Test fun aStoppedJobStillTidiesUp() = runBlocking {
        val d = temp.newFolder("t"); val fs = LocalFileSystem(); val half = File(d, "film.zip")
        lateinit var job: Job
        job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
            try { half.writeText("half"); job.cancel(); fs.stat(d.p()) } catch (e: Exception) { tidy { fs.delete(half.p()) }; throw e }
        }
        job.start(); job.join()
        assertTrue("half a file stayed", !half.exists())
    }

    /** The hidden name is longer than the real one, which must not make a long name impossible to copy. */
    @Test fun aLongNameStillFitsWhileItIsWritten() = runBlocking {
        for (name in listOf("a".repeat(251) + ".txt", "\u0905".repeat(83) + ".txt", "\uD83D\uDCC1".repeat(62) + ".txt")) {
            val hidden = Paths.name(partPath("/x/$name"))
            assertTrue(hidden.toByteArray().size.toString(), hidden.toByteArray().size <= 255)
            assertTrue(hidden.startsWith(".") && hidden.endsWith(PART_SUFFIX) && '?' !in hidden)
        }
        assertEquals("/x/.film.mkv$PART_SUFFIX", partPath("/x/film.mkv"))
    }

    /** A sync takes the same care: a file that came short is a failure, and the good one stays. */
    @Test fun aSyncNeverTakesHalfAFileForAWholeOne() = runBlocking {
        val a = temp.newFolder("sa"); val b = temp.newFolder("sb")
        File(a, "x.txt").writeText("0123456789"); File(b, "x.txt").apply { writeText("OLD"); setLastModified(1_000_000_000_000) }
        val far = object : FileSystem by LocalFileSystem() {
            override val id = "far"
            override fun openInput(path: String): InputStream = ByteArrayInputStream(File(path).readBytes().copyOf(4))
        }
        val sync = FolderSync(); val r = sync.run(sync.plan(far, a.p(), LocalFileSystem(), b.p(), SyncMode.MIRROR))
        assertEquals(1, r.failed.size)
        assertEquals(listOf("x.txt=OLD"), b.tree())
    }
}
