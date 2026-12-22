package app.strata.net

import app.strata.net.ConnectionCheck.State
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ServerSocket
import java.net.UnknownHostException

class ConnectionCheckTest {
    @get:Rule val tmp = TemporaryFolder()
    private val closers = ArrayList<() -> Unit>()

    @After fun close() = closers.forEach { runCatching(it) }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }
    private fun ftp(port: Int, password: String = "secret") =
        NetConfig(id = "t", name = "Test", kind = NetKind.FTP, host = "127.0.0.1", port = port, user = "me", password = password)

    private fun last(config: NetConfig, resolve: ((String) -> List<java.net.InetAddress>)? = null) = runBlocking {
        val all = (if (resolve == null) ConnectionCheck.run(config, { Remotes.open(it) }) else ConnectionCheck.run(config, { Remotes.open(it) }, resolve)).toList()
        // Every step is announced as running before it ends.
        assertTrue(all.first().first().state == State.RUNNING)
        all.last()
    }

    @Test
    fun allStepsPassAgainstARealServer() {
        val port = freePort()
        val server = FtpShare(ShareSettings(tmp.root, port, "me", "secret"))
        server.start(); closers += { server.stop() }
        java.io.File(tmp.root, "a.txt").writeText("a")
        val steps = last(ftp(port))
        assertEquals(listOf(State.OK, State.OK, State.SKIPPED, State.OK), steps.map { it.state })
        assertTrue(steps[3].detail, steps[3].detail.contains("1 item"))
    }

    @Test
    fun aWrongPasswordFailsOnlyTheLastStep() {
        val port = freePort()
        val server = FtpShare(ShareSettings(tmp.root, port, "me", "secret"))
        server.start(); closers += { server.stop() }
        val steps = last(ftp(port, password = "nope"))
        assertEquals(listOf(State.OK, State.OK, State.SKIPPED, State.FAILED), steps.map { it.state })
        assertTrue(steps[3].advice, steps[3].advice.contains("password"))
    }

    @Test
    fun aClosedPortStopsAtTheSecondStep() {
        val steps = last(ftp(freePort()))
        assertEquals(listOf(State.OK, State.FAILED, State.SKIPPED, State.SKIPPED), steps.map { it.state })
        assertTrue(steps[1].detail.contains("port"))
    }

    @Test
    fun anUnknownNameStopsAtTheFirstStep() {
        val steps = last(ftp(21).copy(host = "nas.invalid")) { throw UnknownHostException(it) }
        assertEquals(listOf(State.FAILED, State.SKIPPED, State.SKIPPED, State.SKIPPED), steps.map { it.state })
        assertTrue(steps[0].advice.isNotEmpty())
    }

    @Test
    fun aHomeMadeCertificateIsExplainedOrAccepted() {
        val listing = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:"><d:response><d:href>/</d:href>
            <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response></d:multistatus>"""
        val cert = HeldCertificate.Builder().commonName("nas.local").build()
        val server = MockWebServer().apply {
            useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
            repeat(6) { enqueue(MockResponse().setResponseCode(207).setBody(listing)) }
            start()
        }
        closers += { server.shutdown() }
        val base = NetConfig(id = "w", name = "Home", kind = NetKind.WEBDAV, host = "127.0.0.1", port = server.port, secure = true)
        val refused = last(base)
        assertEquals(listOf(State.OK, State.OK, State.FAILED, State.SKIPPED), refused.map { it.state })
        assertTrue(refused[2].detail, refused[2].detail.contains("nas.local"))
        val accepted = last(base.copy(trustAll = true))
        assertEquals(listOf(State.OK, State.OK, State.OK, State.OK), accepted.map { it.state })
    }

    @Test
    fun hostsWithAPortOrSchemeAreRead() {
        assertEquals("nas", ConnectionCheck.hostOnly("https://nas:9000/files"))
        assertEquals(9000, ConnectionCheck.portOf(NetConfig("i", "n", NetKind.S3, "nas:9000")))
        assertEquals(445, ConnectionCheck.portOf(NetConfig("i", "n", NetKind.SMB, "nas")))
        assertEquals("fe80::1", ConnectionCheck.hostOnly("fe80::1"))
    }
}
