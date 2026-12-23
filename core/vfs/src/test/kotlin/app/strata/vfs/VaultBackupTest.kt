package app.strata.vfs

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VaultBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private fun vault(name: String, password: String) = Vault(File(temp.root, name)).apply { create(password) }
    private fun Vault.put(pw: String, name: String, data: ByteArray) = add(pw, name, "/sdcard/x", data.size.toLong(), 5, ByteArrayInputStream(data))
    private fun Vault.get(pw: String, name: String) = ByteArrayOutputStream().also { open(pw, items(pw).first { i -> i.name == name }, it) }.toByteArray()
    private val big = ByteArray(700_001) { (it * 31).toByte() }

    @Test fun backupComesBackUnderAnotherPassword() {
        val a = vault("a", "one").apply { put("one", "photo é.jpg", big); put("one", "note.txt", "hi".toByteArray()) }
        val file = ByteArrayOutputStream().also { assertEquals(2, a.backUp("one", it)) }.toByteArray()
        assertFalse("photo" in String(file, Charsets.ISO_8859_1))
        val b = vault("b", "two").apply { put("two", "note.txt", "hi".toByteArray()) }
        assertEquals(1 to 1, b.bringBack(ByteArrayInputStream(file), "one", "two"))
        assertArrayEquals(big, b.get("two", "photo é.jpg"))
        assertEquals(0 to 2, b.bringBack(ByteArrayInputStream(file), "one", "two"))
        val c = vault("c", "one")
        assertEquals(2 to 0, c.bringBack(ByteArrayInputStream(file), "one", "one"))
        assertArrayEquals(big, c.get("one", "photo é.jpg"))
        assertTrue(temp.root.walk().none { it.name.startsWith("incoming") })
    }

    @Test fun wrongPasswordOtherFilesAndDamageAreRefused() {
        val a = vault("a", "one").apply { put("one", "n", big) }
        val file = ByteArrayOutputStream().also { a.backUp("one", it) }.toByteArray()
        val b = vault("b", "two")
        assertThrows(WrongPasswordException::class.java) { b.bringBack(ByteArrayInputStream(file), "bad", "two") }
        assertThrows(java.io.IOException::class.java) { b.bringBack(ByteArrayInputStream("no zip".toByteArray()), "one", "two") }
        val broken = file.clone().also { it[file.size / 2] = (it[file.size / 2] + 1).toByte() }
        assertThrows(Exception::class.java) { b.bringBack(ByteArrayInputStream(broken), "one", "two") }
        val sly = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("../out.aes")); it.write(1) } }.toByteArray()
        assertThrows(java.io.IOException::class.java) { b.bringBack(ByteArrayInputStream(sly), "one", "two") }
        assertTrue(b.items("two").isEmpty()); assertFalse(File(temp.root, "out.aes").exists())
        assertEquals(setOf("vault.check", "index.aes", ".nomedia"), b.dir.list()!!.toSet())
    }

    @Test fun playlists() {
        val songs = listOf("/sdcard/Music/a b.mp3", "/sdcard/Music/sub/#1.mp3", "/sdcard/Music/#2.mp3", "/storage/1234/c.flac")
        val text = Playlists.write(songs, "/sdcard/Music")
        assertTrue("\na b.mp3\n" in text)
        assertEquals(songs, Playlists.read(text, "/sdcard/Music"))
        assertEquals(listOf("/m/x/y.mp3", "/m/é z.mp3", "/up.mp3"), Playlists.read("\uFEFF#EXTM3U\r\n#EXTINF:3,Y\r\nx\\y.mp3\r\nhttp://radio/x\r\nfile:///m/%C3%A9%20z.mp3\r\n../up.mp3", "/m"))
    }
}
