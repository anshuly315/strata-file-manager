package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A home server's own certificate is trusted the first time, remembered, and a different one refused. */
class WebDavCertTest {
    private val listing = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:"><d:response><d:href>/</d:href>
        <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response></d:multistatus>"""

    private fun server(cert: HeldCertificate): MockWebServer = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
        repeat(4) { enqueue(MockResponse().setResponseCode(207).setBody(listing)) }
        start()
    }

    private fun config(port: Int, key: String = "") = NetConfig(
        id = "w", name = "Home", kind = NetKind.WEBDAV, host = "127.0.0.1", port = port,
        secure = true, trustAll = true, hostKey = key,
    )

    @Test
    fun remembersTheFirstCertificateAndRefusesAnother() = runBlocking {
        val first = HeldCertificate.Builder().commonName("nas.local").build()
        val one = server(first)
        var seen = ""
        val fs = WebDavFileSystem(config(one.port)) { seen = it }
        fs.list("/")
        assertTrue(seen, seen.startsWith("SHA256:"))
        fs.close()

        // The same certificate, remembered: accepted without asking again.
        var again = ""
        val same = WebDavFileSystem(config(one.port, seen)) { again = it }
        same.list("/")
        assertEquals("", again)
        same.close()
        one.shutdown()

        // A different certificate on the same server: refused, and the message says why.
        val other = server(HeldCertificate.Builder().commonName("nas.local").build())
        val swapped = WebDavFileSystem(config(other.port, seen))
        try {
            swapped.list("/")
            fail("A changed certificate was accepted")
        } catch (e: FileSystemException) {
            assertTrue(e.message, e.message!!.contains("different certificate"))
        }
        swapped.close()
        other.shutdown()
    }
}
