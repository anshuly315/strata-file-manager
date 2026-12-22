package app.strata.vfs

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileIndexTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A storage kept in memory, with '/' paths as on the phone, whatever computer the tests run on. */
    private class Memory(files: Map<String, Int>) : FileSystem by LocalFileSystem() {
        private val all = LinkedHashMap<String, FileEntry>()
        init {
            for ((path, size) in files) {
                var parent = Paths.parent(path)
                while (parent != null && parent != "/" && parent !in all) {
                    all[parent] = FileEntry(parent, Paths.name(parent), true, 0, 5)
                    parent = Paths.parent(parent)
                }
                if (size < 0) all[path] = FileEntry(path, Paths.name(path), true, 0, 5) else all[path] = FileEntry(path, Paths.name(path), false, size.toLong(), 7)
            }
        }
        override suspend fun list(path: String): List<FileEntry> = all.values.filter { Paths.parent(it.path) == Paths.normalize(path) }
    }

    private val rootPath = "/store/root"
    private fun setup(): FileSystem = Memory(
        mapOf(
            "$rootPath/report.pdf" to 10, "$rootPath/a/Report-final.PDF" to 2, "$rootPath/a/b/notes.txt" to 3,
            "$rootPath/a/b/report draft.txt" to 4, "$rootPath/.hidden/report.txt" to 1, "$rootPath/quiet/.nosearch" to 0,
            "$rootPath/quiet/deep/report secret.txt" to 1, "$rootPath/bin/report old.txt" to 1, "$rootPath/empty" to -1,
        ),
    )

    @Test fun answersLikeTheWalk() = runTest {
        val fs = setup()
        val index = FileIndex.build(fs, rootPath)
        val queries = listOf(
            SearchQuery("report"),
            SearchQuery("report", includeHidden = true),
            SearchQuery("report", respectNoSearch = false),
            SearchQuery("*.txt"),
            SearchQuery("", extensions = setOf("pdf")),
            SearchQuery("", minSize = 3),
            SearchQuery("b", foldersOnly = true),
            SearchQuery("", words = listOf("report", "draft")),
        )
        for (q in queries) {
            for (from in listOf(rootPath, "$rootPath/a", "$rootPath/quiet")) {
                val walked = fs.search(from, q).toList().map { it.path }.sorted()
                val indexed = index.search(from, q).map { it.path }.sorted().toList()
                assertEquals("$q from $from", walked, indexed)
            }
        }
        val skipBin: (String) -> Boolean = { it.contains("/bin") }
        assertEquals(
            fs.search(rootPath, SearchQuery("report"), skip = skipBin).toList().map { it.path }.sorted(),
            index.search(rootPath, SearchQuery("report"), skip = skipBin).map { it.path }.sorted().toList(),
        )
        assertTrue(index.entries.size >= 12)
        assertTrue(index.covers("$rootPath/a/b"))
        assertFalse(index.covers(rootPath + "2"))
    }

    @Test fun savesAndLoads() = runTest {
        val index = FileIndex.build(setup(), rootPath, now = 1234L, skip = { it.endsWith("bin") })
        assertTrue(index.entries.none { it.path.contains("report old") })
        val file = File(tmp.root, "idx/main.idx")
        index.save(file)
        val back = FileIndex.load(file)
        assertNotNull(back)
        assertEquals(1234L, back!!.builtAt)
        assertEquals(index.root, back.root)
        assertEquals(index.entries.map { listOf(it.path, it.name, it.isDirectory, it.size, it.lastModified) }, back.entries.map { listOf(it.path, it.name, it.isDirectory, it.size, it.lastModified) })
        file.writeText("not an index")
        assertNull(FileIndex.load(file))
        assertNull(FileIndex.load(File(tmp.root, "nope")))
    }
}
