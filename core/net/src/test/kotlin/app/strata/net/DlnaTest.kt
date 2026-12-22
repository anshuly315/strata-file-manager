package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.concurrent.thread

class DlnaTest {
    private val server = MockWebServer()
    private val closers = ArrayList<() -> Unit>()

    @After fun close() { closers.forEach { runCatching(it) }; runCatching { server.shutdown() } }

    private val description = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0"><device>
<deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType><friendlyName>Living room NAS</friendlyName><UDN>uuid:abc-123</UDN>
<serviceList>
<service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType><controlURL>/ctl/Conn</controlURL></service>
<service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType><controlURL>/ctl/ContentDir</controlURL></service>
</serviceList></device></root>"""

    private fun envelope(didl: String, returned: Int, total: Int): String {
        val inner = didl.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>
<u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><Result>$inner</Result>
<NumberReturned>$returned</NumberReturned><TotalMatches>$total</TotalMatches><UpdateID>1</UpdateID></u:BrowseResponse></s:Body></s:Envelope>"""
    }

    private fun didl(body: String) =
        """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">$body</DIDL-Lite>"""

    private fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path == "/desc.xml") return MockResponse().setBody(description)
                if (path == "/media/1.mp3") return MockResponse().setBody("SONG")
                if (path != "/ctl/ContentDir") return MockResponse().setResponseCode(404)
                val body = request.body.readUtf8()
                val id = Regex("<ObjectID>(.*?)</ObjectID>").find(body)!!.groupValues[1]
                val from = Regex("<StartingIndex>(\\d+)</StartingIndex>").find(body)!!.groupValues[1].toInt()
                return when (id) {
                    "0" -> MockResponse().setBody(envelope(didl("""<container id="64" parentID="0"><dc:title>Music</dc:title></container><container id="65" parentID="0"><dc:title>Rock &amp; Roll</dc:title></container>"""), 2, 2))
                    // Two songs with one title, handed over a page at a time.
                    "64" -> if (from == 0) {
                        MockResponse().setBody(envelope(didl("""<item id="64$1" parentID="64"><dc:title>Morning</dc:title><dc:date>2024-03-05T10:00:00</dc:date><res protocolInfo="http-get:*:audio/mpeg:*" size="4">/media/1.mp3</res></item>"""), 1, 2))
                    } else {
                        MockResponse().setBody(envelope(didl("""<item id="64$2" parentID="64"><dc:title>Morning</dc:title><res protocolInfo="http-get:*:audio/mpeg:*" size="9">http://127.0.0.1:${server.port}/media/2.mp3</res></item>"""), 1, 2))
                    }
                    else -> MockResponse().setResponseCode(500).setBody("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>701</errorCode><errorDescription>No such object</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>""")
                }
            }
        }
        server.start()
    }

    private fun config() = NetConfig(id = "d", name = "NAS", kind = NetKind.DLNA, host = "127.0.0.1", port = server.port, share = "/ctl/ContentDir", domain = "uuid:abc-123")

    @Test
    fun readsTheDescription() {
        start()
        val found = Dlna.describe(server.url("/desc.xml").toString())!!
        assertEquals("Living room NAS", found.name)
        assertEquals("uuid:abc-123", found.udn)
        assertEquals(server.url("/ctl/ContentDir").toString(), found.control)
        assertNull(Dlna.parseDescription("http://x/d.xml", "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><device><friendlyName>A lamp</friendlyName></device></root>"))
    }

    @Test
    fun browsesFoldersAndFiles() = runBlocking {
        start()
        val fs = DlnaFileSystem(config())
        assertEquals(listOf("Music", "Rock & Roll"), fs.list("/").map { it.name })
        assertTrue(fs.list("/").all { it.isDirectory })
        val songs = fs.list("/Music")
        // The ending comes from the kind of media; the second "Morning" gets a name of its own.
        assertEquals(listOf("Morning.mp3", "Morning (2).mp3"), songs.map { it.name })
        assertEquals(listOf(4L, 9L), songs.map { it.size })
        assertTrue(songs[0].lastModified > 0)
        assertEquals("SONG", fs.openInput("/Music/Morning.mp3").use { it.readBytes().toString(Charsets.UTF_8) })
        assertNotNull(fs.stat("/Music/Morning (2).mp3"))
        assertNull(fs.stat("/Music/Nothing.mp3"))
    }

    @Test
    fun opensADeepPathNeverListedBefore() = runBlocking {
        start()
        val fs = DlnaFileSystem(config())
        assertEquals(2, fs.list("/Music").size)
        assertEquals(4L, DlnaFileSystem(config()).stat("/Music/Morning.mp3")!!.size)
    }

    @Test
    fun nothingCanBeChangedAndErrorsAreNamed() = runBlocking {
        start()
        val fs = DlnaFileSystem(config())
        try { fs.delete("/Music"); fail("deleted") } catch (e: FileSystemException) { assertTrue(e.message!!.contains("not changed")) }
        try { fs.createDirectory("/", "New"); fail("created") } catch (_: FileSystemException) {}
        try { fs.list("/Rock & Roll"); fail("listed") } catch (e: FileSystemException) { assertTrue(e.message, e.message!!.contains("No such object")) }
    }

    @Test
    fun findsAServerThatAnswersTheSearch() = runBlocking {
        start()
        val responder = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        closers += { responder.close() }
        thread(isDaemon = true) {
            runCatching {
                val buffer = ByteArray(1024)
                while (true) {
                    val ask = DatagramPacket(buffer, buffer.size)
                    responder.receive(ask)
                    assertTrue(String(ask.data, 0, ask.length).contains("MediaServer:1"))
                    val answer = "HTTP/1.1 200 OK\r\nST: urn:schemas-upnp-org:device:MediaServer:1\r\nLocation: ${server.url("/desc.xml")}\r\n\r\n".toByteArray()
                    responder.send(DatagramPacket(answer, answer.size, ask.socketAddress))
                }
            }
        }
        val seen = ArrayList<String>()
        val found = Dlna.find(waitMs = 800, target = InetSocketAddress("127.0.0.1", responder.localPort)) { seen += it.name }
        // Asked three times, answered three times, listed once.
        assertEquals(listOf("Living room NAS"), found.map { it.name })
        assertEquals(listOf("Living room NAS"), seen)
    }

    @Test
    fun namesEndingsAndAddresses() {
        assertEquals("mkv", Dlna.endingFor("video/x-matroska"))
        assertEquals("", Dlna.endingFor("application/x-unknown"))
        assertEquals("http://a/b", Dlna.locationOf("HTTP/1.1 200 OK\r\nLOCATION: http://a/b\r\n"))
        assertNull(Dlna.locationOf("HTTP/1.1 200 OK\r\nST: x\r\n"))
    }
}
