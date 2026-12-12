package app.strata.net

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SmbFinderTest {
    @Test
    fun neighboursCoverTheLocalNetworkButNotThePhone() {
        val list = SmbFinder.neighbours(listOf("192.168.1.20", "not an address"))
        assertEquals(253, list.size)
        assertTrue("192.168.1.1" in list && "192.168.1.254" in list)
        assertTrue("192.168.1.20" !in list && "192.168.1.0" !in list && "192.168.1.255" !in list)
    }

    @Test
    fun statusReplyGivesTheUniqueMachineName() {
        val reply = ByteArray(57 + 3 * 18 + 6)
        reply[56] = 3
        fun name(at: Int, text: String, type: Int, group: Boolean) {
            val start = 57 + at * 18
            text.padEnd(15).toByteArray(Charsets.US_ASCII).copyInto(reply, start)
            reply[start + 15] = type.toByte()
            reply[start + 16] = if (group) 0x84.toByte() else 0x04
        }
        name(0, "WORKGROUP", 0x00, group = true)
        name(1, "TESTNAS", 0x20, group = false)
        name(2, "TESTNAS", 0x00, group = false)
        assertEquals("TESTNAS", SmbFinder.parseStatusReply(reply, reply.size))
        assertNull(SmbFinder.parseStatusReply(reply, 40))
    }

    @Test
    fun sweepFindsOnlyWhatAnswers() = runBlocking {
        val server = java.net.ServerSocket(0)
        try {
            val found = mutableListOf<FoundComputer>()
            val all = SmbFinder.sweep(listOf("127.0.0.1"), port = server.localPort, onFound = { found += it })
            assertEquals(listOf("127.0.0.1"), all.map { it.address })
            assertEquals(all, found)
        } finally {
            server.close()
        }
        // Nothing listens there any more.
        assertTrue(SmbFinder.sweep(listOf("127.0.0.1"), port = server.localPort).isEmpty())
    }

    /** Needs a Samba server on this machine with the shares "Public" (guest) and "Private" (user tester, password secret). */
    @Test
    fun listsTheSharesOfALocalSambaServer() = runBlocking {
        assumeTrue(SmbFinder.answers("127.0.0.1", 445, 300) && System.getenv("STRATA_SAMBA_TEST") != null)
        val asGuest = SmbFinder.shares("127.0.0.1")
        assertTrue(asGuest.toString(), asGuest.any { it.name == "Public" })
        assertTrue(asGuest.none { it.name.endsWith("$") })
        val asUser = SmbFinder.shares("127.0.0.1", user = "tester", password = "secret")
        assertTrue(asUser.toString(), asUser.map { it.name }.containsAll(listOf("Public", "Private")))
        println("NetBIOS name: " + SmbFinder.netbiosName("127.0.0.1"))
    }
}
