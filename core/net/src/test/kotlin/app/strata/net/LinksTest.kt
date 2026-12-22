package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.Paths
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

class LinksTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun namesAreTakenFromTheSiteAndStayInTheFolder() {
        val url = "https://example.com/files/My%20song.mp3?x=1".toHttpUrl()
        assertEquals("My song.mp3", LinkDownload.nameFor(null, url, "audio/mpeg"))
        assertEquals("é.pdf", LinkDownload.nameFor("attachment; filename=\"e.pdf\"; filename*=UTF-8''%C3%A9.pdf", url, null))
        assertEquals("passwd", LinkDownload.nameFor("attachment; filename=\"../../etc/passwd\"", url, null))
        assertEquals("hidden", LinkDownload.nameFor("attachment; filename=\"..hidden\"", url, null))
        assertEquals("example.com.html", LinkDownload.nameFor(null, "https://example.com/".toHttpUrl(), "text/html; charset=x"))
        assertNull(LinkDownload.address("hello there"))
        assertNull(LinkDownload.address("file:///etc/passwd"))
        assertNotNull(LinkDownload.address("example.com/a.zip"))
    }

    /** The temporary folder as "/", so paths look the same on every computer. */
    private inner class Here : FileSystem {
        override val id = "test"
        fun f(path: String) = File(temp.root, path.removePrefix("/"))
        private fun entry(path: String) = f(path).let { FileEntry(path, it.name, it.isDirectory, it.length(), it.lastModified()) }
        override suspend fun list(path: String) = f(path).list().orEmpty().map { entry(Paths.join(path, it)) }
        override suspend fun stat(path: String) = if (f(path).exists()) entry(path) else null
        override suspend fun createDirectory(parent: String, name: String) = error("no")
        override suspend fun createFile(parent: String, name: String) = error("no")
        override suspend fun rename(path: String, newName: String) = Paths.join("/", newName).let { check(f(path).renameTo(f(it))); entry(it) }
        override suspend fun moveFast(source: String, targetPath: String) = false
        override suspend fun delete(path: String) { f(path).delete() }
        override fun openInput(path: String) = f(path).inputStream()
        override fun openOutput(path: String) = f(path).outputStream()
    }

    @Test
    fun aBrokenDownloadLeavesNothing() = MockWebServer().use { web ->
        web.enqueue(MockResponse().setBody("x".repeat(500_000)))
        web.enqueue(MockResponse().setBody("y"))
        web.enqueue(MockResponse().setBody("x".repeat(500_000)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        val link = web.url("/a.bin").toString()
        runBlocking {
            assertEquals("a.bin", LinkDownload.fetch(link, Here(), "/"))
            assertEquals("a (2).bin", LinkDownload.fetch(link, Here(), "/"))
            assertTrue(runCatching { LinkDownload.fetch(link, Here(), "/") }.isFailure)
        }
        assertEquals(setOf("a.bin", "a (2).bin"), temp.root.list()!!.toSet())
    }

    @Test
    fun onlyTheLinkOpensTheFiles() {
        val file = temp.newFile("photo 1.jpg").apply { writeText("picture") }
        val dir = temp.newFolder("trip").also { File(it, "x.txt").writeText("x") }
        LinkShare(listOf(file, dir)).use { share ->
            share.start()
            val base = "http://127.0.0.1" + share.link
            val page = URL(base).readText()
            assertTrue("photo 1.jpg" in page && "trip" in page)
            assertEquals("picture", URL(base + "0/anything").readText())
            assertTrue(URL(base + "1/trip").readBytes().decodeToString(0, 2) == "PK")
            fun code(url: String) = (URL(url).openConnection() as HttpURLConnection).responseCode
            val door = base.substringBeforeLast('/').substringBeforeLast('/')
            for (bad in listOf("$door/", "$door/wrong/0", "${base}2", "${base}-1", "${base}../../etc/passwd")) assertEquals(bad, 404, code(bad))
        }
    }

    @Test
    fun webSharingCanBeEncrypted() {
        temp.newFile("a.txt").writeText("hello")
        val store = ShareKeys.tlsStore(File(temp.newFolder(), "k.p12"))
        val port = ServerSocket(0).use { it.localPort }
        HttpShare(ShareSettings(temp.root, port), tls = store).use { share ->
            share.start()
            var seen: X509Certificate? = null
            val any = object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) { seen = c[0] }
                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            }
            val c = URL("https://127.0.0.1:$port/a.txt").openConnection() as HttpsURLConnection
            c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(any), SecureRandom()) }.socketFactory
            c.setHostnameVerifier { _, _ -> true }
            assertEquals("hello", c.inputStream.use { it.readBytes().decodeToString() })
            assertNotNull(seen)
            assertTrue(runCatching { URL("http://127.0.0.1:$port/a.txt").readText() }.isFailure)
        }
    }
}
