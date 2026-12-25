package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class VaultTest {
    @Test
    fun locksNamesAndContents() {
        val dir = Files.createTempDirectory("vault").toFile()
        try {
            val vault = Vault(dir)
            assertFalse(vault.exists)
            vault.create("pw")
            assertTrue(vault.exists && vault.opens("pw") && !vault.opens("nope"))
            val data = ByteArray(200_000) { (it * 7).toByte() }
            val item = vault.add("pw", "tax\treturn 2025.pdf", "/storage/emulated/0/Docs", data.size.toLong(), 123L, data.inputStream())
            // Nothing in the folder gives the name or the contents away.
            for (f in dir.listFiles()!!) {
                val bytes = f.readBytes()
                assertFalse(String(bytes, Charsets.ISO_8859_1).contains("tax"))
            }
            assertEquals(listOf(item), Vault(dir).items("pw"))
            val out = ByteArrayOutputStream()
            vault.open("pw", item, out)
            assertArrayEquals(data, out.toByteArray())
            try {
                vault.add("wrong", "x", "/", 1, 0, "x".byteInputStream())
                fail("a wrong password must not add")
            } catch (_: WrongPasswordException) {
            }

            vault.changePassword("pw", "new one")
            assertFalse(vault.opens("pw"))
            val again = ByteArrayOutputStream()
            vault.open("new one", vault.items("new one").single(), again)
            assertArrayEquals(data, again.toByteArray())

            vault.remove("new one", listOf(item))
            assertTrue(vault.items("new one").isEmpty())
            assertTrue(dir.listFiles()!!.none { it.name.startsWith(item.id) })
        } finally {
            dir.deleteRecursively()
        }
    }

    /** The vault screen is left and opened again while a password change still works: the second look must wait, not tidy up. */
    @Test
    fun aSecondLookDuringAPasswordChangeSpoilsNothing() {
        val dir = java.nio.file.Files.createTempDirectory("vault").toFile()
        try {
            val first = Vault(dir).apply { create("old") }
            val want = (1..4).associate { n -> "f$n" to ByteArray(1_500_000) { (it * n).toByte() } }
            for ((name, bytes) in want) first.add("old", name, "/x", bytes.size.toLong(), 1, bytes.inputStream())
            var problem: Throwable? = null
            val change = Thread { try { first.changePassword("old", "new") } catch (e: Throwable) { problem = e } }.apply { start() }
            while (change.isAlive && dir.list().orEmpty().none { it.endsWith(".rekey") }) Thread.sleep(1)
            // Another object for the same folder, written another way.
            val second = Vault(java.io.File(dir, "../${dir.name}"))
            org.junit.Assert.assertFalse("the old password still opened it", second.opens("old"))
            change.join()
            org.junit.Assert.assertNull(problem)
            val items = second.items("new")
            org.junit.Assert.assertEquals(4, items.size)
            for (item in items) {
                val out = java.io.ByteArrayOutputStream()
                second.open("new", item, out)
                org.junit.Assert.assertArrayEquals(item.name, want[item.name], out.toByteArray())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** What came short from a server is refused, so the original there is not deleted for it. */
    @Test
    fun aFileThatCameShortIsNotTaken() {
        val dir = java.nio.file.Files.createTempDirectory("vault").toFile()
        try {
            val vault = Vault(dir).apply { create("pw") }
            org.junit.Assert.assertTrue(runCatching { vault.add("pw", "film", "/x", 10, 1, ByteArray(4).inputStream()) }.isFailure)
            org.junit.Assert.assertEquals(0, vault.items("pw").size)
            org.junit.Assert.assertEquals(emptyList<String>(), dir.list()!!.filter { it.matches(Regex("[0-9a-f-]{36}\\.aes")) })
        } finally {
            dir.deleteRecursively()
        }
    }
}
