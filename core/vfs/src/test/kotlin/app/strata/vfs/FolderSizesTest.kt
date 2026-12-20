package app.strata.vfs

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderSizesTest {
    private fun tree(): File {
        val root = Files.createTempDirectory("sizes").toFile()
        File(root, "big").mkdirs()
        File(root, "big/movie.bin").writeBytes(ByteArray(5000))
        File(root, "big/note.txt").writeBytes(ByteArray(10))
        File(root, "big/deep/er").mkdirs()
        File(root, "big/deep/er/a.bin").writeBytes(ByteArray(3000))
        File(root, "small").mkdirs()
        File(root, "small/x").writeBytes(ByteArray(20))
        File(root, "small/y").writeBytes(ByteArray(30))
        File(root, ".hidden").writeBytes(ByteArray(7))
        File(root, "empty").mkdirs()
        return root
    }

    @Test
    fun addsUpAndSortsBiggestFirst() {
        val root = tree()
        val seen = ArrayList<String>()
        val node = FolderSizes.scan(root, ownLine = 1000, onFolder = { seen += it })!!
        assertEquals(8067L, node.bytes)
        assertEquals(6, node.files)
        assertEquals(listOf("big", "small", "1 smaller file", "empty"), node.children.map { it.name })
        val big = node.children[0]
        assertEquals(8010L, big.bytes)
        assertEquals(listOf("movie.bin", "deep", "1 smaller file"), big.children.map { it.name })
        assertTrue(big.children[2].isRest)
        val small = node.children[1]
        assertEquals(listOf("2 smaller files"), small.children.map { it.name })
        assertEquals(50L, small.children[0].bytes)
        assertTrue(root.absolutePath in seen)
    }

    @Test
    fun findsFoldersByPath() {
        // Strata's paths are Android's, which start with "/"; a Windows drive path cannot be one. Runs on Linux and in CI.
        org.junit.Assume.assumeTrue(java.io.File.separatorChar == '/')
        val root = tree()
        val node = FolderSizes.scan(root, ownLine = 1000)!!
        val er = node.find(root.absolutePath + "/big/deep/er")!!
        assertEquals(3000L, er.bytes)
        assertNull(node.find(root.absolutePath + "/nowhere"))
        assertNull(node.find("/elsewhere"))
    }

    @Test
    fun stopsWhenCancelled() {
        assertNull(FolderSizes.scan(tree(), isCancelled = { true }))
    }

    @Test
    fun namePatterns() {
        assertTrue(NamePattern("*.jpg").matches("Photo.JPG"))
        assertFalse(NamePattern("*.jpg").matches("photo.jpeg"))
        assertTrue(NamePattern("*.jpg; *.png").matches("a.png"))
        assertTrue(NamePattern("IMG_????.jpg").matches("img_0001.jpg"))
        assertFalse(NamePattern("IMG_????.jpg").matches("img_00001.jpg"))
        assertTrue(NamePattern("report").matches("Annual Report 2026.txt"))
        assertTrue(NamePattern("a+b(1)*").matches("a+b(1).txt"))
        assertTrue(NamePattern("  ").isEmpty)
    }
}
