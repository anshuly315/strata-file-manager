package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageScanTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun file(path: String, bytes: ByteArray, modified: Long? = null): File {
        val f = File(temp.root, path)
        f.parentFile.mkdirs()
        f.writeBytes(bytes)
        if (modified != null) f.setLastModified(modified)
        return f
    }

    private fun bytes(size: Int, seed: Int) = ByteArray(size) { ((it * 31 + seed) % 251).toByte() }

    @Test
    fun sortsFilesIntoCategories() {
        file("DCIM/a.jpg", bytes(10, 1))
        file("DCIM/b.PNG", bytes(20, 2))
        file("Music/song.mp3", bytes(30, 3))
        file("Download/app.apk", bytes(40, 4))
        file("notes.xyz", bytes(5, 5))
        val scan = StorageScanner.scan(listOf(temp.root))
        assertEquals(5, scan.fileCount)
        assertEquals(105L, scan.totalBytes)
        assertEquals(CategoryTotal(2, 30), scan.total(Category.IMAGES))
        assertEquals(CategoryTotal(1, 30), scan.total(Category.AUDIO))
        assertEquals(CategoryTotal(1, 40), scan.total(Category.APPS))
        assertEquals(CategoryTotal(), scan.total(Category.VIDEOS))
        assertEquals(listOf("app.apk"), scan.byCategory.getValue(Category.APPS).map { it.name })
    }

    @Test
    fun leavesOutHiddenAndSkippedFolders() {
        file("Pictures/keep.jpg", bytes(10, 1))
        file(".recycle/gone.jpg", bytes(10, 2))
        file("Pictures/.thumb.jpg", bytes(10, 3))
        val skipped = file("Android/data/pkg/x.jpg", bytes(10, 4)).parentFile.parentFile
        val scan = StorageScanner.scan(listOf(temp.root), skip = setOf(skipped.absolutePath))
        assertEquals(listOf("keep.jpg"), scan.byCategory.getValue(Category.IMAGES).map { it.name })
    }

    @Test
    fun listsRecentLargestAndOldDownloads() {
        // Strata's paths are Android's, which start with "/"; a Windows drive path cannot be one. Runs on Linux and in CI.
        org.junit.Assume.assumeTrue(java.io.File.separatorChar == '/')
        val now = 1_000L * 24 * 60 * 60 * 1000
        val day = 24L * 60 * 60 * 1000
        file("Download/old.zip", bytes(50, 1), now - 200 * day)
        file("Download/new.zip", bytes(60, 2), now - 2 * day)
        file("Other/old.zip", bytes(900, 3), now - 300 * day)
        val downloads = File(temp.root, "Download")
        val scan = StorageScanner.scan(listOf(temp.root), downloads = listOf(downloads), now = now)
        assertEquals(listOf("old.zip"), scan.oldDownloads.map { it.name })
        assertEquals(downloads.absolutePath + "/old.zip", scan.oldDownloads.first().path)
        assertEquals("new.zip", scan.recent.first().name)
        assertEquals(900L, scan.largest.first().size)
    }

    @Test
    fun findsOnlyTrueCopies() {
        val size = StorageScanner.MIN_DUPLICATE_BYTES.toInt() + 10
        file("a/one.bin", bytes(size, 1), 1000)
        file("b/one-copy.bin", bytes(size, 1), 2000)
        // Same size, same start and end, different middle part away from the sampled centre.
        val tricky = bytes(size, 1).also { it[size / 4] = (it[size / 4] + 1).toByte() }
        file("c/almost.bin", tricky, 3000)
        file("d/other.bin", bytes(size, 2), 4000)
        file("e/small.bin", bytes(10, 1))
        file("e/small-copy.bin", bytes(10, 1))
        val scan = StorageScanner.scan(listOf(temp.root))
        assertEquals(1, scan.sameSize.size)
        assertEquals(4, scan.sameSize.first().size)
        var progress = 0f
        val copies = StorageScanner.duplicates(scan.sameSize) { progress = it }
        assertEquals(1, copies.size)
        assertEquals(listOf("one.bin", "one-copy.bin"), copies.first().map { it.name })
        assertTrue(progress == 1f)
    }

    @Test
    fun findsEmptyFoldersAndLeftovers() {
        val root = temp.root
        File(root, "Download").mkdirs()
        File(root, "Old trip/day 1").mkdirs()
        File(root, "Kept").mkdirs()
        file("Kept/a.txt", bytes(10, 1))
        file("Kept/empty.txt", ByteArray(0))
        file("Download/film.mp4.crdownload", bytes(500, 2))
        file("Download/song.mp3", bytes(500, 3))
        val scan = StorageScanner.scan(listOf(root))
        // "Download" is Android's own and stays; "Old trip" isn't empty, only "day 1" inside it is.
        assertEquals(listOf("day 1"), scan.emptyFolders.map { it.name })
        assertEquals(setOf("empty.txt", "film.mp4.crdownload"), scan.leftovers.map { it.name }.toSet())
    }
}
