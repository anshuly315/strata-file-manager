package app.strata.vfs

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SearchTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun setup(): File {
        val root = tmp.newFolder("root")
        File(root, "a/b").mkdirs()
        File(root, "report.pdf").writeText("1234567890")
        File(root, "a/Report-final.PDF").writeText("12")
        File(root, "a/b/notes.txt").writeText("abc")
        File(root, ".hidden").mkdirs()
        File(root, ".hidden/report.txt").writeText("x")
        return root
    }

    @Test fun byNameRecursive() = runTest {
        val root = setup()
        val names = LocalFileSystem().search(root.path, SearchQuery("report")).toList().map { it.name }.sorted()
        assertEquals(listOf("Report-final.PDF", "report.pdf"), names)
    }

    @Test fun wildcardAndHidden() = runTest {
        val root = setup()
        val fs = LocalFileSystem()
        assertEquals(listOf("notes.txt"), fs.search(root.path, SearchQuery("*.txt")).toList().map { it.name })
        assertEquals(2, fs.search(root.path, SearchQuery("*.txt", includeHidden = true)).toList().size)
    }

    @Test fun sizeFilterExcludesFolders() = runTest {
        val root = setup()
        val hits = LocalFileSystem().search(root.path, SearchQuery(minSize = 5)).toList()
        assertEquals(listOf("report.pdf"), hits.map { it.name })
    }
}
