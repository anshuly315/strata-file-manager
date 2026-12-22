package app.strata.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChecksumFilesTest {
    @get:Rule val temp = TemporaryFolder()
    private val hello = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    private val fs = object : FileSystem {
        override val id = "test"
        fun f(path: String) = File(temp.root, path.removePrefix("/"))
        private fun entry(file: File, path: String) = FileEntry(path, file.name, file.isDirectory, file.length(), file.lastModified())
        override suspend fun list(path: String) = f(path).listFiles().orEmpty().map { entry(it, Paths.join(path, it.name)) }
        override suspend fun stat(path: String) = f(path).takeIf { it.exists() }?.let { entry(it, path) }
        override suspend fun createDirectory(parent: String, name: String) = error("no")
        override suspend fun createFile(parent: String, name: String) = error("no")
        override suspend fun rename(path: String, newName: String) = error("no")
        override suspend fun moveFast(source: String, targetPath: String) = false
        override suspend fun delete(path: String) = error("no")
        override fun openInput(path: String) = f(path).inputStream()
        override fun openOutput(path: String) = f(path).outputStream()
    }

    private fun put(path: String, text: String) = File(temp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test
    fun writesWhatItCanCheck() = runBlocking {
        put("a.txt", "hello"); put("d/b c.txt", "hello")
        val text = ChecksumFiles.make(fs, listOf("/a.txt", "/d"))
        assertEquals("$hello  a.txt\n$hello  d/b c.txt\n", text)
        put("x.sha256", text)
        assertTrue(ChecksumFiles.check(fs, "/x.sha256").let { it.allGood && it.good == 2 })
        put("a.txt", "hellO"); File(temp.root, "d/b c.txt").delete()
        ChecksumFiles.check(fs, "/x.sha256").let { assertFalse(it.allGood); assertEquals(listOf("a.txt"), it.wrong); assertEquals(listOf("d/b c.txt"), it.missing) }
    }

    @Test
    fun readsTheUsualKinds() = runBlocking {
        put("a.txt", "hello")
        val kinds = mapOf(
            "a.txt.sha256" to hello.uppercase(), "one.md5" to "5d41402abc4b2a76b9719d911017c592 *a.txt", "two.sfv" to "; note\na.txt 3610a686",
            "SHA1SUMS" to "SHA1 (a.txt) = aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d", "win.sha256" to "\uFEFF$hello *.\\a.txt\r\n",
        )
        for ((name, text) in kinds) { put(name, text); assertEquals(name, 1, ChecksumFiles.check(fs, "/$name").good) }
    }

    @Test
    fun staysInItsOwnFolder() = runBlocking {
        put("secret.txt", "hello"); put("in/x.sha256", "$hello  ../secret.txt\n$hello  /secret.txt\n")
        assertEquals(2, ChecksumFiles.check(fs, "/in/x.sha256").missing.size)
    }
}
