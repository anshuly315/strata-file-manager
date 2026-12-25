package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

class AesCryptTest {
    private fun lock(plain: ByteArray, password: String): ByteArray =
        ByteArrayOutputStream().also { AesCrypt.encrypt(ByteArrayInputStream(plain), it, password) }.toByteArray()

    private fun open(locked: ByteArray, password: String): ByteArray =
        ByteArrayOutputStream().also { AesCrypt.decrypt(ByteArrayInputStream(locked), it, password) }.toByteArray()

    @Test fun roundTripsAtEverySizeAroundBlocksAndBuffers() {
        for (size in listOf(0, 1, 15, 16, 17, 31, 32, 33, 48, 49, 1000, 65535, 65536, 65537, 65536 + 49, 200_003)) {
            val plain = Random(size).nextBytes(size)
            val locked = lock(plain, "pässword ✓")
            assertArrayEquals("size $size", plain, open(locked, "pässword ✓"))
            assertEquals("size $size", size.toLong(), AesCrypt.lengthInside(ByteArrayInputStream(locked), "pässword ✓"))
            assertFalse(size > 32 && String(locked, Charsets.ISO_8859_1).contains(String(plain.copyOf(16), Charsets.ISO_8859_1)))
        }
    }

    @Test fun wrongPasswordIsToldApartFromDamage() {
        val locked = lock("hello world, this is a secret".toByteArray(), "right")
        try {
            open(locked, "wrong"); fail()
        } catch (_: WrongPasswordException) {
        }
        val changed = locked.copyOf().also { it[it.size - 40] = (it[it.size - 40] + 1).toByte() }
        try {
            open(changed, "right"); fail()
        } catch (_: DamagedFileException) {
        }
        try {
            open(locked.copyOf(locked.size - 5), "right"); fail()
        } catch (_: DamagedFileException) {
        }
        try {
            open("not a locked file at all".toByteArray(), "right"); fail()
        } catch (_: DamagedFileException) {
        }
    }

    @Test fun names() {
        assertTrue(AesCrypt.isLocked("photo.jpg.aes"))
        assertFalse(AesCrypt.isLocked(".aes"))
        assertEquals("photo.jpg", AesCrypt.openedName("photo.jpg.AES"))
    }

    /** Writes and reads files for a check against another program that knows the format, when asked to. */
    @Test fun interop() {
        val dir = System.getenv("AESCRYPT_INTEROP") ?: return
        File(dir, "from-strata.aes").outputStream().use { AesCrypt.encrypt(File(dir, "plain.bin").inputStream(), it, "interop pw") }
        val other = File(dir, "from-other.aes")
        if (other.exists()) {
            val out = ByteArrayOutputStream()
            other.inputStream().use { AesCrypt.decrypt(it, out, "interop pw") }
            assertArrayEquals(File(dir, "plain.bin").readBytes(), out.toByteArray())
        }
    }

    @Test fun splitsAndJoins() {
        for ((size, part) in listOf(0 to 10L, 1 to 10L, 10 to 10L, 11 to 10L, 95 to 10L, 300_000 to 100_000L, 300_001 to 100_000L)) {
            val data = Random(size).nextBytes(size)
            val parts = HashMap<Int, ByteArrayOutputStream>()
            val count = FileParts.split(ByteArrayInputStream(data), part) { n -> ByteArrayOutputStream().also { parts[n] = it } }
            assertEquals("size $size", FileParts.partCount(size.toLong(), part), count)
            assertEquals(count, parts.size)
            assertTrue(parts.values.all { it.size() <= part })
            val whole = ByteArrayOutputStream()
            val joined = FileParts.join(whole) { n -> parts[n]?.let { ByteArrayInputStream(it.toByteArray()) } }
            assertEquals(count, joined)
            assertArrayEquals(data, whole.toByteArray())
        }
        assertEquals("movie.mkv", FileParts.joinedName("movie.mkv.001"))
        assertEquals("movie.mkv.012", FileParts.partName("movie.mkv", 12))
        assertTrue(FileParts.isFirstPart("a.zip.001"))
    }
}
