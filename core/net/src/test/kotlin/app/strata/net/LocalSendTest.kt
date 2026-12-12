package app.strata.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files

class LocalSendTest {
    private lateinit var dir: File
    private val nodes = mutableListOf<LocalSendNode>()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("strata-ls").toFile()
    }

    @After
    fun tearDown() {
        nodes.forEach { it.close() }
        dir.deleteRecursively()
    }

    private fun freePort() = ServerSocket(0).use { it.localPort }

    private class Box : LsInbox {
        var answer: (List<LsFile>) -> Set<String>? = { files -> files.map { it.id }.toSet() }
        val got = mutableListOf<File>()
        var ended: Boolean? = null
        lateinit var into: File
        override fun decide(from: NearbyDevice, files: List<LsFile>) = answer(files)
        override fun folder() = into
        override fun received(file: LsFile, saved: File) { synchronized(got) { got += saved } }
        override fun finished(ok: Boolean) { ended = ok }
    }

    private fun node(name: String, https: Boolean, box: Box): LocalSendNode {
        val identity = if (https) LsIdentity.load(File(dir, "$name.p12")) else null
        return LocalSendNode(name, "Test", identity, box, freePort()).also { it.start(listenMulticast = false); nodes += it }
    }

    @Test
    fun identityIsKeptBetweenRuns() {
        val a = LsIdentity.load(File(dir, "id.p12"))
        val b = LsIdentity.load(File(dir, "id.p12"))
        assertEquals(a.fingerprint, b.fingerprint)
        assertEquals(64, a.fingerprint.length)
    }

    @Test
    fun sendsFilesOverHttpsAndNeverOverwrites() = sendsFiles(https = true)

    @Test
    fun sendsFilesOverPlainHttp() = sendsFiles(https = false)

    private fun sendsFiles(https: Boolean) {
        val inbox = Box().apply { into = File(dir, "in").apply { mkdirs() } }
        File(inbox.into, "hello.txt").writeText("already here")
        val receiver = node("Receiver", https, inbox)
        val sender = node("Sender", https, Box().apply { into = dir })

        val found = LocalSend.register(sender.me, "127.0.0.1", receiver.me.port, https)
        assertNotNull(found)
        assertEquals("Receiver", found!!.name)
        // The receiver learnt about the sender too.
        assertTrue(receiver.devices.any { it.name == "Sender" })

        val big = ByteArray(3_000_000) { (it % 253).toByte() }
        var lastProgress = 0L
        val taken = LocalSend.send(
            sender.me, found,
            listOf(
                Outgoing("hello.txt", 5, "text/plain") { "hello".byteInputStream() },
                Outgoing("Trip/../../escape.bin", big.size.toLong(), "application/octet-stream") { big.inputStream() },
            ),
            progress = { lastProgress = it },
        )
        assertEquals(2, taken)
        assertEquals(5L + big.size, lastProgress)
        assertEquals("already here", File(inbox.into, "hello.txt").readText())
        assertEquals("hello", File(inbox.into, "hello (2).txt").readText())
        assertTrue(File(inbox.into, "Trip/escape.bin").readBytes().contentEquals(big))
        assertFalse(File(dir, "escape.bin").exists())
        assertTrue(inbox.into.walk().none { it.name.endsWith(".part") })
        assertEquals(true, inbox.ended)
    }

    @Test
    fun declinedAndPartlyTaken() {
        val inbox = Box().apply { into = File(dir, "in").apply { mkdirs() } }
        val receiver = node("Receiver", true, inbox)
        val to = LocalSend.register(receiver.me.copy(fingerprint = "someone else"), "127.0.0.1", receiver.me.port, true)!!
        inbox.answer = { null }
        try {
            LocalSend.send(receiver.me.copy(fingerprint = "x"), to, listOf(Outgoing("a.txt", 1, "text/plain") { "a".byteInputStream() }))
            fail("should be declined")
        } catch (e: LsException) {
            assertEquals(403, e.code)
        }
        inbox.answer = { files -> files.filter { it.fileName == "b.txt" }.map { it.id }.toSet() }
        val taken = LocalSend.send(
            receiver.me.copy(fingerprint = "x"), to,
            listOf(Outgoing("a.txt", 1, "text/plain") { "a".byteInputStream() }, Outgoing("b.txt", 1, "text/plain") { "b".byteInputStream() }),
        )
        assertEquals(1, taken)
        assertEquals(listOf("b.txt"), inbox.into.list()!!.toList())
    }

    @Test
    fun namesFromOtherDevicesStayInside() {
        assertEquals("a/b.txt", LocalSend.safeRelative("../a/./b.txt"))
        assertEquals("C_/x.txt", LocalSend.safeRelative("C:\\x.txt"))
        assertEquals("file", LocalSend.safeRelative("../.."))
    }
}
