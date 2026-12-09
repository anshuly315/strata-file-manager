package app.strata.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class FileFactsTest {
    @Test fun checksumsOfKnownText() {
        val sums = FileFacts.checksums(ByteArrayInputStream("abc".toByteArray()))!!
        assertEquals(listOf("MD5", "SHA-1", "SHA-256"), sums.keys.toList())
        assertEquals("900150983cd24fb0d6963f7d28e17f72", sums["MD5"])
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", sums["SHA-1"])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sums["SHA-256"])
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", FileFacts.checksums(ByteArrayInputStream(ByteArray(0)))!!["MD5"])
    }

    @Test fun checksumsReportProgressAndStopWhenCancelled() {
        val data = ByteArray(700_000) { 7 }
        var seen = 0L
        FileFacts.checksums(ByteArrayInputStream(data), onProgress = { seen = it })
        assertEquals(700_000L, seen)
        assertNull(FileFacts.checksums(ByteArrayInputStream(data), isCancelled = { true }))
    }

    @Test fun measureAddsUpFoldersAndFiles() = runBlocking {
        val dir = Files.createTempDirectory("strata-facts").toFile()
        try {
            File(dir, "a").mkdir()
            File(dir, "a/b").mkdir()
            File(dir, "a/one.bin").writeBytes(ByteArray(1000))
            File(dir, "a/b/two.bin").writeBytes(ByteArray(234))
            File(dir, "top.txt").writeText("hello")
            val fs = LocalFileSystem()
            val all = FileFacts.measure(fs, fs.list(dir.path))
            assertEquals(Totals(files = 3, folders = 2, bytes = 1239), all)
            var last = Totals()
            val one = FileFacts.measure(fs, listOf(fs.stat(File(dir, "a").path)!!)) { last = it }
            assertEquals(Totals(files = 2, folders = 2, bytes = 1234), one)
            assertEquals(one, last)
            assertEquals(Totals(files = 1, bytes = 5), FileFacts.measure(fs, listOf(fs.stat(File(dir, "top.txt").path)!!)))
            // A folder that has gone missing counts as an empty folder rather than failing the lot.
            val gone = FileEntry(File(dir, "nope").path, "nope", isDirectory = true, size = 0, lastModified = 0)
            assertEquals(Totals(folders = 1), FileFacts.measure(fs, listOf(gone)))
            assertTrue(FileFacts.measure(fs, emptyList()) == Totals())
        } finally {
            dir.deleteRecursively()
        }
    }
}
