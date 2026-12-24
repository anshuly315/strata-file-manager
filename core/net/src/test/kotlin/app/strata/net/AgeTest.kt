package app.strata.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class AgeTest {
    private val me = Age.newSecret()
    private val you = Age.newSecret()
    private fun lock(data: ByteArray, vararg people: String) = ByteArrayOutputStream().also { Age.encrypt(ByteArrayInputStream(data), it, people.toList()) }.toByteArray()
    private fun open(data: ByteArray, secret: String) = ByteArrayOutputStream().also { Age.decrypt(ByteArrayInputStream(data), it, secret) }.toByteArray()

    @Test fun `each person it was locked for can open it, others can't`() {
        for (size in listOf(0, 1, 65535, 65536, 65537, 131072, 200_000)) {
            val data = ByteArray(size).also { java.util.Random(size.toLong()).nextBytes(it) }
            val locked = lock(data, Age.publicOf(me)!!, Age.publicOf(you)!!)
            assertArrayEquals(data, open(locked, me))
            assertArrayEquals(data, open(locked, you))
            assertThrows(NotForThisKey::class.java) { open(locked, Age.newSecret()) }
        }
    }

    @Test fun `changed or shortened files are refused`() {
        val locked = lock(ByteArray(140_000) { 7 }, Age.publicOf(me)!!)
        for (at in listOf(5, 60, 120, 200, 300, 70_000, locked.size - 1)) assertThrows(IOException::class.java) { open(locked.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }, me) }
        for (size in listOf(0, 50, 250, locked.size - 1, locked.size - (140_000 - 131_072) - 16)) assertThrows(IOException::class.java) { open(locked.copyOf(size), me) }
        assertThrows(IOException::class.java) { open(locked + 1, me) }
    }

    @Test fun `keys are checked for typing mistakes`() {
        val key = Age.publicOf(me)!!
        assertTrue(Age.isPublic(" $key\n"))
        assertFalse(Age.isPublic(key.dropLast(1) + if (key.last() == 'q') 'p' else 'q'))
        assertFalse(Age.isPublic(me))
        assertNull(Age.publicOf(key))
        assertEquals("a.pdf", Age.openedName("a.pdf.age"))
    }

    /** Swaps files with another age program, only when asked to by STRATA_AGE_DIR. */
    @Test fun `another program understands these files and the other way round`() {
        val dir = System.getenv("STRATA_AGE_DIR")
        assumeTrue(dir != null)
        val secret = File(dir!!, "their.key").readText().trim()
        assertEquals(File(dir, "their.pub").readText().trim(), Age.publicOf(secret))
        assertArrayEquals(File(dir, "plain").readBytes(), open(File(dir, "theirs.age").readBytes(), secret))
        File(dir, "ours.age").writeBytes(lock(File(dir, "plain").readBytes(), Age.publicOf(me)!!, Age.publicOf(secret)!!))
    }
}
