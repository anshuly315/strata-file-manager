package app.strata.net

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class LocalSendTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var inbox: File
    private lateinit var here: LocalSendDesk
    private lateinit var there: LocalSendDesk
    private var agree: (NearbyArrival) -> Boolean = { true }
    @Volatile private var arrival: NearbyArrival? = null

    @Before fun open() {
        inbox = temp.newFolder("inbox")
        there = LocalSendDesk("Tablet", "Test", ShareKeys.tlsStore(File(temp.root, "a.p12")), inbox, 0, ask = { agree(it) }, onArrival = { arrival = it })
        here = LocalSendDesk("Phone", "Test", ShareKeys.tlsStore(File(temp.root, "b.p12")), temp.newFolder("own"), 0, ask = { false })
        there.start()
        here.start()
    }

    @After fun close() { here.close(); there.close() }

    private fun tablet() = checkNotNull(here.register("127.0.0.1", there.boundPort))
    private fun sending(paths: List<File>, to: NearbyDevice = tablet()) = NearbySending(to, LocalSend.offer(paths), here, "Phone", "Test")

    @Test fun `devices introduce themselves`() {
        val device = tablet()
        assertEquals("Tablet", device.name)
        assertEquals(there.fingerprint, device.fingerprint)
        assertNull("a device never finds itself", there.register("127.0.0.1", there.boundPort))
    }

    @Test fun `files and folders arrive whole, in their places`() {
        val trip = temp.newFolder("Trip")
        val big = Random(1).nextBytes(3_000_000)
        File(trip, "big.bin").writeBytes(big)
        File(trip, "day 1").mkdirs()
        File(trip, "day 1/नोट & more.txt").writeText("hello")
        File(trip, "empty.txt").createNewFile()
        val out = sending(listOf(trip))
        assertEquals(NearbySending.End.SENT, out.send())
        assertArrayEquals(big, File(inbox, "Trip/big.bin").readBytes())
        assertEquals("hello", File(inbox, "Trip/day 1/नोट & more.txt").readText())
        assertEquals(0, File(inbox, "Trip/empty.txt").length())
        assertEquals(3, out.done)
        assertTrue(arrival!!.finished)
        assertNull(arrival!!.problem)
        assertEquals("nothing half done is left", 3, inbox.walk().count { it.isFile })
    }

    @Test fun `a sender gone silent is noticed`() {
        val coming = NearbyArrival("Tablet", "10.0.0.2", listOf(NearbyFile("a", "a.txt", 5)))
        coming.look()
        assertFalse(coming.finished)
        coming.look(quietNs = -1)
        assertEquals("The sender went away", coming.problem)
        assertTrue(coming.finished)
    }

    @Test fun `a no is a no`() {
        agree = { false }
        assertEquals(NearbySending.End.TURNED_DOWN, sending(listOf(temp.newFile("a.txt"))).send())
        assertEquals(0, inbox.list()!!.size)
    }

    @Test fun `a second sender is told to wait while the first is asked about`() {
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        agree = { asked.countDown(); answer.await(20, TimeUnit.SECONDS) }
        val file = temp.newFile("a.txt").apply { writeText("a") }
        var first: NearbySending.End? = null
        val worker = Thread { first = sending(listOf(file)).send() }.apply { start() }
        assertTrue(asked.await(20, TimeUnit.SECONDS))
        assertEquals(NearbySending.End.BUSY, sending(listOf(file)).send())
        answer.countDown()
        worker.join(20_000)
        assertEquals(NearbySending.End.SENT, first)
    }

    @Test fun `another device behind the same address is refused`() {
        val wrong = tablet().copy(fingerprint = here.fingerprint)
        assertTrue(runCatching { sending(listOf(temp.newFile("a.txt")), wrong).send() }.exceptionOrNull() is IOException)
        assertNull(arrival)
    }

    @Test fun `without the session's token nothing is taken`() {
        assertEquals(NearbySending.End.SENT, sending(listOf(temp.newFile("a.txt").apply { writeText("a") })).send())
        val request = okhttp3.Request.Builder()
            .url("https://127.0.0.1:${there.boundPort}${LocalSend.API}/upload?sessionId=${arrival!!.session}&fileId=${arrival!!.files[0].id}&token=guess")
            .post(okhttp3.RequestBody.create(null, "b".toByteArray())).build()
        LocalSend.client(there.fingerprint).newCall(request).execute().use { assertEquals(403, it.code) }
        assertEquals(1, inbox.list()!!.size)
    }

    @Test fun `names from outside stay in the folder and never write over a file`() {
        File(inbox, "a.txt").writeText("mine")
        assertEquals(File(inbox, "a (1).txt"), LocalSend.landing(inbox, "a.txt"))
        for (name in listOf("../../evil.txt", "..\\..\\evil.txt", "/etc/evil.txt", "x/../../evil.txt", "..", "", "a/./b\u0000.txt")) {
            val file = LocalSend.landing(inbox, name).canonicalFile
            assertTrue("$name led to $file", file.path.startsWith(inbox.canonicalPath + File.separator))
        }
        assertEquals(File(inbox, "Trip/b.jpg"), LocalSend.landing(inbox, "Trip/b.jpg"))
        assertFalse(LocalSend.landing(inbox, ".hidden").name.isEmpty())
    }

    @Test fun `an introduction with odd values is read with care`() {
        assertNull(LocalSend.device(LocalSend.parse("""{"alias":"x"}""")!!, "10.0.0.2"))
        val device = LocalSend.device(LocalSend.parse("""{"alias":"PC","fingerprint":"F","port":99999,"protocol":"http","deviceModel":null}""")!!, "10.0.0.2")
        assertNotNull(device)
        assertEquals(LocalSend.PORT, device!!.port)
        assertFalse(device.secure)
    }
}
