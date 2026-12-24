package app.strata.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

class WebTextTest {
    @get:Rule val temp = TemporaryFolder()
    private val port = ServerSocket(0).use { it.localPort }

    private fun post(words: ByteArray, own: Boolean): Int = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).run {
        requestMethod = "POST"; doOutput = true
        if (own) setRequestProperty("X-Strata", "text")
        outputStream.use { it.write(words) }
        responseCode
    }
    private fun page() = URL("http://127.0.0.1:$port/").readText()

    @Test fun `text arrives, but only from the page itself`() {
        val got = ArrayList<String>()
        HttpShare(ShareSettings(temp.root, port), onText = { got += it }).use {
            it.start()
            assertTrue("id=\"words\"" in page())
            assertEquals(204, post("नमस्ते https://a.b".toByteArray(), own = true))
            assertEquals(403, post("bad".toByteArray(), own = false))
            assertEquals(400, post(" ".toByteArray(), own = true))
            assertEquals(413, post(ByteArray(300 * 1024) { 65 }, own = true))
        }
        assertEquals(listOf("नमस्ते https://a.b"), got)
    }

    @Test fun `a read-only share takes no text`() {
        HttpShare(ShareSettings(temp.root, port, readOnly = true), onText = { throw AssertionError() }).use {
            it.start()
            assertFalse("id=\"words\"" in page())
            assertEquals(403, post("x".toByteArray(), own = true))
        }
    }
}
