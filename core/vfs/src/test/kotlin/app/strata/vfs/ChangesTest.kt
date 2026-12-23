package app.strata.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChangesTest {
    @get:Rule val temp = TemporaryFolder()
    private val fs = LocalFileSystem()
    private val trash by lazy { Trash(File(temp.root, "bin").invariantSeparatorsPath) }
    private val undo by lazy { ChangeUndo(fs, trash) }
    private fun file(path: String, text: String = path) = File(temp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }.invariantSeparatorsPath
    private fun change(kind: ChangeKind, steps: List<ChangeStep>) = Change(1, 0, kind, steps)
    private fun tree() = temp.root.walk().filter { it.isFile && "bin" !in it.path.removePrefix(temp.root.path) }.map { it.relativeTo(temp.root).invariantSeparatorsPath to it.readText() }.toMap()

    @Test fun movesGoBackEvenWhenRenamedOnTheWay() = runBlocking {
        val sources = listOf(file("a/1.txt"), file("a/sub/2.txt").substringBeforeLast("/"), file("a/3.txt"))
        file("b/1.txt", "already here"); file("b/3.txt", "will be replaced")
        val before = tree()
        val r = FileOperations().move(sources.map { fs to it }, fs, File(temp.root, "b").invariantSeparatorsPath, { if (it.name == "1.txt") ConflictChoice.KEEP_BOTH else ConflictChoice.SKIP })
        assertEquals(2, r.placed.size)
        File(temp.root, "a/3.txt").delete(); File(temp.root, "a").deleteRecursively()
        val back = undo.undo(change(ChangeKind.MOVED, r.placed))
        assertEquals(2 to 0, back.done to back.failed.size)
        assertEquals(before - "a/3.txt", tree())
    }

    @Test fun whatReplacedSomethingIsNotOffered() = runBlocking {
        val s = file("a/1.txt"); file("b/1.txt", "old")
        val r = FileOperations().move(listOf(fs to s), fs, File(temp.root, "b").invariantSeparatorsPath, { ConflictChoice.REPLACE })
        assertEquals(1, r.done); assertTrue(r.placed.isEmpty())
    }

    @Test fun nothingInTheWayIsEverOverwritten() = runBlocking {
        file("b/1.txt", "moved"); file("a/1.txt", "new one here")
        val back = undo.undo(change(ChangeKind.MOVED, listOf(ChangeStep(File(temp.root, "a/1.txt").invariantSeparatorsPath, File(temp.root, "b/1.txt").invariantSeparatorsPath))))
        assertEquals(1, back.failed.size)
        assertEquals(mapOf("b/1.txt" to "moved", "a/1.txt" to "new one here"), tree())
    }

    @Test fun copiesGoToTheBinAndDeletesComeBack() = runBlocking {
        val copy = file("b/copy.txt")
        assertEquals(1, undo.undo(change(ChangeKind.COPIED, listOf(ChangeStep("", copy)))).done)
        assertFalse(File(copy).exists())
        val item = trash.list().single()
        assertEquals(1, undo.undo(change(ChangeKind.BINNED, listOf(ChangeStep(copy, item.id)))).done)
        assertTrue(File(copy).exists() && trash.list().isEmpty())
        assertEquals(1, undo.undo(change(ChangeKind.BINNED, listOf(ChangeStep(copy, item.id)))).failed.size)
    }

    @Test fun swappedNamesSwapBack() = runBlocking {
        val a = file("a.txt", "A"); val b = file("b.txt", "B")
        val plan = RenamePlan(listOf(RenameStep(fs.stat(a)!!, "b.txt"), RenameStep(fs.stat(b)!!, "a.txt")), null)
        BatchRename.apply(fs, plan)
        assertEquals("B", File(a).readText())
        undo.undo(change(ChangeKind.RENAMED, listOf(ChangeStep(a, b), ChangeStep(b, a))))
        assertEquals("A" to "B", File(a).readText() to File(b).readText())
        file("c.txt", "C")
        assertThrows(FileSystemException::class.java) { runBlocking { undo.undo(change(ChangeKind.RENAMED, listOf(ChangeStep(File(temp.root, "c.txt").invariantSeparatorsPath, a)))) } }
        assertEquals("A", File(a).readText())
    }
}
