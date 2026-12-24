package app.strata.net

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import kotlin.concurrent.thread

/** Casting, to a stand-in television that fetches what it is told to play. */
class TvCastTest {
    @get:Rule val temp = TemporaryFolder()
    private val finder = DatagramSocket(0)
    private val share = CastShare()
    private var state = "NO_MEDIA_PRESENT"
    private var url = ""
    private var title = ""
    private var at = "0:00:00"
    private var loud = "20"
    private var refuse = false

    private val set = object : HttpShare(ShareSettings(File("/"), 0, readOnly = true), "tv") {
        override fun handle(request: Request): Reply {
            fun xml(text: String, code: Int = 200) = Reply(code, bytes = text.toByteArray())
            if (request.path == "/d.xml") return xml(
                "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><device><friendlyName>Living room</friendlyName><UDN>uuid:tv</UDN><serviceList>" +
                    "<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/sound</controlURL></service>" +
                    "<service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>play</controlURL></service></serviceList></device></root>",
            )
            val doc = Dlna.parse(request.body.readBytes().decodeToString())
            fun arg(n: String) = doc.getElementsByTagName(n).item(0).textContent
            val action = request.headers["soapaction"]!!.trim('"').substringAfter('#')
            if (refuse) return xml(DlnaShare.fault(716, "Resource not found"), 500)
            assertEquals("0", arg("InstanceID"))
            val out = when (action) {
                "SetAVTransportURI" -> { url = arg("CurrentURI"); title = Dlna.parse(arg("CurrentURIMetaData")).getElementsByTagNameNS("*", "title").item(0).textContent; state = "STOPPED"; "" }
                "Play" -> { state = "PLAYING"; "" }
                "Pause" -> { state = "PAUSED_PLAYBACK"; "" }
                "Stop" -> { state = "STOPPED"; "" }
                "Seek" -> { assertEquals("REL_TIME", arg("Unit")); at = arg("Target"); "" }
                "GetTransportInfo" -> "<CurrentTransportState>$state</CurrentTransportState>"
                "GetPositionInfo" -> "<TrackDuration>1:30:00.000</TrackDuration><RelTime>$at</RelTime>"
                "GetVolume" -> "<CurrentVolume>$loud</CurrentVolume>"
                "SetVolume" -> { loud = arg("DesiredVolume"); "" }
                else -> error(action)
            }
            return xml("${DlnaShare.ENVELOPE}<u:${action}Response xmlns:u=\"x\">$out</u:${action}Response></s:Body></s:Envelope>")
        }
    }

    @Before
    fun start() {
        set.start()
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val p = DatagramPacket(ByteArray(2048), 2048); finder.receive(p)
                    if ("MediaRenderer" !in String(p.data, 0, p.length)) continue
                    val a = "HTTP/1.1 200 OK\r\nLOCATION: http://127.0.0.1:${set.boundPort}/d.xml\r\n\r\n".toByteArray()
                    finder.send(DatagramPacket(a, a.size, p.socketAddress))
                }
            }
        }
    }

    @After fun stop() { finder.close(); set.close(); share.close() }

    private fun find() = runBlocking { TvCast.find(900, InetSocketAddress("127.0.0.1", finder.localPort)).single() }
    private fun open(address: String, range: String? = null) = (URL(address).openConnection() as HttpURLConnection).apply { range?.let { setRequestProperty("Range", it) } }

    @Test
    fun playsAndIsWorked() {
        val tv = find()
        assertEquals("Living room", tv.name)
        val film = File(temp.root, "Tom & Émile #1.mp4").apply { writeText("0123456789") }
        TvCast.play(tv, share, film)
        assertEquals("Tom & Émile #1", title)
        val got = open(url)
        assertEquals("video/mp4", got.contentType)
        assertEquals("0123456789", got.inputStream.readBytes().decodeToString())
        assertEquals("345", open(url, "bytes=3-5").inputStream.readBytes().decodeToString())
        TvCast.seek(tv, 3_723_000)
        assertEquals(CastStatus(CastStatus.State.PLAYING, 3_723_000, 5_400_000), TvCast.status(tv))
        TvCast.pause(tv)
        assertEquals(CastStatus.State.PAUSED, TvCast.status(tv).state)
        assertEquals(20, TvCast.volume(tv))
        TvCast.setVolume(tv, 35)
        assertEquals(35, TvCast.volume(tv))
        refuse = true
        assertEquals("The television refused: Resource not found", assertThrows(IOException::class.java) { TvCast.pause(tv) }.message)
    }

    @Test
    fun givesOutNothingElse() {
        val tv = find()
        val first = File(temp.root, "a.jpg").apply { writeText("a") }
        TvCast.play(tv, share, first)
        val old = url
        TvCast.play(tv, share, File(temp.root, "b.mp3").apply { writeText("b") })
        assertEquals(200, open(url).responseCode)
        assertEquals(404, open(old).responseCode)
        assertEquals(404, open(url.substringBeforeLast('/') + "/").responseCode)
        assertEquals(404, open(url.replace(Regex("/[0-9a-f]{24}/"), "/${"0".repeat(24)}/")).responseCode)
        val last = url
        share.close()
        assertThrows(IOException::class.java) { open(last).responseCode }
        assertFalse(TvCast.canPlay("notes.txt"))
        assertEquals(0, TvCast.millis("NOT_IMPLEMENTED"))
    }
}
