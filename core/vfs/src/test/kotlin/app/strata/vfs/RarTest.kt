package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Needs the "rar" program to make the archives; skipped where it isn't installed. */
class RarTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val big = ByteArray(300_000) { ((it * 13) % 251).toByte() }

    private fun make(name: String, vararg options: String): File {
        val src = tmp.newFolder("src-$name")
        File(src, "docs").mkdirs()
        File(src, "docs/notes.txt").writeText("hello rar")
        File(src, "big.bin").writeBytes(big)
        File(src, "empty dir").mkdirs()
        val out = File(tmp.root, name)
        val p = ProcessBuilder(listOf("rar", "a", "-r", "-idq", *options, out.path, ".")).directory(src).redirectErrorStream(true).start()
        p.inputStream.readBytes()
        assertEquals(0, p.waitFor())
        return out
    }

    private fun haveRar() = runCatching { ProcessBuilder("rar").start().apply { inputStream.readBytes(); waitFor() }; true }.getOrDefault(false)

    private fun checkPlain(archive: File, password: String? = null) {
        val listing = Archives.list(archive, password = password)
        assertEquals(setOf("big.bin", "docs", "empty dir"), listing.list("/").map { it.name }.toSet())
        assertEquals(listOf("notes.txt"), listing.list("/docs").map { it.name })
        assertEquals(big.size.toLong(), listing.list("/").first { it.name == "big.bin" }.size)

        val all = tmp.newFolder("all-${archive.name}")
        assertEquals(2, Archives.extract(archive, all, password = password))
        assertEquals("hello rar", File(all, "docs/notes.txt").readText())
        assertArrayEquals(big, File(all, "big.bin").readBytes())

        val some = tmp.newFolder("some-${archive.name}")
        assertEquals(1, Archives.extract(archive, some, only = setOf("/docs"), password = password))
        assertTrue(File(some, "docs/notes.txt").isFile && !File(some, "big.bin").exists())
        assertEquals("hello rar", String(Archives.read(archive, "/docs/notes.txt", 100, password = password)!!))
    }

    @Test
    fun rar5() {
        assumeTrue(haveRar())
        checkPlain(make("five.rar"))
    }

    @Test
    fun withPassword() {
        assumeTrue(haveRar())
        val archive = make("locked.rar", "-psecret")
        assertTrue(Archives.list(archive).locked)
        try {
            Archives.extract(archive, tmp.newFolder("nopw"))
            fail("needs a password")
        } catch (_: PasswordNeededException) {
        }
        try {
            Archives.extract(archive, tmp.newFolder("wrongpw"), password = "wrong")
            fail("wrong password")
        } catch (_: WrongPasswordException) {
        }
        checkPlain(archive, "secret")
    }

    @Test
    fun withLockedNames() {
        assumeTrue(haveRar())
        val archive = make("hidden.rar", "-hpsecret")
        try {
            Archives.list(archive)
            fail("names are locked")
        } catch (_: PasswordNeededException) {
        }
        checkPlain(archive, "secret")
    }
}
