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
}
