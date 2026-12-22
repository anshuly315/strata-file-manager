package app.strata.net

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL

/** The phone's own media server, looked through with the app's own media browser. */
class DlnaShareTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var share: DlnaShare
    private var port = 0
    private var find = 0

    @Before
    fun start() {
        fun put(path: String, text: String = "0123456789") = File(temp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
        put("Films & more/Émile #1.mp4"); put("Films & more/notes.txt"); put("song.mp3")
        put(".secret/a.jpg"); put("private/.nomedia", ""); put("private/b.jpg"); put("private/deep/c.jpg")
        for (i in 1..450) put("many/%03d.jpg".format(i), "x")
        port = ServerSocket(0).use { it.localPort }
        find = DatagramSocket(0).use { it.localPort }
        share = DlnaShare(ShareSettings(temp.root, port), "My <phone>", "11111111-2222-3333-4444-555555555555", find).also { it.start() }
    }

    @After fun stop() = share.close()

    private val control get() = "http://127.0.0.1:$port/control/library"

    private fun code(path: String, range: String? = null) = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).let { c ->
        range?.let { c.setRequestProperty("Range", it) }
        c.responseCode to (if (c.responseCode < 400) c.inputStream.use { it.readBytes().decodeToString() } else "")
    }

    @Test
    fun isFoundAndLookedThrough() = runBlocking {
        val found = Dlna.find(1200, InetSocketAddress("127.0.0.1", find)).single()
        assertEquals("My <phone>", found.name)
        assertEquals("uuid:11111111-2222-3333-4444-555555555555", found.udn)
        val top = Dlna.browse(found.control, "0")
        assertEquals(listOf("Films & more", "many", "song"), top.map { it.title })
        val film = Dlna.browse(found.control, top[0].id).single()
        assertEquals("Émile #1", film.title)
        assertEquals("video/mp4", film.mime)
        assertEquals(10L, film.size)
        assertEquals("0123456789", URL(film.url).readText())
        assertEquals(450, Dlna.browse(found.control, top[1].id).size)
    }

    @Test
    fun answersFromThePortThatWasAsked() = DatagramSocket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", find))
        s.soTimeout = 3000
        val ask = "M-SEARCH * HTTP/1.1\r\nMAN: \"ssdp:discover\"\r\nST: ssdp:all\r\n\r\n".toByteArray()
        s.send(java.net.DatagramPacket(ask, ask.size))
        val got = java.net.DatagramPacket(ByteArray(2048), 2048).also(s::receive)
        assertTrue(String(got.data, 0, got.length).contains("LOCATION: http://127.0.0.1:$port/device.xml"))
    }

    @Test
    fun jumpsInsideAFile() = assertEquals(206 to "345", code("/media/song.mp3", "bytes=3-5"))

    @Test
    fun givesNothingElseAway() {
        for (path in listOf("/", "/song.mp3", "/media/.secret/a.jpg", "/media/private/b.jpg", "/media/private/deep/c.jpg", "/media/Films%20%26%20more/notes.txt", "/media/..%2f..%2fetc", "/media/many"))
            assertEquals(path, 404, code(path).first)
        for (id in listOf(".secret", "private", "private/deep", "../"))
            assertTrue(id, runCatching { Dlna.browse(control, id) }.getOrNull().let { it == null || (id == "../" && it.none { i -> i.title == "etc" }) })
    }

    @Test
    fun nothingCanBeChanged() {
        for (method in listOf("PUT", "DELETE")) {
            val c = URL("http://127.0.0.1:$port/media/song.mp3").openConnection() as HttpURLConnection
            c.requestMethod = method
            assertNotEquals(200, c.responseCode)
        }
        assertTrue(File(temp.root, "song.mp3").exists())
    }
}
