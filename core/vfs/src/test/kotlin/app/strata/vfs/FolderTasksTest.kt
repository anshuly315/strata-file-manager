package app.strata.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class FolderTasksTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = 1_790_000_000_000L
    private val day = 86_400_000L

    /** The temporary folder as "/", so paths look the same on every computer. */
    private inner class Here : FileSystem {
        override val id = "test"
        fun f(path: String) = File(temp.root, path.removePrefix("/"))
        private fun entry(file: File, path: String) = FileEntry(path, file.name, file.isDirectory, file.length(), file.lastModified())
        override suspend fun list(path: String) = f(path).listFiles().orEmpty().map { entry(it, Paths.join(path, it.name)) }
        override suspend fun stat(path: String) = f(path).takeIf { it.exists() }?.let { entry(it, path) }
        override suspend fun createDirectory(parent: String, name: String): FileEntry { f(Paths.join(parent, name)).mkdir(); return stat(Paths.join(parent, name))!! }
        override suspend fun createFile(parent: String, name: String): FileEntry { f(Paths.join(parent, name)).createNewFile(); return stat(Paths.join(parent, name))!! }
        override suspend fun rename(path: String, newName: String): FileEntry {
            val to = Paths.join(Paths.parent(path)!!, newName)
            check(f(path).renameTo(f(to)))
            return stat(to)!!
        }
        override suspend fun moveFast(source: String, targetPath: String) = f(source).renameTo(f(targetPath))
        override suspend fun delete(path: String) { f(path).deleteRecursively() }
        override fun openInput(path: String) = f(path).inputStream()
        override fun openOutput(path: String) = f(path).outputStream()
    }

    private val fs = Here()

    private fun put(path: String, age: Long, text: String = path) = fs.f(path).apply { parentFile!!.mkdirs(); writeText(text); setLastModified(now - age) }

    @Test
    fun clearsOutOnlyOldFiles() = runBlocking {
        put("/in/old.txt", 9 * day, "new words")
        put("/in/young.txt", 2 * day)
        put("/in/.hidden", 9 * day)
        put("/in/folder/deep.txt", 9 * day)
        put("/out/old.txt", 20 * day, "already there")
        assertEquals(1, FolderTasks.clearOut(fs, "/in", "/out", 7, now).done)
        assertEquals(setOf("young.txt", ".hidden", "folder"), fs.f("/in").list()!!.toSet())
        assertEquals("already there", fs.f("/out/old.txt").readText())
        assertEquals(setOf("already there", "new words"), fs.f("/out").listFiles()!!.map { it.readText() }.toSet())
    }

    @Test
    fun leavesFilesStillBeingWritten() = runBlocking {
        put("/in/now.txt", 5_000)
        fs.f("/out").mkdir()
        assertEquals(0, FolderTasks.clearOut(fs, "/in", "/out", 0, now).done)
    }

    @Test
    fun keepsTheNewestArchivesAndNothingElseIsTouched() = runBlocking {
        put("/in/a.txt", day, "hello")
        put("/out/in holiday.zip", 90 * day)
        put("/out/other 2020-01-01 0000.zip", 90 * day)
        val names = (0..3).map { FolderTasks.archive(fs, "/in", "/out", 2, now + it * day) }
        assertEquals((names.takeLast(2) + listOf("in holiday.zip", "other 2020-01-01 0000.zip")).toSet(), fs.f("/out").list()!!.toSet())
        ZipFile(fs.f("/out/${names.last()}")).use { zip -> assertEquals("hello", zip.getInputStream(zip.getEntry("in/a.txt")).reader().readText()) }
    }

    @Test
    fun refusesFoldersInsideEachOther() {
        assertNotNull(FolderTasks.problem("/a", "/a/b"))
        assertNotNull(FolderTasks.problem("/a", "/a/"))
        assertNull(FolderTasks.problem("/a", "/ab"))
        assertTrue(runCatching { runBlocking { FolderTasks.archive(fs, "/a", "/a/b", 0, now) } }.isFailure)
    }
}
