package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Against a real NFS server; skipped unless the STRATA_NFS environment variable names one,
 * e.g. "127.0.0.1:/share". The shared folder must be writable; everything made there is removed.
 */
class NfsLiveTest {
    private val where = System.getenv("STRATA_NFS").orEmpty()

    private fun open(share: String = where.substringAfter(':'), path: String = "") =
        NfsFileSystem(NetConfig(id = "n", name = "Share", kind = NetKind.NFS, host = where.substringBefore(':'), share = share, path = path))

    @Test
    fun everythingAFileManagerDoes() = runBlocking {
        assumeTrue(where.contains(':'))
        val fs = open()
        val dir = "t" + System.nanoTime()
        try {
            assertEquals(dir, fs.createDirectory("/", dir).name)
            assertTrue(fs.list("/").any { it.name == dir && it.isDirectory })
            val data = ByteArray(700_000) { (it * 31 % 251).toByte() }
            fs.openOutput("/$dir/big.bin").use { it.write(data, 0, 300_000); it.write(data, 300_000, 400_000) }
            assertEquals(700_000L, fs.stat("/$dir/big.bin")!!.size)
            val back = fs.openInput("/$dir/big.bin").use { it.readBytes() }
            val wrong = data.indices.firstOrNull { it >= back.size || back[it] != data[it] }
            System.getenv("STRATA_NFS_DISK")?.let { disk ->
                val there = java.io.File(disk, "$dir/big.bin").readBytes()
                println("on disk: ${there.size} bytes, first wrong ${data.indices.firstOrNull { it >= there.size || there[it] != data[it] }}")
            }
            println("read back: ${back.size} bytes, first wrong $wrong")
            assertNull(wrong)
            fs.openInput("/$dir/big.bin").use { s -> s.skip(699_990); assertEquals(10, s.readBytes().size) }
            fs.openOutput("/$dir/big.bin").use { it.write("abc".toByteArray()) }
            fs.openAppend("/$dir/big.bin")!!.use { it.write("def".toByteArray()) }
            assertEquals("abcdef", fs.openInput("/$dir/big.bin").use { it.readBytes().toString(Charsets.UTF_8) })
            repeat(150) { fs.createFile("/$dir", "file number $it.txt") }
            assertEquals(151, fs.list("/$dir").size)
            fs.rename("/$dir/file number 1.txt", "renamed.txt")
            assertNull(fs.stat("/$dir/file number 1.txt"))
            fs.createDirectory("/$dir", "sub")
            assertTrue(fs.moveFast("/$dir/renamed.txt", "/$dir/sub/moved.txt"))
            assertEquals(listOf("moved.txt"), fs.list("/$dir/sub").map { it.name })
            fs.setLastModified("/$dir/sub/moved.txt", 1_700_000_000_000)
            println("time kept: " + fs.stat("/$dir/sub/moved.txt")!!.lastModified)
            println("space: " + fs.space("/"))
            val inside = open(path = "/$dir")
            assertNotNull(inside.stat("/sub/moved.txt"))
            inside.close()
        } finally {
            runCatching { fs.delete("/$dir") }.onFailure { println("cleanup: $it") }
        }
        assertNull(fs.stat("/$dir"))
        fs.close()
        try { open(share = "/nothing-here").list("/"); fail("opened a folder that isn't shared") } catch (e: FileSystemException) { println(e.message) }
    }
}
