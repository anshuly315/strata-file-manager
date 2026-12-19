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

    @Test fun insideFiles() = runTest {
        val root = setup()
        File(root, "a/todo.md").writeText("Buy milk\nCall the Bank about the loan\n")
        File(root, "a/b/readme").writeText("nothing about banks here? yes: BANK")
        File(root, "a/photo.jpg").writeText("bank")
        File(root, "bank").mkdirs()
        val fs = LocalFileSystem()
        val hits = fs.search(root.path, SearchQuery(contains = "bank")).toList().map { it.name }.sorted()
        assertEquals(listOf("readme", "todo.md"), hits)
        // A name and a content text narrow each other.
        assertEquals(listOf("todo.md"), fs.search(root.path, SearchQuery("*.md", contains = "bank")).toList().map { it.name })
        assertEquals(emptyList<String>(), fs.search(root.path, SearchQuery(contains = "nowhere to be found")).toList())
    }

    @Test fun regexMatchCaseAndNoSearch() = runTest {
        val root = setup()
        val fs = LocalFileSystem()
        assertEquals(listOf("Report-final.PDF"), fs.search(root.path, SearchQuery("^R.*\\.PDF$", regex = true, matchCase = true)).toList().map { it.name })
        assertEquals(listOf("Report-final.PDF", "report.pdf"), fs.search(root.path, SearchQuery("^r.*\\.pdf$", regex = true)).toList().map { it.name }.sorted())
        assertEquals(listOf("report.pdf"), fs.search(root.path, SearchQuery("report", matchCase = true)).toList().map { it.name })
        // A .nosearch file hides folder a (and a/b) from the search, unless switched off.
        File(root, "a/.nosearch").writeText("")
        assertEquals(listOf("report.pdf"), fs.search(root.path, SearchQuery("report")).toList().map { it.name })
        assertEquals(2, fs.search(root.path, SearchQuery("report", respectNoSearch = false)).toList().size)
        // Searching from inside such a folder still looks there.
        assertEquals(listOf("Report-final.PDF"), fs.search(File(root, "a").path, SearchQuery("report")).toList().map { it.name })
    }
}
